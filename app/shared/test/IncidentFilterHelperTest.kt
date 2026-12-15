package incident.client

import incident.client.incidents.ui.IncidentFilterHelper
import incident.core.incidents.Category
import incident.core.incidents.IncidentResponse
import incident.core.incidents.Priority
import incident.core.incidents.Status
import incident.core.vehicles.VehicleResponse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDateTime

class IncidentFilterHelperTest {
    private val date = LocalDateTime(2026, 10, 22, 12, 0)

    private fun incident(
        id: Long,
        description: String,
        category: Category = Category.OTHER,
        priority: Priority = Priority.LOW,
        status: Status = Status.REPORTED,
        licensePlate: String? = null,
        vehicle: VehicleResponse? = null
    ) = IncidentResponse(
        reportedBy = null, category = category, description = description, latitude = 51.59, longitude = 4.78,
        images = emptyList(), priority = priority, status = status, createdAt = date, updatedAt = date,
        completedAt = null, dueAt = date, isAnonymous = true, licensePlate = licensePlate, vehicle = vehicle, id = id
    )

    private val nissan = incident(
        1, "Auto staat op de stoep", Category.CAR_NUISANCE,
        licensePlate = "Z797HL", vehicle = VehicleResponse("Z797HL", "NISSAN", "QASHQAI", "Grijs")
    )
    private val unknownCar = incident(2, "Busje blokkeert de uitrit", Category.CAR_NUISANCE, licensePlate = "ZZ999Z")
    private val pothole = incident(3, "Gat in het wegdek", Category.TRAFFIC, Priority.HIGH, Status.ASSIGNED)
    private val all = listOf(nissan, unknownCar, pothole)

    // Like the app's Dutch names, without needing Android resources
    private val dutchName: (Enum<*>) -> String = {
        when (it) {
            Category.TRAFFIC -> "Verkeer"
            Category.CAR_NUISANCE -> "Overlast auto's"
            Status.ASSIGNED -> "Toegewezen"
            else -> it.name
        }
    }

    private fun search(query: String) =
        IncidentFilterHelper.filterIncidents(all, searchQuery = query, displayName = dutchName).map { it.id }

    @Test
    fun `search on description, ignoring case`() {
        assertEquals(listOf(3L), search("WEGDEK"))
    }

    @Test
    fun `search on the translated and on the code name`() {
        assertEquals(listOf(3L), search("verkeer"))
        assertEquals(listOf(3L), search("traffic"))
        assertEquals(listOf(3L), search("toegewezen"))
    }

    @Test
    fun `search on license plate with or without dashes`() {
        assertEquals(listOf(1L), search("Z-797-HL"))
        assertEquals(listOf(1L), search("z797hl"))
        assertEquals(listOf(2L), search("999"))
    }

    @Test
    fun `search on brand and model`() {
        assertEquals(listOf(1L), search("nissan"))
        assertEquals(listOf(1L), search("qashqai"))
        assertEquals(listOf(1L), search("Nissan Qashqai"))
        assertEquals(emptyList(), search("toyota"))
    }

    @Test
    fun `filters are combined with the search`() {
        val result = IncidentFilterHelper.filterIncidents(
            all,
            searchQuery = "auto",
            categoryFilter = setOf(Category.CAR_NUISANCE),
            displayName = dutchName
        )
        // "auto" is in the description of the first and in the category name of both
        assertEquals(listOf(1L, 2L), result.map { it.id })

        val onlyHighPriority = IncidentFilterHelper.filterIncidents(all, priorityFilter = setOf(Priority.HIGH))
        assertEquals(listOf(3L), onlyHighPriority.map { it.id })
    }

    @Test
    fun `active filters`() {
        assertFalse(IncidentFilterHelper.hasActiveFilters())
        assertTrue(IncidentFilterHelper.hasActiveFilters(searchQuery = "x"))
        assertTrue(IncidentFilterHelper.hasActiveFilters(statusFilter = setOf(Status.RESOLVED)))
    }

    @Test
    fun `query for the server sends the values whose shown name matches the search`() {
        val dutchNames = mapOf<Enum<*>, String>(Category.TRAFFIC to "Verkeer", Status.REPORTED to "Gemeld")
        val query = IncidentFilterHelper.toQuery(
            searchQuery = "  verk ",
            statusFilter = setOf(Status.ASSIGNED),
            displayName = { dutchNames[it] ?: it.name }
        )

        assertEquals("verk", query.search)
        assertEquals(setOf(Category.TRAFFIC), query.searchCategories)
        assertEquals(emptySet(), query.searchStatuses)
        assertEquals(setOf(Status.ASSIGNED), query.statuses)
        // without a search, nothing is matched by name
        assertEquals(emptySet(), IncidentFilterHelper.toQuery(searchQuery = " ").searchCategories)
    }
}
