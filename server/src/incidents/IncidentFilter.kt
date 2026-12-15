package incident.server.incidents

import incident.core.incidents.Category
import incident.core.incidents.Priority
import incident.core.incidents.Status

/**
 * Search and filters of the officials' incident list (GET /api/incidents/paginated).
 *
 * [search] matches the description, license plate (with or without dashes), the vehicle's brand
 * and model, and the code names of category, status and priority. The server does not know the
 * names the app shows (e.g. "Verkeer" for TRAFFIC), so the client sends the values whose shown name
 * matches as [searchCategories], [searchStatuses] and [searchPriorities].
 *
 * The filters [categories], [statuses] and [priorities] must all hold (an empty set: no filter).
 */
data class IncidentFilter(
    val search: String? = null,
    val searchCategories: Set<Category> = emptySet(),
    val searchStatuses: Set<Status> = emptySet(),
    val searchPriorities: Set<Priority> = emptySet(),
    val categories: Set<Category> = emptySet(),
    val statuses: Set<Status> = emptySet(),
    val priorities: Set<Priority> = emptySet()
) {
    val searchText: String? = search?.trim()?.takeIf { it.isNotEmpty() }

    // plates are stored without dashes, so "Z-797-HL" and "z797hl" both find Z797HL
    val plateSearch: String? = searchText?.filterNot { it == '-' || it.isWhitespace() }?.uppercase()?.takeIf { it.isNotEmpty() }

    val matchingCategories: Set<Category> = searchCategories + Category.entries.filter { it.name.matchesSearch() }
    val matchingStatuses: Set<Status> = searchStatuses + Status.entries.filter { it.name.matchesSearch() }
    val matchingPriorities: Set<Priority> = searchPriorities + Priority.entries.filter { it.name.matchesSearch() }

    private fun String?.matchesSearch(): Boolean =
        searchText != null && this != null && contains(searchText, ignoreCase = true)

    /**
     * The same rules as the database query of ExposedIncidentRepository, for the in-memory fake.
     */
    fun matches(incident: Incident): Boolean {
        val passesFilters = (categories.isEmpty() || incident.category in categories) &&
                (statuses.isEmpty() || incident.status in statuses) &&
                (priorities.isEmpty() || incident.priority in priorities)
        if (!passesFilters) return false
        if (searchText == null) return true

        val brandAndModel = incident.vehicle?.let { listOfNotNull(it.brand, it.model).joinToString(" ") }
        return incident.description.matchesSearch() ||
                brandAndModel.matchesSearch() ||
                (plateSearch != null && incident.licensePlate?.contains(plateSearch) == true) ||
                incident.category in matchingCategories ||
                incident.status in matchingStatuses ||
                incident.priority in matchingPriorities
    }
}
