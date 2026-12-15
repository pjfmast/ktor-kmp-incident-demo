package incident.server

import incident.server.ai.FakeAiAssistant
import incident.server.auth.JwtConfig
import incident.server.incidents.FakeIncidentRepository
import incident.server.users.FakeUserRepository
import incident.server.vehicles.FakeVehicleRegistry
import incident.server.vehicles.Vehicle
import io.ktor.client.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.testing.*
import kotlinx.coroutines.runBlocking

/**
 * Single JWT configuration shared by the test application and the test client helpers.
 */
val testJwtConfig = JwtConfig(
    secret = "my secret",
    issuer = "http://localhost",
    audience = "incident-demo",
    realm = "my realm"
)

/**
 * Creates isolated dependencies for testApplication executions.
 */
fun testDependencies(
    jwtConfig: JwtConfig = testJwtConfig,
    userRepository: FakeUserRepository = runBlocking { FakeUserRepository.withDemoData() },
    incidentRepository: FakeIncidentRepository = runBlocking { FakeIncidentRepository.withDemoData(userRepository) },
    vehicleRegistry: FakeVehicleRegistry = FakeVehicleRegistry(listOf(testVehicle)),
    aiAssistant: FakeAiAssistant = FakeAiAssistant()
): Dependencies = dependencies(jwtConfig, userRepository, incidentRepository, vehicleRegistry, aiAssistant)

/**
 * The one vehicle known to the [FakeVehicleRegistry] of [testDependencies].
 */
val testVehicle = Vehicle(licensePlate = "GX123B", brand = "NISSAN", model = "QASHQAI", color = "Grijs")


/**
 * Creates an HttpClient configured with JSON content negotiation for typed testing.
 */
fun ApplicationTestBuilder.createJsonClient(): HttpClient = createClient {
    install(ContentNegotiation) {
        json()
    }
}
