package incident.client.ai.data

import incident.client.core.network.ApiResult
import incident.core.ai.SimilarIncidentsResponse
import incident.core.ai.StatisticsAnalysisResponse

// An interface so the ViewModels can be tested without the server
@MustUseReturnValues
interface AiRepository {
    suspend fun getSimilarIncidents(incidentId: Long, language: String): ApiResult<SimilarIncidentsResponse>
    suspend fun analyseStatistics(language: String): ApiResult<StatisticsAnalysisResponse>
}

class DefaultAiRepository(private val aiApi: AiApi) : AiRepository {
    override suspend fun getSimilarIncidents(incidentId: Long, language: String) =
        aiApi.getSimilarIncidents(incidentId, language)

    override suspend fun analyseStatistics(language: String) =
        aiApi.analyseStatistics(language)
}
