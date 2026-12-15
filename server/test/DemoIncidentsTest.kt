package incident.server

import incident.server.incidents.demoIncidents
import incident.server.utils.currentInstant
import kotlin.test.Test
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class DemoIncidentsTest {

    @Test
    fun `resolved demo incidents have a completedAt, so they count in the average resolution time`() {
        val now = currentInstant()
        val resolved = demoIncidents(userIdOf = { 1L }, now = now).filter { it.isResolved }
        assertTrue(resolved.isNotEmpty())

        resolved.forEach { incident ->
            val completedAt = assertNotNull(incident.completedAt, incident.description)
            assertTrue(incident.createdAt < completedAt && completedAt <= now, incident.description)
        }
    }
}
