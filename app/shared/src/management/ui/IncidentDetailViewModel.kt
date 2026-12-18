package incident.client.management.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import incident.client.ai.data.AiRepository
import incident.client.core.network.ApiResult
import incident.client.core.network.SessionManager
import incident.client.core.ui.whileLoading
import incident.client.core.util.UiText
import incident.client.incidents.data.IncidentRepository
import incident.client.resources.*
import incident.core.ai.SimilarIncidentResponse
import incident.core.incidents.*
import incident.core.users.Role
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

data class IncidentDetailUiState(
    val isLoading: Boolean = false,
    val isSaving: Boolean = false,
    val userRole: Role? = null,
    val currentIncident: IncidentResponse? = null,
    // sent along with the incident; null for an anonymous report
    val reportedUser: ReporterResponse? = null,
    val unauthorizedState: Boolean = false,
    val toastMessage: UiText? = null,
    // incidents about the same problem, found by the AI assistant (officials and admins only)
    val similarIncidents: SimilarIncidentsState = SimilarIncidentsState.Idle
)

sealed interface SimilarIncidentsState {
    data object Idle : SimilarIncidentsState
    data object Loading : SimilarIncidentsState
    data class Loaded(val incidents: List<SimilarIncidentResponse>) : SimilarIncidentsState
    data class Failed(val message: UiText) : SimilarIncidentsState
}

class IncidentDetailViewModel(
    private val incidentRepository: IncidentRepository,
    private val session: SessionManager,
    private val aiRepository: AiRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(IncidentDetailUiState())
    val uiState: StateFlow<IncidentDetailUiState> = _uiState.asStateFlow()
    private var lastLanguage = "en"

    init {
        loadUserRole()
    }

    private fun loadUserRole() {
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(
                userRole = session.userRole()
            )
        }
    }

    private fun showToast(message: UiText) {
        _uiState.value = _uiState.value.copy(toastMessage = message)
    }

    // Shows why the request failed, or asks to log in again when the session expired
    private fun handleFailure(whatFailed: StringResource, result: ApiResult<*>) {
        if (result is ApiResult.Unauthorized) {
            _uiState.value = _uiState.value.copy(unauthorizedState = true)
        } else {
            showToast(UiText.failure(whatFailed, result))
        }
    }

    fun getIncidentById(incidentId: Long, language: String) {
        lastLanguage = language
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isLoading = it) }) {
                when (val result = incidentRepository.getIncidentById(incidentId)) {
                    is ApiResult.Success -> {
                        val incident = result.data
                        _uiState.value = _uiState.value.copy(
                            currentIncident = incident,
                            reportedUser = incident.reporter.takeUnless { incident.isAnonymous }
                        )
                        loadSimilarIncidents(incident.id, language)
                    }
                    else -> handleFailure(Res.string.incident_load_failed, result)
                }
            }
        }
    }

    // Asks the server (Claude) for incidents about the same problem; runs on its own, so the
    // incident is shown right away and the similar ones appear when they are known
    private fun loadSimilarIncidents(incidentId: Long, language: String) {
        viewModelScope.launch {
            val role = session.userRole()
            if (role != Role.OFFICIAL && role != Role.ADMIN) return@launch
            // a reload after a change (status, priority) keeps the current list visible meanwhile
            _uiState.update {
                if (it.similarIncidents is SimilarIncidentsState.Loaded) it
                else it.copy(similarIncidents = SimilarIncidentsState.Loading)
            }
            val state = when (val result = aiRepository.getSimilarIncidents(incidentId, language)) {
                is ApiResult.Success -> SimilarIncidentsState.Loaded(result.data.similar)
                is ApiResult.HttpError if result.code == 503 ->
                    SimilarIncidentsState.Failed(UiText.of(Res.string.ai_unavailable))
                else -> SimilarIncidentsState.Failed(UiText.failure(Res.string.similar_incidents_failed, result))
            }
            _uiState.update { it.copy(similarIncidents = state) }
        }
    }

    fun clearCurrentIncident() {
        _uiState.value = _uiState.value.copy(currentIncident = null, similarIncidents = SimilarIncidentsState.Idle)
        clearReportedUser()
    }

    fun clearReportedUser() {
        _uiState.value = _uiState.value.copy(reportedUser = null)
    }

    fun updatePriority(incidentId: Long, priority: Priority) {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isSaving = it) }) {
                when (val result = incidentRepository.changeIncidentPriority(incidentId, priority)) {
                    is ApiResult.Success -> {
                        getIncidentById(incidentId, lastLanguage)
                        showToast(UiText.of(Res.string.priority_updated))
                    }
                    else -> handleFailure(Res.string.priority_update_failed, result)
                }
            }
        }
    }

    fun updateStatus(incidentId: Long, status: Status) {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isSaving = it) }) {
                when (val result = incidentRepository.changeIncidentStatus(incidentId, status)) {
                    is ApiResult.Success -> {
                        getIncidentById(incidentId, lastLanguage)
                        showToast(UiText.of(Res.string.status_updated))
                    }
                    else -> handleFailure(Res.string.status_update_failed, result)
                }
            }
        }
    }

    fun deleteIncident(incidentId: Long) {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isSaving = it) }) {
                when (val result = incidentRepository.deleteIncident(incidentId)) {
                    is ApiResult.Success -> showToast(UiText.of(Res.string.incident_deleted_successfully))
                    else -> handleFailure(Res.string.incident_delete_failed, result)
                }
            }
        }
    }

    fun updateLocation(incidentId: Long, latitude: Double, longitude: Double) {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isSaving = it) }) {
                val updateRequest = UpdateIncidentRequest(
                    latitude = latitude,
                    longitude = longitude
                )
                when (val result = incidentRepository.updateIncident(incidentId, updateRequest)) {
                    is ApiResult.Success -> {
                        getIncidentById(incidentId, lastLanguage)
                        showToast(UiText.of(Res.string.location_updated))
                    }
                    else -> handleFailure(Res.string.location_update_failed, result)
                }
            }
        }
    }

    fun clearToastMessage() {
        _uiState.value = _uiState.value.copy(toastMessage = null)
    }
}
