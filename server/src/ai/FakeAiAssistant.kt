package incident.server.ai

import incident.core.incidents.IncidentStatistics

/**
 * [AiAssistant] for tests: returns fixed answers and records what it was asked. With
 * [unavailable] it behaves like a server without Claude credentials.
 */
class FakeAiAssistant(
    var similarIds: List<Long> = emptyList(),
    var analysis: String = "Analyse",
    var unavailable: Boolean = false
) : AiAssistant {
    val similarityRequests = mutableListOf<Pair<IncidentForAi, List<IncidentForAi>>>()
    var analysisRequests = 0

    override suspend fun findSimilar(
        incident: IncidentForAi,
        candidates: List<IncidentForAi>,
        language: String
    ): List<SimilarityMatch> {
        if (unavailable) throw AiUnavailableException("AI not configured")
        similarityRequests += incident to candidates
        return similarIds.map { SimilarityMatch(it, "same problem") }
    }

    override suspend fun analyseStatistics(statistics: IncidentStatistics, language: String): String {
        if (unavailable) throw AiUnavailableException("AI not configured")
        analysisRequests++
        return analysis
    }
}
