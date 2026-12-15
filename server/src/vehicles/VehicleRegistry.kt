package incident.server.vehicles

/**
 * A registered vehicle. [licensePlate] is normalized: 6 uppercase letters/digits, no dashes.
 */
data class Vehicle(
    val licensePlate: String,
    val brand: String,
    val model: String?,
    val color: String?
)

/**
 * Looks up vehicles by license plate. The production implementation is [RdwVehicleRegistry];
 * tests use [FakeVehicleRegistry] so they never depend on the network.
 */
@MustUseReturnValues
interface VehicleRegistry {
    /**
     * Returns the vehicle, or `null` when the plate is not registered.
     * Throws [VehicleRegistryUnavailableException] when the registry cannot be reached.
     */
    suspend fun findByLicensePlate(licensePlate: String): Vehicle?
}

class VehicleRegistryUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)
