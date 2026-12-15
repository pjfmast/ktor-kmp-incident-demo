package incident.server.ai

import incident.core.incidents.Category
import incident.core.incidents.IncidentStatistics
import incident.core.incidents.Status
import kotlinx.datetime.LocalDateTime

/**
 * What the server asks an LLM. The production implementation is [ClaudeAiAssistant]; tests use
 * [FakeAiAssistant] so they never call the Claude API.
 */
@MustUseReturnValues
interface AiAssistant {
    /**
     * Picks the [candidates] that probably describe the same problem as [incident], most similar
     * first, each with a short [SimilarityMatch.reason] written in [language].
     */
    suspend fun findSimilar(
        incident: IncidentForAi,
        candidates: List<IncidentForAi>,
        language: String
    ): List<SimilarityMatch>

    /** A short analysis of [statistics] for officials, written in [language]. */
    suspend fun analyseStatistics(statistics: IncidentStatistics, language: String): String
}

/**
 * The part of an incident that is sent to the LLM. Deliberately no reporter (name, e-mail, id),
 * photos or exact coordinates: only the distance to the incident that is compared.
 */
data class IncidentForAi(
    val id: Long,
    val category: Category,
    val status: Status,
    val description: String,
    val createdAt: LocalDateTime,
    val distanceMeters: Int,
    val licensePlate: String?
)

data class SimilarityMatch(val id: Long, val reason: String)

/** The LLM cannot be used: no credentials configured, the API failed, or the request was declined. */
class AiUnavailableException(message: String, cause: Throwable? = null) : Exception(message, cause)
