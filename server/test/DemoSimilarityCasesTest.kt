package incident.server

import incident.server.ai.FakeAiAssistant
import incident.server.ai.SimilarIncidentFinder
import incident.server.incidents.FakeIncidentRepository
import incident.server.incidents.IncidentService
import incident.server.incidents.demoSimilarityCases
import incident.server.incidents.ensureDemoSimilarityCases
import incident.server.users.FakeUserRepository
import incident.server.vehicles.FakeVehicleRegistry
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DemoSimilarityCasesTest {

    // Each demo case and the description of the demo incident it is about
    private val expectedCounterparts = mapOf(
        "Twee straatlantaarns bij de kruising" to "Op deze hoek zijn 2 lantaarnpalen kapot",
        "De weg is verzakt" to "Hier is een zinkgat ontstaan",
        "Weer vuilniszakken" to "Illegale dumping: meerdere vuilniszakken",
        "Auto staat al drie weken" to "Dezelfde verwaarloosde auto",
        "Dezelfde verwaarloosde auto" to "Auto staat al drie weken"
    )

    @Test
    fun `every demo case is offered to the AI together with the incident it is about`() = runBlocking {
        val users = FakeUserRepository.withDemoData()
        val incidents = FakeIncidentRepository.withDemoData(users)
        incidents.ensureDemoSimilarityCases(users)
        val ai = FakeAiAssistant()
        val finder = SimilarIncidentFinder(IncidentService(incidents, FakeVehicleRegistry()), ai)

        expectedCounterparts.forEach { [case, counterpart] ->
            val incident = incidents.findAll().single { it.description.startsWith(case) }
            finder.find(incident.id, "nl")
            val [_, candidates] = ai.similarityRequests.last()
            assertTrue(
                candidates.any { it.description.startsWith(counterpart) },
                "'$case' should get '$counterpart' as a candidate, got ${candidates.map { it.description }}"
            )
        }
    }

    @Test
    fun `the demo cases are added once, also to a database that already has incidents`() = runBlocking {
        val users = FakeUserRepository.withDemoData()
        val incidents = FakeIncidentRepository.withDemoData(users)
        val before = incidents.findAll().size

        assertEquals(demoSimilarityCases { null }.size, incidents.ensureDemoSimilarityCases(users).size)
        assertTrue(incidents.ensureDemoSimilarityCases(users).isEmpty())
        assertEquals(before + demoSimilarityCases { null }.size, incidents.findAll().size)

        // a deleted demo case comes back
        val deleted = incidents.findAll().first { it.description.startsWith("Weer vuilniszakken") }
        val _ = incidents.delete(deleted.id)
        assertEquals(1, incidents.ensureDemoSimilarityCases(users).size)
    }
}
