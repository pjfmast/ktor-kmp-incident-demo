package incident.client.management.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import incident.client.core.network.ApiResult
import incident.client.core.network.SessionManager
import incident.client.core.ui.whileLoading
import incident.client.core.util.UiText
import incident.client.incidents.data.IncidentQuery
import incident.client.incidents.data.IncidentRepository
import incident.client.incidents.ui.IncidentFilterHelper
import incident.client.resources.*
import incident.core.incidents.Category
import incident.core.incidents.IncidentResponse
import incident.core.incidents.Priority
import incident.core.incidents.Status
import incident.core.users.Role
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

data class IncidentManagementUiState(
    val isLoading: Boolean = false,
    val userRole: Role? = null,
    val unauthorizedState: Boolean = false,
    val showLoadMore: Boolean = false,
    val toastMessage: UiText? = null,
    val searchQuery: String = "",
    val selectedPriorityFilter: Set<Priority> = emptySet(),
    val selectedStatusFilter: Set<Status> = emptySet(),
    val selectedCategoryFilter: Set<Category> = emptySet(),
    // the incidents that match the search and filters, as far as they have been loaded
    val filteredIncidents: List<IncidentResponse> = emptyList(),
    // how many incidents match in total
    val totalCount: Int = 0
)

/**
 * The list and map of the officials. The server searches, filters and pages, so the app only loads
 * the incidents it shows: the list a page at a time ([loadMoreIncidents]), the map everything that
 * matches, up to [MAP_LIMIT] ([loadAllIncidents]).
 */
class IncidentManagementViewModel(
    private val incidentRepository: IncidentRepository,
    private val session: SessionManager,
    // the name shown for a category, status or priority, e.g. "Verkeer"; searching uses it too
    private val displayName: (Enum<*>) -> String
) : ViewModel() {

    private val _uiState = MutableStateFlow(IncidentManagementUiState())
    val uiState: StateFlow<IncidentManagementUiState> = _uiState.asStateFlow()

    private var pageSize = PAGE_SIZE
    private var loadedPages = 0
    // the map shows all matching incidents instead of the first page
    private var loadEverything = false
    private var loadJob: Job? = null

    init {
        viewModelScope.launch {
            _uiState.update { it.copy(userRole = session.userRole()) }
        }
    }

    // For the map: (re)loads every matching incident, up to MAP_LIMIT
    fun loadAllIncidents() {
        loadEverything = true
        pageSize = MAX_PAGE_SIZE
        reload()
    }

    fun refreshIncidents() = reload()

    private fun currentQuery(): IncidentQuery = _uiState.value.let { state ->
        IncidentFilterHelper.toQuery(
            searchQuery = state.searchQuery,
            priorityFilter = state.selectedPriorityFilter,
            statusFilter = state.selectedStatusFilter,
            categoryFilter = state.selectedCategoryFilter,
            displayName = displayName
        )
    }

    // Loads the first page again with the current search and filters (for the map: all pages).
    // [debounce] waits until the user stops typing; a newer reload cancels this one.
    private fun reload(debounce: Duration = Duration.ZERO) {
        val previous = loadJob
        previous?.cancel()
        loadJob = viewModelScope.launch {
            previous?.join()
            _uiState.whileLoading({ copy(isLoading = it) }) {
                delay(debounce)
                val query = currentQuery()
                val incidents = mutableListOf<IncidentResponse>()
                var page = 0
                var totalCount: Int
                do {
                    page++
                    val result = incidentRepository.getPaginatedIncidents(page, pageSize, query)
                    if (result !is ApiResult.Success) {
                        handleFailure(Res.string.incidents_load_failed, result)
                        return@whileLoading
                    }
                    incidents += result.data.data
                    totalCount = result.data.totalCount
                    val hasMore = result.data.data.isNotEmpty() && incidents.size < totalCount
                } while (loadEverything && hasMore && incidents.size < MAP_LIMIT)

                loadedPages = page
                show(incidents, totalCount)
            }
        }
    }

    fun loadMoreIncidents() {
        if (loadJob?.isActive == true) return
        loadJob = viewModelScope.launch {
            _uiState.whileLoading({ copy(isLoading = it) }) {
                when (val result = incidentRepository.getPaginatedIncidents(loadedPages + 1, pageSize, currentQuery())) {
                    is ApiResult.Success -> {
                        loadedPages++
                        // an incident reported in the meantime moves the others one place down
                        val incidents = (_uiState.value.filteredIncidents + result.data.data).distinctBy { it.id }
                        show(incidents, result.data.totalCount)
                    }
                    else -> handleFailure(Res.string.incidents_load_failed, result)
                }
            }
        }
    }

    private fun show(incidents: List<IncidentResponse>, totalCount: Int) {
        _uiState.update {
            it.copy(
                filteredIncidents = incidents,
                totalCount = totalCount,
                showLoadMore = !loadEverything && incidents.size < totalCount,
                toastMessage = null
            )
        }
    }

    fun deleteIncident(incidentId: Long) {
        viewModelScope.launch {
            when (val result = incidentRepository.deleteIncident(incidentId)) {
                is ApiResult.Success -> _uiState.update { state ->
                    state.copy(
                        filteredIncidents = state.filteredIncidents.filterNot { it.id == incidentId },
                        totalCount = (state.totalCount - 1).coerceAtLeast(0),
                        toastMessage = UiText.of(Res.string.incident_deleted_successfully)
                    )
                }

                else -> handleFailure(Res.string.incident_delete_failed, result)
            }
        }
    }

    // Shows why the request failed, or asks to log in again when the session expired
    private fun handleFailure(whatFailed: StringResource, result: ApiResult<*>) {
        _uiState.update {
            if (result is ApiResult.Unauthorized) it.copy(unauthorizedState = true)
            else it.copy(toastMessage = UiText.failure(whatFailed, result))
        }
    }

    fun clearToastMessage() {
        _uiState.update { it.copy(toastMessage = null) }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        reload(debounce = SEARCH_DEBOUNCE)
    }

    fun updatePriorityFilter(priorities: Set<Priority>) {
        _uiState.update { it.copy(selectedPriorityFilter = priorities) }
        reload()
    }

    fun updateStatusFilter(statuses: Set<Status>) {
        _uiState.update { it.copy(selectedStatusFilter = statuses) }
        reload()
    }

    fun updateCategoryFilter(categories: Set<Category>) {
        _uiState.update { it.copy(selectedCategoryFilter = categories) }
        reload()
    }

    fun clearAllFilters() {
        _uiState.update {
            it.copy(
                searchQuery = "",
                selectedPriorityFilter = emptySet(),
                selectedStatusFilter = emptySet(),
                selectedCategoryFilter = emptySet()
            )
        }
        reload()
    }

    val hasActiveFilters: Boolean
        get() = IncidentFilterHelper.hasActiveFilters(
            searchQuery = _uiState.value.searchQuery,
            priorityFilter = _uiState.value.selectedPriorityFilter,
            statusFilter = _uiState.value.selectedStatusFilter,
            categoryFilter = _uiState.value.selectedCategoryFilter
        )

    companion object {
        const val PAGE_SIZE = 20
        // the largest page the server returns
        const val MAX_PAGE_SIZE = 100
        // with many more reports, the map should ask the server for the visible area only
        const val MAP_LIMIT = 1000
        val SEARCH_DEBOUNCE = 300.milliseconds
    }
}
