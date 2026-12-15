package incident.server.vehicles

/**
 * In-memory [VehicleRegistry], meant for tests only. Set [unavailable] to simulate an RDW outage.
 */
class FakeVehicleRegistry(
    vehicles: List<Vehicle> = emptyList(),
    var unavailable: Boolean = false
) : VehicleRegistry {
    private val vehiclesByPlate = vehicles.associateBy { it.licensePlate }

    override suspend fun findByLicensePlate(licensePlate: String): Vehicle? {
        if (unavailable) throw VehicleRegistryUnavailableException("Fake registry is unavailable")
        return vehiclesByPlate[licensePlate]
    }
}
