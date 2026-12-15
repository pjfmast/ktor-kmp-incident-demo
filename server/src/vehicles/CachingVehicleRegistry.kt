package incident.server.vehicles

import incident.server.utils.currentInstant
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * Remembers the answers of another [VehicleRegistry] for a while: the vehicle registered under a
 * plate rarely changes, while the same plate is looked up repeatedly (while typing, when the report
 * is saved, by several reporters of the same car).
 *
 * A found vehicle is kept for [foundTtl], an unknown plate for the shorter [notFoundTtl] (it may
 * become registered). Failures are never cached, so a temporary RDW outage is retried next time.
 */
class CachingVehicleRegistry(
    private val delegate: VehicleRegistry,
    private val foundTtl: Duration = 24.hours,
    private val notFoundTtl: Duration = 1.hours,
    private val maxEntries: Int = 10_000,
    private val now: () -> Instant = ::currentInstant
) : VehicleRegistry {

    private class Entry(val vehicle: Vehicle?, val expiresAt: Instant)

    private val cache = ConcurrentHashMap<String, Entry>()

    override suspend fun findByLicensePlate(licensePlate: String): Vehicle? {
        cache[licensePlate]?.takeIf { it.expiresAt > now() }?.let { return it.vehicle }

        val vehicle = delegate.findByLicensePlate(licensePlate)
        if (cache.size >= maxEntries) removeExpiredOrOldest()
        cache[licensePlate] = Entry(vehicle, now() + if (vehicle != null) foundTtl else notFoundTtl)
        return vehicle
    }

    // Keeps the memory use bounded; a simple strategy is enough for a cache of this size
    private fun removeExpiredOrOldest() {
        val currentTime = now()
        cache.entries.removeIf { it.value.expiresAt <= currentTime }
        if (cache.size >= maxEntries) {
            cache.entries.minByOrNull { it.value.expiresAt }?.let { cache.remove(it.key) }
        }
    }
}
