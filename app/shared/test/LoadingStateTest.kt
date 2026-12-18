package incident.client

import incident.client.ai.data.AiRepository
import incident.client.core.network.ApiResult
import incident.client.core.platform.PhotoData
import incident.client.core.ui.whileLoading
import incident.client.incidents.data.ImageUploadResponse
import incident.client.incidents.data.IncidentQuery
import incident.client.incidents.data.IncidentRepository
import incident.client.incidents.ui.ReportIncidentUiState
import incident.client.management.ui.IncidentDetailViewModel
import incident.client.management.ui.IncidentManagementViewModel
import incident.core.ai.SimilarIncidentsResponse
import incident.core.ai.StatisticsAnalysisResponse
import incident.core.core.PaginatedItemResponse
import incident.core.incidents.*
import incident.core.users.Role
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.*
import kotlinx.datetime.LocalDateTime
import kotlinx.serialization.json.Json
import kotlin.test.*
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class LoadingStateTest {

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private data class TestState(val value: String, val isLoading: Boolean = false)

    @Test
    fun `whileLoading keeps other state and returns the block result`() = runTest {
        val state = MutableStateFlow(TestState("kept"))

        val result = state.whileLoading({ copy(isLoading = it) }) {
            assertTrue(state.value.isLoading)
            "result"
        }

        assertEquals("result", result)
        assertEquals(TestState("kept"), state.value)
    }

    @Test
    fun `whileLoading resets its flag after an exception`() = runTest {
        val state = MutableStateFlow(TestState("kept"))

        assertFailsWith<IllegalStateException> {
            state.whileLoading({ copy(isLoading = it) }) {
                throw IllegalStateException("failed")
            }
        }

        assertEquals(TestState("kept"), state.value)
    }

    @Test
    fun `whileLoading resets its flag after cancellation`() = runTest {
        val state = MutableStateFlow(TestState("kept"))

        assertFailsWith<CancellationException> {
            state.whileLoading({ copy(isLoading = it) }) {
                throw CancellationException("cancelled")
            }
        }

        assertEquals(TestState("kept"), state.value)
    }

    @Test
    fun `status update remains loading while its incident reload is pending`() = runTest {
        val repository = GatedStatusRepository()
        val viewModel = IncidentDetailViewModel(repository, sessionManager(InMemoryTokenStore()), NoAi)

        viewModel.updateStatus(7, Status.ASSIGNED)

        assertFalse(viewModel.uiState.value.isSaving)
        assertTrue(viewModel.uiState.value.isLoading)

        repository.incidentResult.complete(ApiResult.Success(testIncident(7, Status.ASSIGNED)))
        runCurrent()

        assertFalse(viewModel.uiState.value.isLoading)
        assertFalse(viewModel.uiState.value.isSaving)
    }

    @Test
    fun `new management search stays loading until its result and ignores cancelled search`() = runTest {
        val repository = GatedSearchRepository()
        val viewModel = IncidentManagementViewModel(
            repository,
            sessionManager(InMemoryTokenStore(tokenWithRole(Role.OFFICIAL))),
            { it.name }
        )

        viewModel.updateSearchQuery("old")
        advanceTimeBy(300.milliseconds)
        runCurrent()
        assertTrue(repository.oldSearchStarted)

        viewModel.updateSearchQuery("new")
        runCurrent()
        advanceTimeBy(300.milliseconds)
        runCurrent()
        assertTrue(repository.newSearchStarted)
        assertTrue(viewModel.uiState.value.isLoading)

        repository.newResult.complete(ApiResult.Success(PaginatedItemResponse(listOf(testIncident(2)), 1)))
        runCurrent()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(listOf(2L), viewModel.uiState.value.filteredIncidents.map { it.id })
    }

    @Test
    fun `report submission state is transient in saved JSON`() {
        val json = Json.encodeToString(ReportIncidentUiState(isSubmitting = true))

        assertFalse("isSubmitting" in json)
        assertFalse(Json.decodeFromString<ReportIncidentUiState>(json).isSubmitting)
    }
}

private val testDate = LocalDateTime(2026, 12, 1, 12, 0)

private fun testIncident(id: Long, status: Status = Status.REPORTED) = IncidentResponse(
    reportedBy = null,
    category = Category.OTHER,
    description = "Incident $id",
    latitude = 51.59,
    longitude = 4.78,
    images = emptyList(),
    priority = Priority.LOW,
    status = status,
    createdAt = testDate,
    updatedAt = testDate,
    completedAt = null,
    dueAt = testDate,
    isAnonymous = true,
    licensePlate = null,
    vehicle = null,
    id = id
)

private class GatedStatusRepository : IncidentRepository {
    val incidentResult = CompletableDeferred<ApiResult<IncidentResponse>>()

    override suspend fun changeIncidentStatus(incidentId: Long, status: Status) =
        ApiResult.Success(testIncident(incidentId, status))

    override suspend fun getIncidentById(incidentId: Long) = incidentResult.await()
    override suspend fun getMyIncidents(): ApiResult<List<IncidentResponse>> = error("Not used")
    override suspend fun getAllIncidents(): ApiResult<List<IncidentResponse>> = error("Not used")
    override suspend fun getPaginatedIncidents(
        page: Int,
        pageSize: Int,
        query: IncidentQuery
    ): ApiResult<PaginatedItemResponse<IncidentResponse>> = error("Not used")
    override suspend fun createIncident(createIncidentRequest: CreateIncidentRequest): ApiResult<IncidentResponse> = error("Not used")
    override suspend fun updateIncident(incidentId: Long, updateRequest: UpdateIncidentRequest): ApiResult<IncidentResponse> = error("Not used")
    override suspend fun deleteIncident(incidentId: Long): ApiResult<Unit> = error("Not used")
    override suspend fun changeIncidentPriority(incidentId: Long, priority: Priority): ApiResult<IncidentResponse> = error("Not used")
    override suspend fun uploadImageToIncident(
        incidentId: Long,
        photo: PhotoData,
        description: String
    ): ApiResult<ImageUploadResponse> = error("Not used")
    override suspend fun uploadMultipleImagesToIncident(
        incidentId: Long,
        photos: List<PhotoData>,
        description: String
    ): ApiResult<List<ImageUploadResponse>> = error("Not used")
}

private class GatedSearchRepository : IncidentRepository {
    private val oldResult = CompletableDeferred<ApiResult<PaginatedItemResponse<IncidentResponse>>>()
    val newResult = CompletableDeferred<ApiResult<PaginatedItemResponse<IncidentResponse>>>()
    var oldSearchStarted = false
    var newSearchStarted = false

    override suspend fun getPaginatedIncidents(
        page: Int,
        pageSize: Int,
        query: IncidentQuery
    ): ApiResult<PaginatedItemResponse<IncidentResponse>> = when (query.search) {
        "old" -> {
            oldSearchStarted = true
            oldResult.await()
        }
        "new" -> {
            newSearchStarted = true
            newResult.await()
        }
        else -> error("Unexpected search ${query.search}")
    }

    override suspend fun getMyIncidents(): ApiResult<List<IncidentResponse>> = error("Not used")
    override suspend fun getAllIncidents(): ApiResult<List<IncidentResponse>> = error("Not used")
    override suspend fun getIncidentById(incidentId: Long): ApiResult<IncidentResponse> = error("Not used")
    override suspend fun createIncident(createIncidentRequest: CreateIncidentRequest): ApiResult<IncidentResponse> = error("Not used")
    override suspend fun updateIncident(incidentId: Long, updateRequest: UpdateIncidentRequest): ApiResult<IncidentResponse> = error("Not used")
    override suspend fun deleteIncident(incidentId: Long): ApiResult<Unit> = error("Not used")
    override suspend fun changeIncidentPriority(incidentId: Long, priority: Priority): ApiResult<IncidentResponse> = error("Not used")
    override suspend fun changeIncidentStatus(incidentId: Long, status: Status): ApiResult<IncidentResponse> = error("Not used")
    override suspend fun uploadImageToIncident(
        incidentId: Long,
        photo: PhotoData,
        description: String
    ): ApiResult<ImageUploadResponse> = error("Not used")
    override suspend fun uploadMultipleImagesToIncident(
        incidentId: Long,
        photos: List<PhotoData>,
        description: String
    ): ApiResult<List<ImageUploadResponse>> = error("Not used")
}

private object NoAi : AiRepository {
    override suspend fun getSimilarIncidents(incidentId: Long, language: String): ApiResult<SimilarIncidentsResponse> =
        ApiResult.Unauthorized

    override suspend fun analyseStatistics(language: String): ApiResult<StatisticsAnalysisResponse> =
        ApiResult.Unauthorized
}