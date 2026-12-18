package incident.client.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import incident.client.auth.data.AuthRepository
import incident.client.core.network.ApiResult
import incident.client.core.util.UiText
import incident.client.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LoginUiState(
    val loginState: LoginState = LoginState.Idle,
    val autoLoginState: AutoLoginState = AutoLoginState.Checking
)

class LoginViewModel(
    private val repository: AuthRepository
) : ViewModel() {

    // Consolidated uiState
    private val _uiState = MutableStateFlow(LoginUiState())
    val uiState: StateFlow<LoginUiState> = _uiState.asStateFlow()

    fun login(username: String, password: String) {
        if (username.isBlank() || password.isBlank()) {
            _uiState.update { it.copy(loginState = LoginState.Error(LoginError.EMPTY_FIELDS)) }
            return
        }

        _uiState.update { it.copy(loginState = LoginState.Loading) }

        viewModelScope.launch {
            val result = repository.login(username, password)

            val newState = when (result) {
                is ApiResult.Success -> LoginState.Success
                ApiResult.Unauthorized -> LoginState.Error(LoginError.INVALID_CREDENTIALS)
                is ApiResult.HttpError -> LoginState.Error(
                    if (result.code == 429) LoginError.TOO_MANY_ATTEMPTS else LoginError.SERVER
                )
                is ApiResult.NetworkError -> LoginState.Error(LoginError.NETWORK)
                is ApiResult.Timeout -> LoginState.Error(LoginError.TIMEOUT)
                is ApiResult.Unknown -> LoginState.Error(LoginError.UNKNOWN)
            }
            _uiState.update { it.copy(loginState = newState) }
        }
    }

    fun checkAutoLogin() {
        viewModelScope.launch {
            try {
                val token = repository.getSavedToken()
                val state = if (!token.isNullOrEmpty()) AutoLoginState.TokenFound else AutoLoginState.NoToken
                _uiState.update { it.copy(autoLoginState = state) }
            } catch (e: Exception) {
                if (e is CancellationException) currentCoroutineContext().ensureActive()
                _uiState.update {
                    it.copy(autoLoginState = AutoLoginState.Error(UiText.of(Res.string.saved_login_check_failed)))
                }
            }
        }
    }

    fun clearLoginState() {
        _uiState.update { it.copy(loginState = LoginState.Idle) }
    }
}

sealed class LoginState {
    data object Idle : LoginState()
    data object Loading : LoginState()
    data object Success : LoginState()
    data class Error(val reason: LoginError) : LoginState()
}

// Why logging in failed; the screen shows a matching (translated) message
enum class LoginError {
    EMPTY_FIELDS,
    INVALID_CREDENTIALS,
    TOO_MANY_ATTEMPTS,
    // no connection with the server, e.g. no internet or no local network permission
    NETWORK,
    TIMEOUT,
    SERVER,
    UNKNOWN
}

sealed class AutoLoginState {
    data object Checking : AutoLoginState()
    data object TokenFound : AutoLoginState()
    data object NoToken : AutoLoginState()
    data class Error(val message: UiText) : AutoLoginState()
}
