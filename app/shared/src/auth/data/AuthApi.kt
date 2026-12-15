package incident.client.auth.data

import incident.client.core.network.ApiResult
import incident.client.core.network.ServerConfig
import incident.client.core.network.SessionManager
import incident.client.core.network.performRequest
import incident.core.auth.LoginRequest
import incident.core.auth.TokenResponse
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.http.*

class AuthApi(
    private val client: HttpClient,
    private val session: SessionManager,
    serverConfig: ServerConfig
) {
    private val baseUrl = "${serverConfig.apiUrl}/auth"

    // Wrong credentials give ApiResult.Unauthorized (401), too many attempts HttpError(429)
    suspend fun login(username: String, password: String): ApiResult<TokenResponse> =
        performRequest<TokenResponse>(session, requiresAuth = false) {
            client.post("$baseUrl/login") {
                contentType(ContentType.Application.Json)
                setBody(LoginRequest(username, password))
            }
        }
}
