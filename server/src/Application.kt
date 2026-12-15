@file:OptIn(io.ktor.utils.io.ExperimentalKtorApi::class)

package incident.server

import incident.server.auth.JwtConfig
import incident.server.auth.authModule
import incident.server.core.DatabaseFactory
import incident.server.incidents.*
import incident.server.plugins.configureStatusPages
import incident.server.users.ExposedUserRepository
import incident.server.users.UserService
import incident.server.users.seedDemoData
import incident.server.users.usersModule
import incident.server.vehicles.VEHICLES_RATE_LIMIT
import incident.server.ai.AI_RATE_LIMIT
import incident.server.ai.aiModule
import incident.server.vehicles.vehiclesModule
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.config.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.autohead.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.plugins.compression.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.sse.*
import io.ktor.server.http.content.*
import io.ktor.http.ContentType
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import org.slf4j.LoggerFactory
import org.slf4j.event.Level
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

@Serializable
data class ServerConfig(
    val port: Int = 8080,
    val host: String = "0.0.0.0",
    val development: Boolean = true,
    // folder with the built web app (Kotlin/Wasm) to serve at /; empty: API only
    val webDir: String = ""
)

private val log = LoggerFactory.getLogger("incident.server.Application")

@Serializable
data class PrivacyConfig(
    // license plates (personal data) are removed this many days after an incident was resolved
    val licensePlateRetentionDays: Int = 30
)

@Serializable
data class DatabaseConfig(
    val url: String = DatabaseFactory.H2_FILE_URL,
    val user: String = "",
    val password: String = ""
)

@Serializable
data class AppConfig(
    val server: ServerConfig = ServerConfig(),
    val jwt: JwtConfig,
    val database: DatabaseConfig = DatabaseConfig(),
    val privacy: PrivacyConfig = PrivacyConfig()
)

fun main() {
    val appConfig = ApplicationConfig("application.conf").getAs<AppConfig>()
    appConfig.jwt.validate(appConfig.server.development)
    if (appConfig.jwt.usesDevelopmentSecret) {
        log.warn("Using the development JWT secret; set JWT_SECRET and DEVELOPMENT=false in production")
    }

    // By default H2 in ./data/incidents.mv.db, see database in application.conf; demo data is only
    // added to an empty database
    DatabaseFactory.init(
        url = appConfig.database.url,
        user = appConfig.database.user,
        password = appConfig.database.password
    )

    val userRepository = ExposedUserRepository()
    val incidentRepository = ExposedIncidentRepository()
    runBlocking {
        userRepository.seedDemoData()
        incidentRepository.seedDemoData(userRepository)
        // development only: demo cases for the "similar incidents" feature, re-added when missing
        if (appConfig.server.development) {
            val added = incidentRepository.ensureDemoSimilarityCases(userRepository)
            if (added.isNotEmpty()) log.info("Added ${added.size} demo incidents for the similar-incidents feature")
        }
        // a database from before password hashing still holds plaintext passwords
        val migrated = UserService(userRepository).hashPlaintextPasswords()
        if (migrated > 0) log.info("Hashed the plaintext passwords of $migrated existing users")
    }

    val dependencies = dependencies(appConfig.jwt, userRepository, incidentRepository)

    embeddedServer(Netty, port = appConfig.server.port, host = appConfig.server.host) {
        module(dependencies, webDir = appConfig.server.webDir.takeIf { it.isNotBlank() }?.let(::File))
        scheduleLicensePlateRemoval(
            incidentService = dependencies.incidentService,
            retention = appConfig.privacy.licensePlateRetentionDays.days
        )
        scheduleOrphanImageRemoval(dependencies.incidentService)
    }.start(wait = true)
}

/**
 * @param webDir the built web app to serve at `/` (same origin as the API); null serves only the API.
 */
fun Application.module(dependencies: Dependencies, webDir: File? = null) {
    // Configure error handling (e.g., custom error pages)
    configureStatusPages()

    // Automatically respond to HEAD requests for all defined GET routes
    install(AutoHeadResponse)

    // Log HTTP requests for observability during local development and testing
    install(CallLogging) {
        level = Level.INFO
        filter { call -> !call.request.path().startsWith("/static") }
    }

    // Rate limiting to protect sensitive endpoints (e.g., brute-force protection on /login)
    install(RateLimit) {
        // Without a requestKey all clients share one bucket, so a single client could block
        // everybody; now every IP address gets its own. Behind a reverse proxy, install the
        // ForwardedHeaders plugin so remoteAddress is the client's address instead of the proxy's.
        register(RateLimitName("login")) {
            rateLimiter(limit = 10, refillPeriod = 1.minutes)
            requestKey { call -> call.request.origin.remoteAddress }
        }
        // every vehicle lookup is forwarded to the public RDW API
        register(VEHICLES_RATE_LIMIT) {
            rateLimiter(limit = 30, refillPeriod = 1.minutes)
            requestKey { call -> call.request.origin.remoteAddress }
        }
        // reporting works without an account, so limit how much one address can send
        register(REPORTS_RATE_LIMIT) {
            rateLimiter(limit = 10, refillPeriod = 1.minutes)
            requestKey { call -> call.request.origin.remoteAddress }
        }
        // a report can have several photos, hence the higher limit
        register(UPLOADS_RATE_LIMIT) {
            rateLimiter(limit = 30, refillPeriod = 1.minutes)
            requestKey { call -> call.request.origin.remoteAddress }
        }
        // every AI call can cost a Claude request (the answers are cached, so repeats are cheap)
        register(AI_RATE_LIMIT) {
            rateLimiter(limit = 20, refillPeriod = 1.minutes)
            requestKey { call -> call.request.origin.remoteAddress }
        }
    }

    // CORS: the web client (Kotlin/Wasm) is served from another origin (the dev server or any static host)
    // and calls this API from the browser, including the private photos with an Authorization header.
    // Development setting: every origin is allowed. Restrict it with
    // allowHost("incidents.example.com", schemes = listOf("https")) in production.
    install(CORS) {
        anyHost()
        allowHeader(HttpHeaders.Authorization)
        allowHeader(HttpHeaders.ContentType)
        allowMethod(HttpMethod.Put)
        allowMethod(HttpMethod.Patch)
        allowMethod(HttpMethod.Delete)
    }

    install(ContentNegotiation) {
        json()
    }

    // gzip only the web app's files: never the SSE stream, which must not be buffered
    install(Compression) {
        gzip {
            matchContentType(
                ContentType("application", "wasm"),
                ContentType.Application.JavaScript,
                ContentType.Text.JavaScript,
                ContentType.Text.Html,
                ContentType.Text.CSS
            )
        }
    }

    // TODO: [SSE Stap 2] Ktor Server SSE plugin registreren via install(SSE)
    install(SSE)

    // Install route modules with explicit dependencies (no DI container)
    authModule(dependencies.jwtService)
    incidentsModule(dependencies.incidentService, dependencies.userService, dependencies.roleAuth)
    usersModule(dependencies.userService, dependencies.incidentService, dependencies.roleAuth)
    vehiclesModule(dependencies.vehicleRegistry)
    aiModule(dependencies.similarIncidentFinder, dependencies.statisticsAnalyst, dependencies.roleAuth)

    routing {
        if (webDir != null && webDir.resolve("index.html").isFile) {
            // The web app; the API routes above are more specific and still win
            staticFiles("/", webDir, index = "index.html")
        } else {
            get("/") {
                call.respondText("Incident API is running")
            }
        }
    }
}
