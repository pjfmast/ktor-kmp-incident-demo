package incident.server

import incident.server.core.DatabaseFactory
import incident.server.incidents.ExposedIncidentRepository
import incident.server.incidents.FakeIncidentRepository
import incident.server.incidents.Incident
import incident.server.incidents.IncidentFilter
import incident.server.incidents.IncidentRepository
import incident.server.vehicles.Vehicle
import incident.core.core.PaginatedItemResponse
import incident.core.incidents.Category
import incident.core.incidents.IncidentResponse
import incident.core.incidents.Priority
import incident.core.incidents.Status
import incident.core.users.Role
import io.ktor.client.call.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The search and filters of the officials' list. The same cases run against the in-memory fake
 * and against the database, so both follow the same rules.
 */
class IncidentFilterTest {

    private fun incident(description: String, category: Category, status: Status, priority: Priority) = Incident(
        reportedBy = null, category = category, description = description,
        latitude = 51.59, longitude = 4.78, status = status, priority = priority
    )

    // returns the ids of A (pothole), B (Nissan) and C (text with LIKE wildcards), in that order
    private suspend fun IncidentRepository<Long>.seed(): Triple<Long, Long, Long> = Triple(
        save(incident("Gat in het wegdek", Category.TRAFFIC, Status.REPORTED, Priority.LOW)).id,
        save(
            incident("Auto op de stoep", Category.CAR_NUISANCE, Status.ASSIGNED, Priority.HIGH).copy(
                licensePlate = "Z797HL",
                vehicle = Vehicle("Z797HL", "NISSAN", "QASHQAI", "Grijs")
            )
        ).id,
        save(incident("Bord 50% korting_actie", Category.OTHER, Status.RESOLVED, Priority.NORMAL)).id
    )

    private suspend fun checkFilters(repository: IncidentRepository<Long>) {
        val [a, b, c] = repository.seed()
        suspend fun ids(filter: IncidentFilter) = repository.findPaginated(1, 100, filter).items.map { it.id }

        assertEquals(listOf(c, b, a), ids(IncidentFilter()))
        assertEquals(listOf(a), ids(IncidentFilter(search = "WEGDEK")))
        assertEquals(listOf(b), ids(IncidentFilter(search = "nissan qashqai")))
        assertEquals(listOf(b), ids(IncidentFilter(search = "z-797")))
        // code name, and a translated name the client matched to TRAFFIC
        assertEquals(listOf(a), ids(IncidentFilter(search = "traffic")))
        assertEquals(listOf(a), ids(IncidentFilter(search = "verkeer", searchCategories = setOf(Category.TRAFFIC))))
        // the filters must all hold, also together with a search
        assertEquals(listOf(b), ids(IncidentFilter(statuses = setOf(Status.ASSIGNED))))
        assertEquals(emptyList(), ids(IncidentFilter(search = "wegdek", priorities = setOf(Priority.HIGH))))
        // % and _ are searched for literally, not as wildcards: as a wildcard, "t_i" would match "Gat in"
        assertEquals(listOf(c), ids(IncidentFilter(search = "%")))
        assertEquals(emptyList(), ids(IncidentFilter(search = "t_i")))
        assertEquals(listOf(c), ids(IncidentFilter(search = "g_a")))

        val firstPage = repository.findPaginated(1, 2, IncidentFilter())
        assertEquals(listOf(c, b), firstPage.items.map { it.id })
        assertEquals(3, firstPage.totalCount)
        assertEquals(listOf(a), repository.findPaginated(2, 2, IncidentFilter()).items.map { it.id })
    }

    @Test
    fun `filters on the in-memory fake`() = runBlocking {
        checkFilters(FakeIncidentRepository())
    }

    @Test
    fun `filters on the database`() = runBlocking {
        // an own database, so the incidents of other tests do not interfere
        DatabaseFactory.init(url = "jdbc:h2:mem:incident-filter-test;DB_CLOSE_DELAY=-1")
        checkFilters(ExposedIncidentRepository())
    }

    @Test
    fun `filters on PostgreSQL`() = runBlocking {
        val url = PostgresTestDatabase.fresh()
        DatabaseFactory.init(url = url, user = PostgresTestDatabase.user, password = PostgresTestDatabase.password)
        checkFilters(ExposedIncidentRepository())
    }

    @Test
    fun `paginated endpoint - search and filters as query parameters`() = testApplication {
        application { module(testDependencies()) }
        val client = createJsonClient()

        val response = client.get("/api/incidents/paginated?search=verkeer&searchCategory=TRAFFIC&status=ASSIGNED&pageSize=50") {
            authenticate(Role.OFFICIAL)
        }
        assertEquals(HttpStatusCode.OK, response.status)
        val incidents = response.body<PaginatedItemResponse<IncidentResponse>>().data
        assertEquals(true, incidents.isNotEmpty())
        assertEquals(true, incidents.all { it.category == Category.TRAFFIC && it.status == Status.ASSIGNED })

        client.get("/api/incidents/paginated?status=UNKNOWN") { authenticate(Role.OFFICIAL) }.apply {
            assertEquals(HttpStatusCode.BadRequest, status)
        }
        client.get("/api/incidents/paginated?pageSize=1000") { authenticate(Role.OFFICIAL) }.apply {
            assertEquals(HttpStatusCode.BadRequest, status)
        }
    }
}
