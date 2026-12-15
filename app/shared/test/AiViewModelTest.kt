package incident.client

import incident.client.ai.data.AiRepository
import incident.client.core.network.ApiResult
import incident.client.core.platform.PhotoData
import incident.client.core.util.UiText
import incident.client.incidents.data.ImageUploadResponse
import incident.client.incidents.data.IncidentQuery
import incident.client.incidents.data.IncidentRepository
import incident.client.management.ui.IncidentDetailViewModel
import incident.client.management.ui.SimilarIncidentsState
import incident.client.resources.Res
import incident.client.resources.ai_unavailable
import incident.client.statistics.ui.AnalysisState
import incident.client.statistics.ui.StatisticsViewModel
import incident.core.ai.SimilarIncidentResponse
import incident.core.ai.SimilarIncidentsResponse
import incident.core.ai.StatisticsAnalysisResponse
import incident.core.core.PaginatedItemResponse
import incident.core.incidents.*
import incident.core.users.Role
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class AiViewModelTest {

    @BeforeTest
    fun setUp() = Dispatchers.setMain(StandardTestDispatcher())

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val similar = SimilarIncidentResponse(
        id = 2, category = Category.COMMUNAL, status = Status.REPORTED, description = "Lantaarnpaal brandt niet",
        createdAt = date, distanceMeters = 180, reason = "Dezelfde lantaarnpaal"
    )

    private fun detailViewModel(role: Role, ai: FakeAiRepository) = IncidentDetailViewModel(
        SingleIncidentRepository(),
        sessionManager(InMemoryTokenStore(tokenWithRole(role))),
        ai
    )

    @Test
    fun `an official sees the similar incidents after the incident is loaded`() = runTest {
        val ai = FakeAiRepository(similar = ApiResult.Success(SimilarIncidentsResponse(1, listOf(similar))))
        val viewModel = detailViewModel(Role.OFFICIAL, ai)

        viewModel.getIncidentById(1, "nl")
        advanceUntilIdle()

        assertEquals(SimilarIncidentsState.Loaded(listOf(similar)), viewModel.uiState.value.similarIncidents)
        assertEquals(listOf(1L), ai.similarRequests)
        assertEquals(listOf("nl"), ai.similarLanguages)
    }

    @Test
    fun `a citizen gets no AI request`() = runTest {
        val ai = FakeAiRepository(similar = ApiResult.Success(SimilarIncidentsResponse(1, listOf(similar))))
        val viewModel = detailViewModel(Role.USER, ai)

        viewModel.getIncidentById(1, "en")
        advanceUntilIdle()

        assertEquals(SimilarIncidentsState.Idle, viewModel.uiState.value.similarIncidents)
        assertTrue(ai.similarRequests.isEmpty())
    }

    @Test
    fun `an unavailable AI assistant is reported in the card`() = runTest {
        val ai = FakeAiRepository(similar = ApiResult.HttpError(503, "Service Unavailable"))
        val viewModel = detailViewModel(Role.ADMIN, ai)

        viewModel.getIncidentById(1, "en")
        advanceUntilIdle()

        assertEquals(
            SimilarIncidentsState.Failed(UiText.of(Res.string.ai_unavailable)),
            viewModel.uiState.value.similarIncidents
        )
    }

    @Test
    fun `the statistics analysis is made on request`() = runTest {
        val response = StatisticsAnalysisResponse("Er zijn veel open meldingen.", date)
        val ai = FakeAiRepository(analysis = ApiResult.Success(response))
        val viewModel = StatisticsViewModel(
            SingleIncidentRepository(),
            sessionManager(InMemoryTokenStore(tokenWithRole(Role.OFFICIAL))),
            ai
        )
        advanceUntilIdle()
        assertEquals(AnalysisState.Idle, viewModel.uiState.value.analysis)
        assertEquals(0, ai.analysisRequests)

        viewModel.analyse("nl")
        advanceUntilIdle()

        assertEquals(AnalysisState.Done(response), viewModel.uiState.value.analysis)
        assertEquals(1, ai.analysisRequests)
        assertEquals(listOf("nl"), ai.analysisLanguages)
    }
}

private val date = LocalDateTime(2026, 12, 1, 12, 0)

private class FakeAiRepository(
    var similar: ApiResult<SimilarIncidentsResponse> = ApiResult.Unauthorized,
    var analysis: ApiResult<StatisticsAnalysisResponse> = ApiResult.Unauthorized
) : AiRepository {
    val similarRequests = mutableListOf<Long>()
    val similarLanguages = mutableListOf<String>()
    var analysisRequests = 0
    val analysisLanguages = mutableListOf<String>()

    override suspend fun getSimilarIncidents(incidentId: Long, language: String): ApiResult<SimilarIncidentsResponse> {
        similarRequests += incidentId
        similarLanguages += language
        return similar
    }

    override suspend fun analyseStatistics(language: String): ApiResult<StatisticsAnalysisResponse> {
        analysisRequests++
        analysisLanguages += language
        return analysis
    }
}

// Knows one incident (any id); the rest is not used by the tested ViewModels
private class SingleIncidentRepository : IncidentRepository {
    override suspend fun getIncidentById(incidentId: Long): ApiResult<IncidentResponse> = ApiResult.Success(
        IncidentResponse(
            reportedBy = null, category = Category.COMMUNAL, description = "Kapotte lantaarnpaal", latitude = 52.37,
            longitude = 4.89, images = emptyList(), priority = Priority.LOW, status = Status.REPORTED, createdAt = date,
            updatedAt = date, completedAt = null, dueAt = date, isAnonymous = true, id = incidentId
        )
    )

    override suspend fun getAllIncidents(): ApiResult<List<IncidentResponse>> = ApiResult.Success(emptyList())
    override suspend fun getMyIncidents(): ApiResult<List<IncidentResponse>> = TODO()
    override suspend fun getPaginatedIncidents(page: Int, pageSize: Int, query: IncidentQuery): ApiResult<PaginatedItemResponse<IncidentResponse>> = TODO()
    override suspend fun deleteIncident(incidentId: Long): ApiResult<Unit> = TODO()
    override suspend fun createIncident(createIncidentRequest: CreateIncidentRequest): ApiResult<IncidentResponse> = TODO()
    override suspend fun updateIncident(incidentId: Long, updateRequest: UpdateIncidentRequest): ApiResult<IncidentResponse> = TODO()
    override suspend fun changeIncidentPriority(incidentId: Long, priority: Priority): ApiResult<IncidentResponse> = TODO()
    override suspend fun changeIncidentStatus(incidentId: Long, status: Status): ApiResult<IncidentResponse> = TODO()
    override suspend fun uploadImageToIncident(incidentId: Long, photo: PhotoData, description: String): ApiResult<ImageUploadResponse> = TODO()
    override suspend fun uploadMultipleImagesToIncident(incidentId: Long, photos: List<PhotoData>, description: String): ApiResult<List<ImageUploadResponse>> = TODO()
}
