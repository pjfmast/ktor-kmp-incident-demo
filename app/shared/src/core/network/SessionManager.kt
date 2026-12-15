package incident.client.core.network

import incident.client.auth.data.TokenStore
import incident.core.auth.RefreshTokenRequest
import incident.core.auth.TokenResponse
import incident.core.users.Role
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*
import io.ktor.http.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the user logged in: the access token is valid for an hour, after that [refresh] trades the
 * refresh token for a new pair, see performRequest.
 */
class SessionManager(
    private val client: HttpClient,
    val tokenStore: TokenStore,
    serverConfig: ServerConfig
) {
    private val refreshUrl = "${serverConfig.apiUrl}/auth/refresh"

    // several requests can fail with 401 at the same time; only the first one refreshes
    private val refreshMutex = Mutex()

    suspend fun accessToken(): String? = tokenStore.getToken()

    // the role in the access token decides which screens are shown; the server checks it again
    suspend fun userRole(): Role? {
        val token = accessToken() ?: return null
        val roleString = JwtDecoder.getRoleFromToken(token)?.uppercase() ?: return null
        return runCatching { Role.valueOf(roleString) }.getOrNull()
    }

    /**
     * A new access token to replace [expiredToken]. Unauthorized (and the tokens are removed) when
     * the session cannot be renewed, so the user has to log in again. Network failures are thrown,
     * the tokens stay: the next request tries again.
     */
    suspend fun refresh(expiredToken: String): ApiResult<String> = refreshMutex.withLock {
        val current = tokenStore.getToken()
        // another request already refreshed (or logged out) while this one waited for the lock
        if (current != expiredToken) {
            return@withLock if (current != null) ApiResult.Success(current) else ApiResult.Unauthorized
        }
        val refreshToken = tokenStore.getRefreshToken() ?: run {
            tokenStore.clearToken()
            return@withLock ApiResult.Unauthorized
        }

        val response = client.post(refreshUrl) {
            contentType(ContentType.Application.Json)
            setBody(RefreshTokenRequest(refreshToken))
        }
        when {
            response.status.isSuccess() -> {
                val tokens = response.body<TokenResponse>()
                tokenStore.saveTokens(tokens.token, tokens.refreshToken)
                ApiResult.Success(tokens.token)
            }
            // expired, or the password was changed: log in again
            response.status == HttpStatusCode.Unauthorized || response.status == HttpStatusCode.BadRequest -> {
                tokenStore.clearToken()
                ApiResult.Unauthorized
            }
            // e.g. 429 or a server error: keep the session, the user can try again
            else -> ApiResult.HttpError(response.status.value, response.status.description)
        }
    }

    suspend fun logout() = tokenStore.clearToken()
}
