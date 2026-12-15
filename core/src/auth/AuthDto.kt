package incident.core.auth

import kotlinx.serialization.Serializable

@Serializable
data class LoginRequest(
    val username: String,
    val password: String
)

@Serializable
data class TokenResponse(
    // short-lived access token, sent as "Authorization: Bearer <token>"
    val token: String,
    // long-lived token to get a new access token from /api/auth/refresh without logging in again
    val refreshToken: String? = null
)

@Serializable
data class RefreshTokenRequest(
    val refreshToken: String
)
