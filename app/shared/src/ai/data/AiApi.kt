package incident.client.ai.data

import incident.client.core.network.ApiResult
import incident.client.core.network.ServerConfig
import incident.client.core.network.SessionManager
import incident.client.core.network.performRequest
import incident.core.ai.SimilarIncidentsResponse
import incident.core.ai.StatisticsAnalysisRequest
import incident.core.ai.StatisticsAnalysisResponse
import io.ktor.client.*
import io.ktor.client.request.*
import io.ktor.http.*

/**
 * The AI features of the server (officials and admins). The server calls Claude; the app never
 * talks to an LLM directly. A `503` means the AI assistant is not available on the server.
 */
class AiApi(
    private val client: HttpClient,
    private val session: SessionManager,
    serverConfig: ServerConfig
) {
    private val baseUrl = serverConfig.apiUrl

    suspend fun getSimilarIncidents(incidentId: Long, language: String): ApiResult<SimilarIncidentsResponse> =
        performRequest(session) { token ->
            client.get("$baseUrl/incidents/$incidentId/similar") {
                header("Authorization", "Bearer $token")
                parameter("language", language)
            }
        }

    suspend fun analyseStatistics(language: String): ApiResult<StatisticsAnalysisResponse> =
        performRequest(session) { token ->
            client.post("$baseUrl/statistics/analysis") {
                header("Authorization", "Bearer $token")
                contentType(ContentType.Application.Json)
                setBody(StatisticsAnalysisRequest(language))
            }
        }
}
