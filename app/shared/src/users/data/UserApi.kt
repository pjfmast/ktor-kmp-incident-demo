package incident.client.users.data

import incident.client.core.network.ApiResult
import incident.client.core.network.ServerConfig
import incident.client.core.network.SessionManager
import incident.client.core.network.performRequest
import incident.core.auth.*
import incident.core.core.*
import incident.core.incidents.*
import incident.core.users.*
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.http.*

class UserApi(
    private val client: HttpClient,
    private val session: SessionManager,
    serverConfig: ServerConfig
) {
    private val baseUrl = "${serverConfig.apiUrl}/users"

    // Public endpoint
    suspend fun register(
        username: String,
        password: String,
        email: String,
        avatar: String?
    ): ApiResult<Unit> =
        performRequest(session, requiresAuth = false) { _ ->
            client.post("$baseUrl/register") {
                contentType(ContentType.Application.Json)
                setBody(CreateUserRequest(username, password, email, avatar))
            }
        }

    suspend fun getCurrentUser(): ApiResult<UserResponse> =
        performRequest(session) { token ->
            client.get("$baseUrl/me") {
                header("Authorization", "Bearer $token")
            }
        }

    suspend fun updateCurrentUser(updateRequest: UpdateUserRequest): ApiResult<UserResponse> =
        performRequest(session) { token ->
            client.put("$baseUrl/me") {
                header("Authorization", "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(updateRequest)
            }
        }

    suspend fun getAllUsers(): ApiResult<List<UserResponse>> =
        performRequest(session) { token ->
            client.get(baseUrl) {
                header("Authorization", "Bearer $token")
            }
        }

    suspend fun getUserById(id: Long): ApiResult<UserResponse> =
        performRequest(session) { token ->
            client.get("$baseUrl/$id") {
                header("Authorization", "Bearer $token")
            }
        }

    suspend fun updateUserRole(id: Long, role: Role): ApiResult<UserResponse> {
        return performRequest(session) { token ->
            client.put("$baseUrl/$id/role") {
                header("Authorization", "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(UpdateRoleRequest(role))
            }
        }
    }

    suspend fun deleteUser(id: Long): ApiResult<Unit> =
        performRequest(session) { token ->
            client.delete("$baseUrl/$id") {
                header("Authorization", "Bearer $token")
            }
        }

    suspend fun getUserIncidents(id: Long): ApiResult<List<IncidentResponse>> =
        performRequest(session) { token ->
            client.get("$baseUrl/$id/incidents") {
                header("Authorization", "Bearer $token")
            }
        }
}
