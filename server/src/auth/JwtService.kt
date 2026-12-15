@file:OptIn(io.ktor.utils.io.ExperimentalKtorApi::class)

package incident.server.auth

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.exceptions.JWTVerificationException
import incident.server.users.User
import incident.server.users.UserService
import incident.core.auth.LoginRequest
import incident.core.auth.TokenResponse
import incident.core.core.ApiError
import incident.core.users.Role
import io.ktor.http.*
import io.ktor.server.auth.*
import io.ktor.server.auth.jwt.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import java.security.MessageDigest
import java.util.*
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours

@JvmInline
value class AuthRole(val role: Role) : AuthenticationRole {
    override val name: String
        get() = role.name
}

/** JWT authentication scheme extended with role-based authorization on [Role]. */
typealias RoleAuthScheme = AuthenticationSchemeWithRoles<User, AuthRole, Unit, SimpleAuthenticationScheme<User>>

fun Route.authenticateWith(
    roleAuth: RoleAuthScheme,
    roles: Set<Role>,
    build: Route.() -> Unit
): Route = authenticateWith(
    scheme = roleAuth,
    roles = roles.map { AuthRole(it) }.toSet(),
    build = { build() }
)

@Serializable
data class JwtConfig(
    val secret: String,
    val issuer: String,
    val audience: String,
    val realm: String
) {
    /**
     * Everyone who knows the secret can sign tokens with any role, so outside development a weak
     * secret is refused: the server must not start with the default from application.conf.
     */
    fun validate(development: Boolean) {
        if (development) return
        require(secret != DEVELOPMENT_SECRET && secret.length >= MIN_SECRET_LENGTH) {
            "Set the environment variable JWT_SECRET to a random value of at least $MIN_SECRET_LENGTH characters " +
                    "(or DEVELOPMENT=true for local development)"
        }
    }

    val usesDevelopmentSecret: Boolean get() = secret == DEVELOPMENT_SECRET

    companion object {
        // the default in application.conf
        const val DEVELOPMENT_SECRET = "my secret"
        const val MIN_SECRET_LENGTH = 32
    }
}

class JwtService(
    private val jwtConfig: JwtConfig,
    private val userService: UserService
) {
    val jwtRealm: String = jwtConfig.realm

    val jwtVerifier: JWTVerifier =
        JWT
            .require(Algorithm.HMAC256(jwtConfig.secret))
            .withAudience(jwtConfig.audience)
            .withIssuer(jwtConfig.issuer)
            .build()

    val authScheme: SimpleAuthenticationScheme<User> = jwt<User>("jwt-auth") {
        realm = jwtRealm
        verifier(jwtVerifier)

        validate { credential ->
            customValidator(credential)
        }
    }

    // Role-based authorization on top of the JWT scheme. Ktor requires ALL roles passed to
    // authenticateWith(roles = ...) to be present, so a principal resolves to every role its own role implies.
    val roleAuth: RoleAuthScheme = authScheme.withRoles(
        onForbidden = {
            call.respond(
                HttpStatusCode.Forbidden,
                ApiError("You do not have permission to access this resource.")
            )
        }
    ) { user ->
        user.role.implied.map { AuthRole(it) }.toSet()
    }

    suspend fun authenticate(loginRequest: LoginRequest): String? = login(loginRequest)?.token

    /**
     * An access token and a refresh token for valid credentials, or null.
     */
    suspend fun login(loginRequest: LoginRequest): TokenResponse? {
        val foundUser = userService.findByUsername(loginRequest.username)

        return if (foundUser != null && PasswordHasher.verify(loginRequest.password, foundUser.password)) {
            issueTokens(foundUser)
        } else null
    }

    /**
     * New tokens for a valid refresh token, or null. The user is looked up again, so a changed
     * role is in the new access token, and a deleted user or changed password ends the session.
     */
    suspend fun refresh(refreshToken: String): TokenResponse? {
        val payload = try {
            jwtVerifier.verify(refreshToken)
        } catch (_: JWTVerificationException) {
            return null
        }
        if (payload.getClaim(TYPE_CLAIM).asString() != REFRESH_TYPE) return null

        val user = payload.getClaim("id").asLong()?.let { userService.findById(it) } ?: return null
        if (payload.getClaim(PASSWORD_CLAIM).asString() != passwordFingerprint(user)) return null

        return issueTokens(user)
    }

    private fun issueTokens(user: User) = TokenResponse(
        token = createAccessToken(user),
        refreshToken = createRefreshToken(user)
    )

    private fun createAccessToken(foundUser: User): String = JWT
        .create()
        .withAudience(jwtConfig.audience)
        .withIssuer(jwtConfig.issuer)
        .withClaim("id", foundUser.id)
        .withClaim("role", foundUser.role.toString())
        .withClaim(TYPE_CLAIM, ACCESS_TYPE)
        .withExpiresAt(Date(System.currentTimeMillis() + ACCESS_TOKEN_LIFETIME.inWholeMilliseconds))
        .sign(Algorithm.HMAC256(jwtConfig.secret))

    // Only usable at /api/auth/refresh: customValidator refuses it as an access token
    private fun createRefreshToken(user: User): String = JWT
        .create()
        .withAudience(jwtConfig.audience)
        .withIssuer(jwtConfig.issuer)
        .withClaim("id", user.id)
        .withClaim(TYPE_CLAIM, REFRESH_TYPE)
        .withClaim(PASSWORD_CLAIM, passwordFingerprint(user))
        .withExpiresAt(Date(System.currentTimeMillis() + REFRESH_TOKEN_LIFETIME.inWholeMilliseconds))
        .sign(Algorithm.HMAC256(jwtConfig.secret))

    // A short hash of the stored password hash: changes when the password changes, reveals nothing
    private fun passwordFingerprint(user: User): String =
        MessageDigest.getInstance("SHA-256").digest(user.password.toByteArray())
            .take(8).joinToString("") { "%02x".format(it) }

    suspend fun customValidator(credential: JWTCredential): User? {
        val id = credential.payload.getClaim("id").asLong()
        val isRefreshToken = credential.payload.getClaim(TYPE_CLAIM).asString() == REFRESH_TYPE
        return if (audienceMatches(credential) && id != null && !isRefreshToken) {
            userService.findById(id)
        } else null
    }

    companion object {
        val ACCESS_TOKEN_LIFETIME = 1.hours
        val REFRESH_TOKEN_LIFETIME = 30.days
        private const val TYPE_CLAIM = "type"
        private const val ACCESS_TYPE = "access"
        private const val REFRESH_TYPE = "refresh"
        private const val PASSWORD_CLAIM = "pwd"
    }

    private fun audienceMatches(credential: JWTCredential): Boolean =
        credential.payload.audience.contains(jwtConfig.audience)
}
