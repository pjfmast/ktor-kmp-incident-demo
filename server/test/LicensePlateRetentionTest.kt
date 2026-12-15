package incident.server

import incident.server.incidents.FakeIncidentRepository
import incident.server.incidents.Incident
import incident.server.incidents.IncidentService
import incident.server.utils.currentInstant
import incident.server.vehicles.FakeVehicleRegistry
import incident.core.incidents.Category
import incident.core.incidents.Status
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.days

class LicensePlateRetentionTest {
    private val now = currentInstant()
    private val retention = 30.days

    private fun carNuisance(status: Status, completedDaysAgo: Int?) = Incident(
        reportedBy = null,
        category = Category.CAR_NUISANCE,
        description = "Car parked on the sidewalk",
        latitude = 51.59,
        longitude = 4.78,
        status = status,
        completedAt = completedDaysAgo?.let { now - it.days },
        licensePlate = "GX123B",
        vehicle = testVehicle
    )

    @Test
    fun `license plate is removed only from incidents resolved longer than the retention ago`() = runBlocking {
        val repository = FakeIncidentRepository()
        val expired = repository.save(carNuisance(Status.RESOLVED, completedDaysAgo = 31))
        val recentlyResolved = repository.save(carNuisance(Status.RESOLVED, completedDaysAgo = 10))
        val stillOpen = repository.save(carNuisance(Status.ASSIGNED, completedDaysAgo = null))
        val service = IncidentService(repository, FakeVehicleRegistry())

        assertEquals(1, service.removeExpiredLicensePlates(retention, now))

        val anonymized = assertNotNull(repository.findById(expired.id))
        assertNull(anonymized.licensePlate)
        assertNull(anonymized.vehicle)
        // the incident itself is kept
        assertEquals(expired.description, anonymized.description)

        assertEquals("GX123B", repository.findById(recentlyResolved.id)?.licensePlate)
        assertEquals("GX123B", repository.findById(stillOpen.id)?.licensePlate)

        // nothing left to remove
        assertEquals(0, service.removeExpiredLicensePlates(retention, now))
    }
}
