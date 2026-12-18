package incident.client.users.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import incident.client.core.network.ApiResult
import incident.client.core.network.SessionManager
import incident.client.core.ui.whileLoading
import incident.client.core.util.UiText
import incident.client.resources.*
import incident.client.users.data.UserRepository
import incident.core.users.Role
import incident.core.users.UserResponse
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

class UserManagementViewModel(
    private val repository: UserRepository,
    private val session: SessionManager
) : ViewModel() {

    data class UserManagementUiState(
        val userRole: Role? = null,
        val users: List<UserResponse> = emptyList(),
        val isLoading: Boolean = false,
        val isSaving: Boolean = false,
        val unauthorizedState: Boolean = false,
        val showLoadMore: Boolean = false,
        val toastMessage: UiText? = null
    )

    private val _uiState = MutableStateFlow(UserManagementUiState())
    val uiState: StateFlow<UserManagementUiState> = _uiState.asStateFlow()

    private var currentPage = 0
    private val pageSize = 10

    init {
        loadUserRole()
        loadUsers()
    }

    private fun loadUserRole() {
        viewModelScope.launch {
            _uiState.update { it.copy(userRole = session.userRole()) }
        }
    }

    // Shows why the request failed, or asks to log in again when the session expired
    private fun handleFailure(whatFailed: StringResource, result: ApiResult<*>) {
        _uiState.update {
            if (result is ApiResult.Unauthorized) it.copy(unauthorizedState = true)
            else it.copy(toastMessage = UiText.failure(whatFailed, result))
        }
    }

    fun loadUsers() {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isLoading = it) }) {
                when (val result = repository.getAllUsers()) {
                    is ApiResult.Success -> {
                        _uiState.update {
                            it.copy(
                                users = result.data,
                                showLoadMore = result.data.size >= pageSize,
                                toastMessage = null
                            )
                        }
                    }
                    else -> handleFailure(Res.string.users_load_failed, result)
                }
            }
        }
    }

    fun loadMoreUsers() {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isLoading = it) }) {
                currentPage++
                when (val result = repository.getAllUsers()) {
                    is ApiResult.Success -> {
                        val combined = uiState.value.users + result.data
                        _uiState.update { it.copy(users = combined, showLoadMore = result.data.size >= pageSize) }
                    }
                    else -> {
                        currentPage--
                        handleFailure(Res.string.users_load_failed, result)
                    }
                }
            }
        }
    }

    fun changeUserRole(userId: Long, newRole: Role) {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isSaving = it) }) {
                when (val result = repository.updateUserRole(userId, newRole)) {
                    is ApiResult.Success -> {
                        val updated = uiState.value.users.map { user ->
                            if (user.id == userId.toString()) user.copy(role = newRole) else user
                        }
                        _uiState.update { it.copy(users = updated, toastMessage = UiText.of(Res.string.role_updated)) }
                    }
                    else -> handleFailure(Res.string.role_update_failed, result)
                }
            }
        }
    }

    fun deleteUser(userId: Long) {
        viewModelScope.launch {
            _uiState.whileLoading({ copy(isSaving = it) }) {
                when (val result = repository.deleteUser(userId)) {
                    is ApiResult.Success -> {
                        val updated = uiState.value.users.filter { it.id != userId.toString() }
                        _uiState.update { it.copy(users = updated, toastMessage = UiText.of(Res.string.user_deleted)) }
                    }
                    else -> handleFailure(Res.string.user_delete_failed, result)
                }
            }
        }
    }

    fun clearToastMessage() {
        _uiState.update { it.copy(toastMessage = null) }
    }
}
