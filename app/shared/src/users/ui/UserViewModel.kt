package incident.client.users.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import incident.client.core.network.ApiResult
import incident.client.core.ui.whileLoading
import incident.client.core.util.UiText
import incident.client.resources.Res
import incident.client.resources.profile_update_failed
import incident.client.users.data.UserRepository
import incident.core.users.UpdateUserRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class UserViewModel(
    private val userRepository: UserRepository
) : ViewModel() {

    data class UserUiState(
        val isSaving: Boolean = false,
        val updateSuccess: Boolean = false,
        val errorMessage: UiText? = null,
        val unauthorizedState: Boolean = false
    )

    private val _uiState = MutableStateFlow(UserUiState())
    val uiState: StateFlow<UserUiState> = _uiState.asStateFlow()

    fun updateProfile(
        username: String,
        email: String,
        newPassword: String?
    ) {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isSaving = it) }) {
                _uiState.update { it.copy(errorMessage = null, updateSuccess = false, unauthorizedState = false) }

                val updateRequest = UpdateUserRequest(
                    username = username,
                    email = email,
                    password = newPassword,
                    avatar = null
                )

                val newState = when (val result = userRepository.updateCurrentUser(updateRequest)) {
                    is ApiResult.Success -> UserUiState(updateSuccess = true)
                    is ApiResult.Unauthorized -> UserUiState(unauthorizedState = true)
                    else -> UserUiState(errorMessage = UiText.failure(Res.string.profile_update_failed, result))
                }
                _uiState.update { newState.copy(isSaving = it.isSaving) }
            }
        }
    }

    fun resetUpdateState() {
        _uiState.update { UserUiState(isSaving = it.isSaving) }
    }
}
