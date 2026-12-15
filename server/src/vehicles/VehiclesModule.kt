package incident.server.vehicles

import incident.server.utils.normalizeLicensePlate
import incident.core.core.ApiError
import incident.core.vehicles.VehicleResponse
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.util.*

val VEHICLES_RATE_LIMIT = RateLimitName("vehicles")

fun Application.vehiclesModule(vehicleRegistry: VehicleRegistry) {
    routing {
        // Public, like reporting an incident (anonymous reporters may check a plate too), but
        // rate limited because every call is forwarded to the RDW.
        rateLimit(VEHICLES_RATE_LIMIT) {
            get("/api/vehicles/{licensePlate}") { getVehicle(vehicleRegistry) }
        }
    }
}

private suspend fun RoutingContext.getVehicle(vehicleRegistry: VehicleRegistry) {
    val licensePlate: String by call.pathParameters
    val normalizedPlate = normalizeLicensePlate(licensePlate)
        ?: throw BadRequestException("License plate is empty")

    val vehicle = try {
        vehicleRegistry.findByLicensePlate(normalizedPlate)
    } catch (e: VehicleRegistryUnavailableException) {
        call.application.environment.log.warn(e.message, e.cause)
        call.respond(HttpStatusCode.BadGateway, ApiError("The RDW vehicle registry is not available, please try again later"))
        return
    } ?: throw NotFoundException("No vehicle registered with license plate $normalizedPlate")

    call.respond(vehicle.toResponse())
}

fun Vehicle.toResponse(): VehicleResponse = VehicleResponse(
    licensePlate = licensePlate,
    brand = brand,
    model = model,
    color = color
)
