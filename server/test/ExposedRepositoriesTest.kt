package incident.server

import incident.server.core.DatabaseFactory
import incident.server.incidents.*
import incident.server.users.ExposedUserRepository
import incident.server.users.User
import incident.server.users.UsersTable
import incident.server.users.seedDemoData
import incident.shared.incidents.Category
import incident.shared.incidents.Priority
import incident.shared.incidents.Status
import incident.shared.users.Role
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.jdbc.deleteAll
import org.jetbrains.exposed.v1.jdbc.transactions.transaction
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class ExposedRepositoriesTest {

    private val userRepository = ExposedUserRepository()
    private val incidentRepository = ExposedIncidentRepository()

    @BeforeTest
    fun setUp() {
        DatabaseFactory.init(listOf(UsersTable, IncidentsTable, IncidentImagesTable))
        transaction {
            IncidentImagesTable.deleteAll()
            IncidentsTable.deleteAll()
            UsersTable.deleteAll()
        }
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
    fun `seedDemoData populates users and incidents correctly in Exposed repositories`() = runBlocking {
        userRepository.seedDemoData()
        incidentRepository.seedDemoData(userRepository)

        val users = userRepository.findAll()
        val incidents = incidentRepository.findAll()

        assertEquals(9, users.size)
        assertEquals(13, incidents.size)

        val henk = userRepository.findByUsername("Henk")
        assertNotNull(henk)
        val henkIncidents = incidentRepository.findIncidentsForUser(henk.id)
        assertEquals(2, henkIncidents.size)

        val anne = userRepository.findByUsername("Anne")
        assertNotNull(anne)
        val anneIncidents = incidentRepository.findIncidentsForUser(anne.id)
        assertEquals(2, anneIncidents.size)

        val ron = userRepository.findByUsername("Ron")
        assertNotNull(ron)
        val ronIncidents = incidentRepository.findIncidentsForUser(ron.id)
        assertEquals(4, ronIncidents.size)
    }
}
