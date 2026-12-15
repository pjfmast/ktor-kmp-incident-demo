package incident.client.incidents.data

import incident.core.incidents.Category
import incident.core.incidents.Priority
import incident.core.incidents.Status

/**
 * The search and filters of the officials' list, applied by the server (GET /incidents/paginated).
 *
 * The server only knows the code names (TRAFFIC), not the names shown in the app (Verkeer), so the
 * app sends the values whose shown name matches the search as [searchCategories],
 * [searchStatuses] and [searchPriorities].
 */
data class IncidentQuery(
    val search: String = "",
    val searchCategories: Set<Category> = emptySet(),
    val searchStatuses: Set<Status> = emptySet(),
    val searchPriorities: Set<Priority> = emptySet(),
    val categories: Set<Category> = emptySet(),
    val statuses: Set<Status> = emptySet(),
    val priorities: Set<Priority> = emptySet()
)
