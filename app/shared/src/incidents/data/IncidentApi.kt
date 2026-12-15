package incident.client.incidents.data

import incident.client.core.network.ApiResult
import incident.client.core.network.ServerConfig
import incident.client.core.network.SessionManager
import incident.client.core.platform.PhotoData
import incident.client.core.network.performRequest
import incident.core.auth.*
import incident.core.core.*
import incident.core.incidents.*
import incident.core.users.*
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.http.*

class IncidentApi(
    private val client: HttpClient,
    private val session: SessionManager,
    serverConfig: ServerConfig
) {
    private val baseUrl = serverConfig.apiUrl

    suspend fun getMyIncidents(): ApiResult<List<IncidentResponse>> =
        performRequest(session) { token ->
            client.get("$baseUrl/incidents/my-incidents") {
                header("Authorization", "Bearer $token")
            }
        }

    suspend fun getAllIncidents(): ApiResult<List<IncidentResponse>> =
        performRequest(session) { token ->
            client.get("$baseUrl/incidents") {
                header("Authorization", "Bearer $token")
            }
        }

    suspend fun getPaginatedIncidents(
        page: Int = 1,
        pageSize: Int = 10,
        query: IncidentQuery = IncidentQuery()
    ): ApiResult<PaginatedItemResponse<IncidentResponse>> =
        performRequest(session) { token ->
            client.get("$baseUrl/incidents/paginated") {
                header("Authorization", "Bearer $token")
                parameter("page", page)
                parameter("pageSize", pageSize)
                if (query.search.isNotBlank()) parameter("search", query.search.trim())
                query.searchCategories.forEach { parameter("searchCategory", it.name) }
                query.searchStatuses.forEach { parameter("searchStatus", it.name) }
                query.searchPriorities.forEach { parameter("searchPriority", it.name) }
                query.categories.forEach { parameter("category", it.name) }
                query.statuses.forEach { parameter("status", it.name) }
                query.priorities.forEach { parameter("priority", it.name) }
            }
        }

    suspend fun getIncidentById(incidentId: Long): ApiResult<IncidentResponse> =
        performRequest(session) { token ->
            client.get("$baseUrl/incidents/$incidentId") {
                header("Authorization", "Bearer $token")
            }
        }

    // Public endpoint: create without authorization
    // [anonymous]: without the token of a logged-in user, for a report that was made anonymously offline
    suspend fun createIncident(request: CreateIncidentRequest, anonymous: Boolean = false): ApiResult<IncidentResponse> =
        performRequest(session, requiresAuth = false, optionalAuth = !anonymous) { token ->
            client.post("$baseUrl/incidents") {
                contentType(ContentType.Application.Json)
                token?.let { bearerAuth(it) }
                setBody(request)
            }
        }

    suspend fun updateIncident(
        incidentId: Long,
        request: UpdateIncidentRequest
    ): ApiResult<IncidentResponse> =
        performRequest(session) { token ->
            client.put("$baseUrl/incidents/$incidentId") {
                header("Authorization", "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        }

    suspend fun deleteIncident(incidentId: Long): ApiResult<Unit> =
        performRequest(session) { token ->
            client.delete("$baseUrl/incidents/$incidentId") {
                header("Authorization", "Bearer $token")
            }
        }

    suspend fun changeIncidentStatus(
        incidentId: Long,
        status: Status
    ): ApiResult<IncidentResponse> =
        performRequest(session) { token ->
            client.patch("$baseUrl/incidents/$incidentId/status") {
                header("Authorization", "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(ChangeStatusRequest(status))
            }
        }

    suspend fun changeIncidentPriority(
        incidentId: Long,
        priority: Priority
    ): ApiResult<IncidentResponse> =
        performRequest(session) { token ->
            client.patch("$baseUrl/incidents/$incidentId/priority") {
                header("Authorization", "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(ChangePriorityRequest(priority))
            }
        }

    // Public: Upload image without authorization
// Public: Upload image without authorization
    suspend fun uploadImageToIncident(
        incidentId: Long,
        photo: PhotoData,
        description: String = ""
    ): ApiResult<ImageUploadResponse> =
        performRequest(session, requiresAuth = false, optionalAuth = true) { token ->
            client.post("$baseUrl/incidents/$incidentId/images") {
                token?.let { bearerAuth(it) }
                setBody(
                    MultiPartFormDataContent(
                        formData {
                            if (description.isNotEmpty()) append("description", description)
                            append(
                                "image",
                                photo.bytes,
                                headers = Headers.build {
                                    append(
                                        HttpHeaders.ContentDisposition,
                                        "form-data; name=\"image\"; filename=\"${photo.fileName}\""
                                    )
                                    append(HttpHeaders.ContentType, photo.contentType)
                                }
                            )
                        }
                    )
                )
            }
        }

    suspend fun uploadMultipleImagesToIncident(
        incidentId: Long,
        photos: List<PhotoData>,
        description: String = ""
    ): ApiResult<List<ImageUploadResponse>> =
        performRequest(session, requiresAuth = false, optionalAuth = true) { token ->
            require(photos.isNotEmpty()) { "No photos provided" }

            client.post("$baseUrl/incidents/$incidentId/images") {
                header("Authorization", "Bearer $token")
                setBody(
                    MultiPartFormDataContent(
                        formData {
                            if (description.isNotEmpty()) append("description", description)
                            photos.forEachIndexed { index, photo ->
                                append(
                                    "image$index",
                                    photo.bytes,
                                    headers = Headers.build {
                                        append(
                                            HttpHeaders.ContentDisposition,
                                            "form-data; name=\"image$index\"; filename=\"${photo.fileName}\""
                                        )
                                        append(HttpHeaders.ContentType, photo.contentType)
                                    }
                                )
                            }
                        }
                    )
                )
            }
        }
}
