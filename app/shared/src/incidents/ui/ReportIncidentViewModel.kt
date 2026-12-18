package incident.client.incidents.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import incident.client.core.network.ApiResult
import incident.client.core.platform.PhotoStorage
import incident.client.core.platform.ioDispatcher
import incident.client.core.ui.whileLoading
import incident.client.core.util.UiText
import incident.client.incidents.data.IncidentRepository
import incident.client.incidents.data.VehicleRepository
import incident.client.incidents.ui.components.LICENSE_PLATE_LENGTH
import incident.client.resources.*
import incident.core.incidents.Category
import incident.core.incidents.CreateIncidentRequest
import incident.core.incidents.IncidentResponse
import incident.core.incidents.Priority
import incident.core.vehicles.VehicleResponse
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json

@Serializable
data class ReportIncidentUiState(
    val selectedCategory: Category = Category.COMMUNAL,
    val description: String = "",
    // without dashes, only sent for Category.CAR_NUISANCE
    val licensePlate: String = "",
    // the RDW registration of a complete license plate, so the reporter can check brand, model and color
    val vehicleLookup: VehicleLookup = VehicleLookup.IDLE,
    val vehicle: VehicleResponse? = null,
    val photos: List<String> = emptyList(),
    val latitude: Double? = null,
    val longitude: Double? = null,
    val errorMessage: UiText? = null,
    val showSuccessDialog: Boolean = false,
    val createdIncident: IncidentResponse? = null,
    val showPermissionDeniedWarning: Boolean = false,
    val showImageSourceDialog: Boolean = false,
    val shouldRequestLocationPermission: Boolean = false,
    val shouldUseCurrentLocation: Boolean = false,
    @Transient val isSubmitting: Boolean = false
)

@Serializable
enum class VehicleLookup {
    IDLE, LOADING, FOUND, NOT_FOUND, ERROR
}

class ReportIncidentViewModel(
    private val repository: IncidentRepository,
    private val savedStateHandle: SavedStateHandle,
    private val vehicleRepository: VehicleRepository,
    private val photoStorage: PhotoStorage
) : ViewModel() {

    private companion object {
        const val UI_STATE_KEY = "report_incident_ui_state"
    }

    private val _uiState = MutableStateFlow(
        savedStateHandle.get<String>(UI_STATE_KEY)?.let { jsonString ->
            runCatching { Json.decodeFromString<ReportIncidentUiState>(jsonString) }.getOrNull()
        } ?: ReportIncidentUiState()
    )
    val uiState = _uiState.asStateFlow()

    private fun updateState(block: (ReportIncidentUiState) -> ReportIncidentUiState) {
        _uiState.update { currentState ->
            val newState = block(currentState)
            savedStateHandle[UI_STATE_KEY] = Json.encodeToString(newState)
            newState
        }
    }

    fun updateCategory(category: Category) =
        updateState { it.copy(selectedCategory = category) }

    fun updateDescription(description: String) =
        updateState { it.copy(description = description) }

    private var vehicleLookupJob: Job? = null

    init {
        // a lookup that was running when the state was saved (e.g. process death) is started again
        val state = _uiState.value
        if (state.vehicleLookup == VehicleLookup.LOADING) lookUpVehicle(state.licensePlate)
    }

    fun updateLicensePlate(licensePlate: String) {
        if (licensePlate == _uiState.value.licensePlate) return

        vehicleLookupJob?.cancel()
        updateState { it.copy(licensePlate = licensePlate, vehicle = null, vehicleLookup = VehicleLookup.IDLE) }
        if (licensePlate.length == LICENSE_PLATE_LENGTH) lookUpVehicle(licensePlate)
    }

    private fun lookUpVehicle(licensePlate: String) {
        vehicleLookupJob?.cancel()
        vehicleLookupJob = viewModelScope.launch {
            updateState { it.copy(vehicleLookup = VehicleLookup.LOADING) }

            val [lookup, vehicle] = when (val result = vehicleRepository.getVehicle(licensePlate)) {
                is ApiResult.Success -> VehicleLookup.FOUND to result.data
                is ApiResult.HttpError if result.code == 404 -> VehicleLookup.NOT_FOUND to null
                else -> VehicleLookup.ERROR to null
            }
            // ignore the answer when the plate was changed in the meantime
            if (_uiState.value.licensePlate == licensePlate) {
                updateState { it.copy(vehicleLookup = lookup, vehicle = vehicle) }
            }
        }
    }

    fun addPhoto(uri: String) =
        updateState { it.copy(photos = it.photos + uri) }

    fun removePhoto(uri: String) =
        updateState { it.copy(photos = it.photos - uri) }

    fun updateLocation(latitude: Double, longitude: Double) =
        updateState {
            it.copy(latitude = latitude, longitude = longitude, errorMessage = null)
        }

    fun clearLocation() =
        updateState { it.copy(latitude = null, longitude = null) }

    fun showLocationError(message: UiText) =
        updateState { it.copy(errorMessage = message) }

    fun requestUseCurrentLocation() =
        updateState {
            it.copy(shouldRequestLocationPermission = true, shouldUseCurrentLocation = true)
        }

    fun onLocationPermissionHandled() =
        updateState { it.copy(shouldRequestLocationPermission = false) }

    fun onCurrentLocationUsed() =
        updateState { it.copy(shouldUseCurrentLocation = false) }

    fun showImageSourceDialog() =
        updateState { it.copy(showImageSourceDialog = true) }

    fun dismissImageSourceDialog() =
        updateState { it.copy(showImageSourceDialog = false) }

    fun dismissPermissionWarning() =
        updateState { it.copy(showPermissionDeniedWarning = false) }

    fun onPhotoPermissionResult(granted: Boolean) {
        if (granted) {
            showImageSourceDialog()
        } else {
            updateState { it.copy(showPermissionDeniedWarning = true) }
        }
    }

    fun submitReport() {
        val state = _uiState.value

        // Local 'val' for latitude and longitude to avoid null checks later
        val latitude = state.latitude
        val longitude = state.longitude

        // Validate description first
        if (state.description.isBlank()) {
            setError(UiText.of(Res.string.error_description_required))
            return
        }

        // Validate a location is selected:
        if (latitude == null || longitude == null) {
            setError(UiText.of(Res.string.error_location_required))
            return
        }

        // The license plate is optional, but when entered it must be complete
        val licensePlate = state.licensePlate.takeIf { state.selectedCategory == Category.CAR_NUISANCE && it.isNotEmpty() }
        if (licensePlate != null && licensePlate.length != LICENSE_PLATE_LENGTH) {
            setError(UiText.of(Res.string.error_incomplete_license_plate))
            return
        }

        viewModelScope.launch {
            _uiState.whileLoading({ copy(isSubmitting = it) }) {
                val result = repository.createIncident(
                    CreateIncidentRequest(
                        category = state.selectedCategory,
                        description = state.description,
                        latitude = latitude,
                        longitude = longitude,
                        priority = Priority.LOW,
                        licensePlate = licensePlate
                    )
                )

                when (result) {
                    is ApiResult.Success -> handleIncidentCreated(state.photos, result.data)
                    else -> setError(UiText.failure(Res.string.report_failed, result))
                }
            }
        }
    }

    private suspend fun handleIncidentCreated(photos: List<String>, incident: IncidentResponse) {
        // The incident is created; a photo that fails is reported, but does not undo the report
        var uploadFailure: UiText? = null
        photos.forEach { ref ->
            val photo = withContext(ioDispatcher) { photoStorage.load(ref) } ?: return@forEach
            val result = repository.uploadImageToIncident(
                incidentId = incident.id,
                photo = photo,
                description = ""
            )
            if (result !is ApiResult.Success) {
                uploadFailure = UiText.failure(UiText.of(Res.string.image_upload_failed, photo.fileName), result)
            }
        }
        // e.g. delete the app's own camera shots; the form is reset after the success dialog
        withContext(NonCancellable + ioDispatcher) { photos.forEach { photoStorage.discard(it) } }

        updateState {
            it.copy(showSuccessDialog = true, createdIncident = incident, errorMessage = uploadFailure)
        }
    }

    private fun setError(message: UiText) =
        updateState { it.copy(errorMessage = message) }

    fun dismissSuccessDialog() =
        updateState { it.copy(showSuccessDialog = false) }

    fun resetForm() =
        updateState { ReportIncidentUiState(selectedCategory = Category.COMMUNAL) }
}