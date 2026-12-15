package incident.server

import incident.server.ai.FakeAiAssistant
import incident.server.incidents.FakeIncidentRepository
import incident.server.incidents.Incident
import incident.core.ai.SimilarIncidentsResponse
import incident.core.ai.StatisticsAnalysisRequest
import incident.core.ai.StatisticsAnalysisResponse
import incident.core.incidents.Category
import incident.core.users.Role
import io.ktor.client.call.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days

class AiTest {

    // Incident 1 on the Dam in Amsterdam, 2 about 200 m away, 3 in Utrecht (far away) and 4 far
    // away as well but with the same license plate as 1
    private fun incidents(): FakeIncidentRepository = runBlocking {
        FakeIncidentRepository().also { repository ->
            val _ = repository.save(incident("Kapotte lantaarnpaal", 52.3731, 4.8926, licensePlate = "GX123B"))
            val _ = repository.save(incident("Lantaarnpaal brandt niet", 52.3745, 4.8940))
            val _ = repository.save(incident("Lantaarnpaal kapot", 52.0907, 5.1214))
            val _ = repository.save(incident("Auto staat al weken stil", 52.0907, 5.1214, licensePlate = "GX123B"))
        }
    }

    private fun incident(description: String, latitude: Double, longitude: Double, licensePlate: String? = null) =
        Incident(
            reportedBy = null,
            category = Category.COMMUNAL,
            description = description,
            latitude = latitude,
            longitude = longitude,
            licensePlate = licensePlate
        )

    @Test
    fun `similar incidents - only nearby incidents and the same license plate are offered`() = testApplication {
        val ai = FakeAiAssistant(similarIds = listOf(2))
        val repository = incidents()
        application { module(testDependencies(incidentRepository = repository, aiAssistant = ai)) }

        val response = createJsonClient().get("/api/incidents/1/similar?language=nl") { authenticate(Role.OFFICIAL) }

        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.body<SimilarIncidentsResponse>()
        assertEquals(listOf(2L), body.similar.map { it.id })
        assertEquals("same problem", body.similar.single().reason)
        assertTrue(body.similar.single().distanceMeters in 100..300)

        val [asked, candidates] = ai.similarityRequests.single()
        assertEquals(1L, asked.id)
        assertEquals(setOf(2L, 4L), candidates.map { it.id }.toSet())
    }

    @Test
    fun `similar incidents - the answer is reused until something changes`() = testApplication {
        val ai = FakeAiAssistant(similarIds = listOf(2))
        val repository = incidents()
        application { module(testDependencies(incidentRepository = repository, aiAssistant = ai)) }
        val client = createJsonClient()

        client.get("/api/incidents/1/similar") { authenticate(Role.OFFICIAL) }
        client.get("/api/incidents/1/similar") { authenticate(Role.OFFICIAL) }
        assertEquals(1, ai.similarityRequests.size)

        // a changed candidate means a new question
        val changed = repository.findById(2)!!
        val _ = repository.save(changed.copy(description = "Lantaarnpaal is gerepareerd", updatedAt = changed.updatedAt + 1.days))
        client.get("/api/incidents/1/similar") { authenticate(Role.OFFICIAL) }
        assertEquals(2, ai.similarityRequests.size)
    }

    @Test
    fun `similar incidents - nothing nearby means no AI request`() = testApplication {
        val ai = FakeAiAssistant()
        val repository = runBlocking { FakeIncidentRepository().also { val _ = it.save(incident("Alleen", 52.0, 5.0)) } }
        application { module(testDependencies(incidentRepository = repository, aiAssistant = ai)) }

        val body = createJsonClient().get("/api/incidents/1/similar") { authenticate(Role.OFFICIAL) }
            .body<SimilarIncidentsResponse>()

        assertTrue(body.similar.isEmpty())
        assertTrue(ai.similarityRequests.isEmpty())
    }

    @Test
    fun `similar incidents - only for officials`() = testApplication {
        application { module(testDependencies(incidentRepository = incidents())) }

        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/incidents/1/similar").status)
        assertEquals(HttpStatusCode.Forbidden, client.get("/api/incidents/1/similar") { authenticate(Role.USER) }.status)
    }

    @Test
    fun `similar incidents - unknown incident is 404`() = testApplication {
        application { module(testDependencies(incidentRepository = incidents())) }

        assertEquals(HttpStatusCode.NotFound, client.get("/api/incidents/999/similar") { authenticate(Role.OFFICIAL) }.status)
    }

    @Test
    fun `without Claude credentials the AI endpoints are 503`() = testApplication {
        val ai = FakeAiAssistant(unavailable = true)
        application { module(testDependencies(incidentRepository = incidents(), aiAssistant = ai)) }
        val client = createJsonClient()

        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/api/incidents/1/similar") { authenticate(Role.OFFICIAL) }.status)
        val analysis = client.post("/api/statistics/analysis") {
            authenticate(Role.ADMIN)
            contentType(ContentType.Application.Json)
            setBody(StatisticsAnalysisRequest("nl"))
        }
        assertEquals(HttpStatusCode.ServiceUnavailable, analysis.status)
    }

    @Test
    fun `statistics analysis - returned to officials and admins, reused while the figures stay the same`() = testApplication {
        val ai = FakeAiAssistant(analysis = "De meeste meldingen zijn nog open.")
        val repository = incidents()
        application { module(testDependencies(incidentRepository = repository, aiAssistant = ai)) }
        val client = createJsonClient()

        suspend fun analyse(role: Role) = client.post("/api/statistics/analysis") {
            authenticate(role)
            contentType(ContentType.Application.Json)
            setBody(StatisticsAnalysisRequest("nl"))
        }

        val first = analyse(Role.OFFICIAL)
        assertEquals(HttpStatusCode.OK, first.status)
        assertEquals("De meeste meldingen zijn nog open.", first.body<StatisticsAnalysisResponse>().analysis)
        assertEquals(HttpStatusCode.OK, analyse(Role.ADMIN).status)
        assertEquals(1, ai.analysisRequests)

        val _ = repository.save(incident("Nieuwe melding", 52.1, 5.1))
        analyse(Role.OFFICIAL)
        assertEquals(2, ai.analysisRequests)

        assertEquals(HttpStatusCode.Forbidden, analyse(Role.USER).status)
    }
}
