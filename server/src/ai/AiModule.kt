@file:OptIn(io.ktor.utils.io.ExperimentalKtorApi::class)

package incident.server.ai

import incident.server.auth.RoleAuthScheme
import incident.server.auth.authenticateWith
import incident.core.ai.StatisticsAnalysisRequest
import incident.core.core.ApiError
import incident.core.users.Role
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.plugins.*
import io.ktor.server.plugins.ratelimit.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.util.*

// Every call can cost a Claude request, so the AI endpoints have their own (per IP) limit
val AI_RATE_LIMIT = RateLimitName("ai")

/**
 * The AI features for officials (and admins):
 * - `GET /api/incidents/{incidentId}/similar?language=nl`: incidents about the same problem
 * - `POST /api/statistics/analysis` with [StatisticsAnalysisRequest]: an analysis of the statistics
 *
 * Without Claude credentials both answer `503 Service Unavailable`.
 */
fun Application.aiModule(
    similarIncidentFinder: SimilarIncidentFinder,
    statisticsAnalyst: StatisticsAnalyst,
    roleAuth: RoleAuthScheme
) {
    routing {
        authenticateWith(roleAuth, roles = setOf(Role.OFFICIAL)) {
            rateLimit(AI_RATE_LIMIT) {
                get("/api/incidents/{incidentId}/similar") {
                    val incidentId: Long by call.pathParameters
                    val language = call.request.queryParameters["language"].toLanguage()
                    withAi {
                        val response = similarIncidentFinder.find(incidentId, language)
                            ?: throw NotFoundException("Incident with id $incidentId not found")
                        call.respond(response)
                    }
                }
                post("/api/statistics/analysis") {
                    val request = call.receive<StatisticsAnalysisRequest?>() ?: StatisticsAnalysisRequest()
                    withAi { call.respond(statisticsAnalyst.analyse(request.language.toLanguage())) }
                }
            }
        }
    }
}

private suspend fun RoutingContext.withAi(block: suspend () -> Unit) {
    try {
        block()
    } catch (e: AiUnavailableException) {
        call.application.environment.log.warn("AI request failed: {}", e.message)
        call.respond(HttpStatusCode.ServiceUnavailable, ApiError("The AI assistant is not available, please try again later"))
    }
}

// Only languages the app has translations for; anything else gets Dutch
private fun String?.toLanguage(): String = when (this?.lowercase()) {
    "en" -> "en"
    else -> "nl"
}
