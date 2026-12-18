package incident.client.incidents.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import incident.client.core.network.ApiResult
import incident.client.core.ui.whileLoading
import incident.client.incidents.data.IncidentDataStore
import incident.client.incidents.data.IncidentRepository
import incident.core.incidents.Category
import incident.core.incidents.IncidentResponse
import incident.core.incidents.UpdateIncidentRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class MyIncidentDetailViewModel(
    private val incidentRepository: IncidentRepository,
    private val incidentDataStore: IncidentDataStore
) : ViewModel() {

    // The screen shows a (translated) message for these results
    data class MyIncidentDetailUiState(
        val isSaving: Boolean = false,
        val updateResult: ApiResult<IncidentResponse>? = null,
        val deleteResult: ApiResult<Unit>? = null
    )

    private val _uiState = MutableStateFlow(MyIncidentDetailUiState())
    val uiState: StateFlow<MyIncidentDetailUiState> = _uiState.asStateFlow()

    val selectedIncident = incidentDataStore.selectedIncident

    fun updateIncident(
        incidentId: Long,
        category: Category? = null,
        description: String? = null,
        latitude: Double? = null,
        longitude: Double? = null
    ) {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isSaving = it) }) {
                val updateRequest = UpdateIncidentRequest(
                    category = category,
                    description = description,
                    latitude = latitude,
                    longitude = longitude
                )

                val result = incidentRepository.updateIncident(incidentId, updateRequest)
                if (result is ApiResult.Success) incidentDataStore.saveSelectedIncident(result.data)
                _uiState.update { it.copy(updateResult = result) }
            }
        }
    }

    fun deleteIncident(incidentId: Long) {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isSaving = it) }) {
                val result = incidentRepository.deleteIncident(incidentId)
                _uiState.update { it.copy(deleteResult = result) }
            }
        }
    }

    fun resetUpdateResult() {
        _uiState.update { it.copy(updateResult = null) }
    }

    fun resetDeleteResult() {
        _uiState.update { it.copy(deleteResult = null) }
    }

    fun clearSelectedIncident() {
        viewModelScope.launch {
            incidentDataStore.clearSelectedIncident()
        }
    }
}
