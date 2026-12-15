package incident.server

import incident.server.core.DatabaseFactory
import incident.server.incidents.ExposedIncidentRepository
import incident.server.incidents.Incident
import incident.server.users.ExposedUserRepository
import incident.server.users.User
import incident.server.vehicles.Vehicle
import incident.core.incidents.Category
import incident.core.incidents.Priority
import incident.core.incidents.Status
import incident.core.users.Role
import kotlinx.coroutines.runBlocking
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ExposedRepositoriesTest {

    private val userRepository = ExposedUserRepository()
    private val incidentRepository = ExposedIncidentRepository()

    @BeforeTest
    fun setUp() {
        DatabaseFactory.init()
    }

    @Test
    fun `ExposedUserRepository save performs insert for new user and upsert for existing user`() = runBlocking {
        val newUser = User(
            username = "testuser",
            password = "pwd",
            email = "test@example.com",
            role = Role.USER
        )

        val inserted = userRepository.save(newUser)
        assertNotNull(inserted.id)
        assertEquals(true, inserted.id > User.NEW_USER_ID)

        val foundAfterInsert = userRepository.findById(inserted.id)
        assertNotNull(foundAfterInsert)
        assertEquals("testuser", foundAfterInsert.username)
        assertEquals("test@example.com", foundAfterInsert.email)

        // Update via upsert
        val updated = inserted.copy(email = "updated@example.com")
        val savedUpdate = userRepository.save(updated)
        assertEquals(inserted.id, savedUpdate.id)

        val foundAfterUpdate = userRepository.findById(inserted.id)
        assertNotNull(foundAfterUpdate)
        assertEquals("updated@example.com", foundAfterUpdate.email)
    }

    @Test
    fun `ExposedIncidentRepository save performs insert for new incident and upsert for existing incident`() = runBlocking {
        val user = userRepository.save(
            User(
                username = "incidentReporter",
                password = "pwd",
                email = "reporter@example.com",
                role = Role.USER
            )
        )

        val newIncident = Incident(
            reportedBy = user.id,
            category = Category.TRAFFIC,
            description = "Pothole in the street",
            latitude = 51.58,
            longitude = 4.77,
            priority = Priority.NORMAL,
            status = Status.REPORTED,
            images = listOf("image1.jpeg", "image2.jpeg")
        )

        val inserted = incidentRepository.save(newIncident)
        assertEquals(true, inserted.id > Incident.NEW_INCIDENT_ID)
        assertEquals(listOf("image1.jpeg", "image2.jpeg"), inserted.images)

        val foundAfterInsert = incidentRepository.findById(inserted.id)
        assertNotNull(foundAfterInsert)
        assertEquals("Pothole in the street", foundAfterInsert.description)
        assertEquals(listOf("image1.jpeg", "image2.jpeg"), foundAfterInsert.images)

        // Update via upsert
        val updated = inserted.copy(
            description = "Pothole repaired",
            status = Status.RESOLVED,
            images = listOf("image3.jpeg")
        )
        val savedUpdate = incidentRepository.save(updated)
        assertEquals(inserted.id, savedUpdate.id)

        val foundAfterUpdate = incidentRepository.findById(inserted.id)
        assertNotNull(foundAfterUpdate)
        assertEquals("Pothole repaired", foundAfterUpdate.description)
        assertEquals(Status.RESOLVED, foundAfterUpdate.status)
        assertEquals(listOf("image3.jpeg"), foundAfterUpdate.images)
    }

    @Test
    fun `ExposedIncidentRepository stores license plate and vehicle`() = runBlocking {
        val vehicle = Vehicle(licensePlate = "GX123B", brand = "NISSAN", model = "QASHQAI", color = "Grijs")
        val withVehicle = incidentRepository.save(
            Incident(
                reportedBy = null,
                category = Category.CAR_NUISANCE,
                description = "Car parked on the sidewalk",
                latitude = 51.58,
                longitude = 4.77,
                licensePlate = "GX123B",
                vehicle = vehicle
            )
        )
        val withoutVehicle = incidentRepository.save(
            withVehicle.copy(id = Incident.NEW_INCIDENT_ID, licensePlate = "ZZ999Z", vehicle = null)
        )

        // newest first (the in-memory database is shared with the other tests, so check the order only)
        val ids = incidentRepository.findAll().map { it.id }
        assertEquals(ids.sortedDescending(), ids)
        assertEquals(withoutVehicle.id, ids.first())

        assertEquals(vehicle, incidentRepository.findById(withVehicle.id)?.vehicle)
        val foundWithoutVehicle = incidentRepository.findById(withoutVehicle.id)
        assertEquals("ZZ999Z", foundWithoutVehicle?.licensePlate)
        assertNull(foundWithoutVehicle?.vehicle)
    }
}
