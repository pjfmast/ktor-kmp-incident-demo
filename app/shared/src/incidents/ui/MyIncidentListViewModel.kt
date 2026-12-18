package incident.client.incidents.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import incident.client.auth.data.AuthRepository
import incident.client.core.network.ApiResult
import incident.client.core.network.SessionManager
import incident.client.core.offline.LocalIncidentStore
import incident.client.core.ui.whileLoading
import incident.client.core.util.UiText
import incident.client.incidents.data.IncidentDataStore
import incident.client.incidents.data.IncidentRepository
import incident.client.resources.*
import incident.client.users.data.UserRepository
import incident.core.incidents.Category
import incident.core.incidents.IncidentResponse
import incident.core.incidents.Priority
import incident.core.incidents.Status
import incident.core.users.Role
import incident.core.users.UserResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

data class MyIncidentListUiState(
    val user: UserResponse? = null,
    val incidents: List<IncidentResponse> = emptyList(),
    val isLoading: Boolean = false,
    val isLoggingOut: Boolean = false,
    // incidents after search and filters; the statistics keep using all incidents
    val filteredIncidents: List<IncidentResponse> = emptyList(),
    val searchQuery: String = "",
    val selectedPriorityFilter: Set<Priority> = emptySet(),
    val selectedStatusFilter: Set<Status> = emptySet(),
    val selectedCategoryFilter: Set<Category> = emptySet(),
    val logoutEvent: Boolean = false,
    val userRole: Role? = null,
    val toastMessage: UiText? = null,
    // asking whether to log out although offline changes were not sent yet (their number)
    val pendingChangesOnLogout: Int? = null
) {
    val hasActiveFilters: Boolean
        get() = IncidentFilterHelper.hasActiveFilters(
            searchQuery, selectedPriorityFilter, selectedStatusFilter, selectedCategoryFilter
        )
}

class MyIncidentListViewModel(
    private val authRepository: AuthRepository,
    private val userRepository: UserRepository,
    private val incidentRepository: IncidentRepository,
    private val session: SessionManager,
    private val incidentDataStore: IncidentDataStore,
    private val localStore: LocalIncidentStore,
    // the name shown for a category, status or priority, e.g. "Verkeer"; searching uses it too
    private val displayName: (Enum<*>) -> String
) : ViewModel() {
    private val _uiState = MutableStateFlow(MyIncidentListUiState())
    val uiState: StateFlow<MyIncidentListUiState> = _uiState.asStateFlow()

    // Updates the state and recomputes the filtered incidents from it
    private fun updateAndFilter(block: (MyIncidentListUiState) -> MyIncidentListUiState) {
        _uiState.update { current ->
            val state = block(current)
            state.copy(
                filteredIncidents = IncidentFilterHelper.filterIncidents(
                    incidents = state.incidents,
                    searchQuery = state.searchQuery,
                    priorityFilter = state.selectedPriorityFilter,
                    statusFilter = state.selectedStatusFilter,
                    categoryFilter = state.selectedCategoryFilter,
                    displayName = displayName
                )
            )
        }
    }

    fun updateSearchQuery(query: String) = updateAndFilter { it.copy(searchQuery = query) }

    fun updatePriorityFilter(priorities: Set<Priority>) = updateAndFilter { it.copy(selectedPriorityFilter = priorities) }

    fun updateStatusFilter(statuses: Set<Status>) = updateAndFilter { it.copy(selectedStatusFilter = statuses) }

    fun updateCategoryFilter(categories: Set<Category>) = updateAndFilter { it.copy(selectedCategoryFilter = categories) }

    fun clearAllFilters() = updateAndFilter {
        it.copy(
            searchQuery = "",
            selectedPriorityFilter = emptySet(),
            selectedStatusFilter = emptySet(),
            selectedCategoryFilter = emptySet()
        )
    }

    init {
        loadUserRole()
        loadUserData()
    }

    private fun loadUserRole() {
        viewModelScope.launch {
            val role = session.userRole()
            _uiState.update { it.copy(userRole = role) }
        }
    }

    private fun loadUserData() {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isLoading = it) }) {
                when (val userResult = userRepository.getCurrentUser()) {
                    is ApiResult.Success -> {
                        _uiState.update { it.copy(user = userResult.data, toastMessage = null) }
                        fetchUserIncidents()
                    }

                    // only an ended session logs out; otherwise (e.g. no connection) the user can try again
                    is ApiResult.Unauthorized -> endSession()
                    else -> showFailure(Res.string.user_data_load_failed, userResult)
                }
            }
        }
    }

    private fun loadUserIncidents() {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isLoading = it) }) {
                fetchUserIncidents()
            }
        }
    }

    private suspend fun fetchUserIncidents() {
        when (val incidentsResult = incidentRepository.getMyIncidents()) {
            is ApiResult.Success -> {
                updateAndFilter { it.copy(incidents = incidentsResult.data, toastMessage = null) }
            }
            is ApiResult.Unauthorized -> endSession()
            // the list keeps showing what was loaded before
            else -> showFailure(Res.string.incidents_load_failed, incidentsResult)
        }
    }

    private fun showFailure(whatFailed: StringResource, result: ApiResult<*>) {
        _uiState.update { it.copy(toastMessage = UiText.failure(whatFailed, result)) }
    }

    // Logging out removes the local data; first ask when offline changes were not sent yet
    fun logout() {
        viewModelScope.launch {
            val pending = localStore.pendingCount.first()
            if (pending > 0) _uiState.update { it.copy(pendingChangesOnLogout = pending) }
            else signOut(keepLocalData = false)
        }
    }

    fun confirmLogout() {
        _uiState.update { it.copy(pendingChangesOnLogout = null) }
        signOut(keepLocalData = false)
    }

    fun cancelLogout() {
        _uiState.update { it.copy(pendingChangesOnLogout = null) }
    }

    // The session ended: back to the login screen, keeping the offline copy and unsent changes
    private fun endSession() = signOut(keepLocalData = true)

    private fun signOut(keepLocalData: Boolean) {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isLoggingOut = it) }) {
                try {
                    authRepository.logout(keepLocalData)
                } finally {
                    updateAndFilter { it.copy(user = null, incidents = emptyList(), logoutEvent = true) }
                }
            }
        }
    }

    fun resetLogoutEvent() {
        _uiState.update { it.copy(logoutEvent = false) }
    }

    fun saveSelectedIncident(incident: IncidentResponse) {
        viewModelScope.launch {
            incidentDataStore.saveSelectedIncident(incident)
        }
    }

    fun refreshIncidents() {
        // the user data did not load the first time, e.g. without a connection: try that again too
        if (_uiState.value.user == null) loadUserData() else loadUserIncidents()
    }

    fun clearToastMessage() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
