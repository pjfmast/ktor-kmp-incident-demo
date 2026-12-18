package incident.client.auth.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import incident.client.core.network.ApiResult
import incident.client.core.ui.whileLoading
import incident.client.core.util.UiText
import incident.client.resources.*
import incident.client.users.data.UserRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RegisterUiState(
    val state: RegisterState = RegisterState.Idle
)

class RegisterViewModel(
    private val userRepository: UserRepository
) : ViewModel() {
    private val _uiState = MutableStateFlow(RegisterUiState())
    val uiState: StateFlow<RegisterUiState> = _uiState.asStateFlow()

    private companion object {
        const val MIN_PASSWORD_LENGTH = 6

        // The same pattern as Android's Patterns.EMAIL_ADDRESS, so validation is identical on every platform
        val EMAIL_ADDRESS = Regex(
            "[a-zA-Z0-9+._%\\-]{1,256}@[a-zA-Z0-9][a-zA-Z0-9\\-]{0,64}(\\.[a-zA-Z0-9][a-zA-Z0-9\\-]{0,25})+"
        )
    }

    fun register(username: String, password: String, email: String, confirmPassword: String) {
        val validationError = when {
            username.isBlank() || password.isBlank() || email.isBlank() || confirmPassword.isBlank() ->
                UiText.of(Res.string.error_fill_in_all_fields)
            password != confirmPassword -> UiText.of(Res.string.error_passwords_do_not_match)
            password.length < MIN_PASSWORD_LENGTH ->
                UiText.of(Res.string.error_password_too_short, MIN_PASSWORD_LENGTH.toString())
            !isValidEmail(email) -> UiText.of(Res.string.error_invalid_email)
            else -> null
        }
        if (validationError != null) {
            _uiState.update { it.copy(state = RegisterState.Error(validationError)) }
            return
        }

        viewModelScope.launch {
            _uiState.whileLoading(
                setLoading = { loading ->
                    when {
                        loading -> copy(state = RegisterState.Loading)
                        state is RegisterState.Loading -> copy(state = RegisterState.Idle)
                        else -> this
                    }
                }
            ) {
                val newState = when (val result = userRepository.register(username, password, email, null)) {
                    is ApiResult.Success -> RegisterState.Success
                    else -> RegisterState.Error(UiText.failure(Res.string.registration_failed, result))
                }
                _uiState.update { it.copy(state = newState) }
            }
        }
    }

    fun clearRegisterState() {
        _uiState.update { it.copy(state = RegisterState.Idle) }
    }

    private fun isValidEmail(email: String): Boolean = EMAIL_ADDRESS.matches(email)
}

sealed class RegisterState {
    object Idle : RegisterState()
    object Loading : RegisterState()
    object Success : RegisterState()
    data class Error(val message: UiText) : RegisterState()
}
