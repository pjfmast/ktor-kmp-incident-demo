package incident.client.users.ui

import incident.client.core.util.UiText
import incident.client.resources.*

object ChangeUserValidationHelper {

    // The first problem in the form, or null when it can be sent; the screen shows it as a toast
    fun validateUserProfile(
        username: String,
        email: String,
        currentPassword: String,
        newPassword: String,
        confirmPassword: String
    ): UiText? {
        val isChangingPassword = currentPassword.isNotBlank() ||
                newPassword.isNotBlank() ||
                confirmPassword.isNotBlank()

        return when {
            username.isBlank() -> UiText.of(Res.string.error_username_required)
            username.length < MIN_USERNAME_LENGTH ->
                UiText.of(Res.string.error_username_too_short, MIN_USERNAME_LENGTH.toString())
            email.isBlank() -> UiText.of(Res.string.error_email_required)
            !isValidEmail(email) -> UiText.of(Res.string.error_invalid_email)
            !isChangingPassword -> null
            currentPassword.isBlank() -> UiText.of(Res.string.error_current_password_required)
            newPassword.isBlank() -> UiText.of(Res.string.error_new_password_required)
            newPassword.length < MIN_PASSWORD_LENGTH ->
                UiText.of(Res.string.error_password_too_short, MIN_PASSWORD_LENGTH.toString())
            confirmPassword.isBlank() -> UiText.of(Res.string.error_confirm_password_required)
            newPassword != confirmPassword -> UiText.of(Res.string.error_passwords_do_not_match)
            else -> null
        }
    }

    private const val MIN_USERNAME_LENGTH = 3
    private const val MIN_PASSWORD_LENGTH = 6

    private val EMAIL_REGEX = Regex("^[A-Z0-9._%+-]+@[A-Z0-9.-]+\\.[A-Z]{2,6}$", RegexOption.IGNORE_CASE)

    private fun isValidEmail(email: String): Boolean = EMAIL_REGEX.matches(email)
}
