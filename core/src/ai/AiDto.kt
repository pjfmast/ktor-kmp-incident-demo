package incident.core.ai

import incident.core.incidents.Category
import incident.core.incidents.Status
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.Serializable

/**
 * Answer of `GET /api/incidents/{id}/similar` (officials): incidents that probably describe the
 * same problem, according to Claude, most similar first.
 */
@Serializable
data class SimilarIncidentsResponse(
    val incidentId: Long,
    val similar: List<SimilarIncidentResponse>
)

@Serializable
data class SimilarIncidentResponse(
    val id: Long,
    val category: Category,
    val status: Status,
    val description: String,
    val createdAt: LocalDateTime,
    // straight-line distance to the incident that was asked about
    val distanceMeters: Int,
    // why Claude considers it similar, in the language that was asked for
    val reason: String
)

/** Body of `POST /api/statistics/analysis` (officials). */
@Serializable
data class StatisticsAnalysisRequest(
    // ISO 639-1 code of the language the analysis is written in, e.g. "nl" or "en"
    val language: String = "nl"
)

/** Answer of `POST /api/statistics/analysis`: Claude's analysis of the current incident statistics. */
@Serializable
data class StatisticsAnalysisResponse(
    val analysis: String,
    val generatedAt: LocalDateTime
)
