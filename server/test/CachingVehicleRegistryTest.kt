package incident.server

import incident.server.vehicles.CachingVehicleRegistry
import incident.server.vehicles.Vehicle
import incident.server.vehicles.VehicleRegistry
import incident.server.vehicles.VehicleRegistryUnavailableException
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class CachingVehicleRegistryTest {
    private var time = Instant.parse("2026-10-23T12:00:00Z")

    // Counts the lookups that reach the "RDW"
    private class CountingRegistry(private val vehicles: Map<String, Vehicle>) : VehicleRegistry {
        var lookups = 0
        var unavailable = false

        override suspend fun findByLicensePlate(licensePlate: String): Vehicle? {
            lookups++
            if (unavailable) throw VehicleRegistryUnavailableException("down")
            return vehicles[licensePlate]
        }
    }

    private val rdw = CountingRegistry(mapOf(testVehicle.licensePlate to testVehicle))
    private val cache = CachingVehicleRegistry(rdw, now = { time })

    @Test
    fun `a found vehicle is looked up once and kept for 24 hours`() = runBlocking {
        repeat(3) { assertEquals(testVehicle, cache.findByLicensePlate("GX123B")) }
        assertEquals(1, rdw.lookups)

        time += 23.hours
        assertEquals(testVehicle, cache.findByLicensePlate("GX123B"))
        assertEquals(1, rdw.lookups)

        time += 2.hours
        assertEquals(testVehicle, cache.findByLicensePlate("GX123B"))
        assertEquals(2, rdw.lookups)
    }

    @Test
    fun `an unknown plate is kept for 1 hour`() = runBlocking {
        assertNull(cache.findByLicensePlate("ZZ999Z"))
        assertNull(cache.findByLicensePlate("ZZ999Z"))
        assertEquals(1, rdw.lookups)

        time += 61.minutes
        assertNull(cache.findByLicensePlate("ZZ999Z"))
        assertEquals(2, rdw.lookups)
    }

    @Test
    fun `a failure is not cached`() = runBlocking {
        rdw.unavailable = true
        assertFailsWith<VehicleRegistryUnavailableException> { cache.findByLicensePlate("GX123B") }

        rdw.unavailable = false
        assertEquals(testVehicle, cache.findByLicensePlate("GX123B"))
        assertEquals(2, rdw.lookups)
    }

    @Test
    fun `the number of entries is bounded`() = runBlocking {
        val small = CachingVehicleRegistry(rdw, maxEntries = 2, now = { time })
        assertNull(small.findByLicensePlate("AA11AA"))
        time += 1.minutes
        assertNull(small.findByLicensePlate("BB22BB"))
        time += 1.minutes
        assertNull(small.findByLicensePlate("CC33CC"))
        // the oldest one was evicted, so it is looked up again
        assertNull(small.findByLicensePlate("AA11AA"))
        assertEquals(4, rdw.lookups)
    }
}
