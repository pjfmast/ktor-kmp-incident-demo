package incident.client

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import incident.client.auth.data.AuthRepository
import incident.client.auth.ui.AutoLoginState
import incident.client.auth.ui.LoginError
import incident.client.auth.ui.LoginState
import incident.client.auth.ui.LoginViewModel
import incident.client.core.network.ApiResult
import incident.client.core.platform.PhotoData
import incident.client.core.platform.PhotoStorage
import incident.client.incidents.data.ImageUploadResponse
import incident.client.incidents.data.IncidentQuery
import incident.client.incidents.data.IncidentRepository
import incident.client.incidents.data.VehicleRepository
import incident.client.incidents.ui.ReportIncidentViewModel
import incident.client.incidents.ui.VehicleLookup
import incident.client.management.ui.IncidentManagementViewModel
import incident.core.core.PaginatedItemResponse
import incident.core.incidents.*
import incident.core.users.Role
import incident.core.vehicles.VehicleResponse
import kotlinx.coroutines.*
import kotlinx.coroutines.test.*
import kotlinx.datetime.LocalDateTime
import kotlinx.io.IOException
import kotlin.test.*

// (only paths without string resources are tested: the R class is not available in these JVM tests)
@OptIn(ExperimentalCoroutinesApi::class)
class ViewModelTest {

    @BeforeTest
    fun setUp() {
        // viewModelScope runs on Main; runTest shares this dispatcher's virtual clock
        Dispatchers.setMain(StandardTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    // --- Login ----------------------------------------------------------------------------------

    private class FakeAuthRepository(
        var result: ApiResult<Unit>,
        private val savedToken: suspend () -> String? = { null }
    ) : AuthRepository {
        override suspend fun login(username: String, password: String) = result
        override suspend fun getSavedToken(): String? = savedToken()
        override suspend fun logout(keepLocalData: Boolean) {}
    }

    private fun TestScope.loginWith(result: ApiResult<Unit>): LoginState {
        val viewModel = LoginViewModel(FakeAuthRepository(result))
        viewModel.login("ron", "pwd")
        advanceUntilIdle()
        return viewModel.uiState.value.loginState
    }

    @Test
    fun `login shows why it failed`() = runTest {
        assertEquals(LoginState.Success, loginWith(ApiResult.Success(Unit)))
        assertEquals(LoginState.Error(LoginError.INVALID_CREDENTIALS), loginWith(ApiResult.Unauthorized))
        assertEquals(LoginState.Error(LoginError.TOO_MANY_ATTEMPTS), loginWith(ApiResult.HttpError(429, "Too Many Requests")))
        assertEquals(LoginState.Error(LoginError.SERVER), loginWith(ApiResult.HttpError(500, "Internal Server Error")))
        assertEquals(LoginState.Error(LoginError.NETWORK), loginWith(ApiResult.NetworkError(IOException())))
    }

    @Test
    fun `login without username or password is not sent`() = runTest {
        val viewModel = LoginViewModel(FakeAuthRepository(ApiResult.Success(Unit)))
        viewModel.login(" ", "pwd")
        assertEquals(LoginState.Error(LoginError.EMPTY_FIELDS), viewModel.uiState.value.loginState)
    }

    @Test
    fun `auto login reports whether a saved token exists`() = runTest {
        val withToken = LoginViewModel(FakeAuthRepository(ApiResult.Success(Unit)) { "token" })
        withToken.checkAutoLogin()
        advanceUntilIdle()
        assertEquals(AutoLoginState.TokenFound, withToken.uiState.value.autoLoginState)

        val withoutToken = LoginViewModel(FakeAuthRepository(ApiResult.Success(Unit)))
        withoutToken.checkAutoLogin()
        advanceUntilIdle()
        assertEquals(AutoLoginState.NoToken, withoutToken.uiState.value.autoLoginState)
    }

    @Test
    fun `a cancellation exception from saved token lookup reports an error`() = runTest {
        val viewModel = LoginViewModel(
            FakeAuthRepository(ApiResult.Success(Unit)) {
                throw CancellationException("token lookup timed out")
            }
        )

        viewModel.checkAutoLogin()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.autoLoginState is AutoLoginState.Error)
    }

    @Test
    fun `auto login remains checking when its coroutine is cancelled`() = runTest {
        val viewModel = LoginViewModel(
            FakeAuthRepository(ApiResult.Success(Unit)) { awaitCancellation() }
        )

        viewModel.checkAutoLogin()
        advanceUntilIdle()
        viewModel.viewModelScope.cancel()
        advanceUntilIdle()

        assertEquals(AutoLoginState.Checking, viewModel.uiState.value.autoLoginState)
    }

    // --- Vehicle lookup when reporting ----------------------------------------------------------

    private class FakeVehicleRepository(val result: ApiResult<VehicleResponse>) : VehicleRepository {
        val requested = mutableListOf<String>()
        override suspend fun getVehicle(licensePlate: String): ApiResult<VehicleResponse> {
            requested += licensePlate
            return result
        }
    }

    private fun TestScope.lookUp(
        plate: String,
        vehicles: FakeVehicleRepository
    ): ReportIncidentViewModel {
        val viewModel = ReportIncidentViewModel(FakeIncidentRepository(), SavedStateHandle(), vehicles, NoPhotos)
        viewModel.updateLicensePlate(plate)
        advanceUntilIdle()
        return viewModel
    }

    @Test
    fun `a complete license plate is looked up at the RDW`() = runTest {
        val nissan = VehicleResponse("Z797HL", "NISSAN", "QASHQAI", "Grijs")
        val vehicles = FakeVehicleRepository(ApiResult.Success(nissan))

        (val vehicleLookup, val vehicle) = lookUp("Z797HL", vehicles).uiState.value
        assertEquals(VehicleLookup.FOUND, vehicleLookup)
        assertEquals(nissan, vehicle)
        assertEquals(listOf("Z797HL"), vehicles.requested)
    }

    @Test
    fun `an incomplete license plate is not looked up`() = runTest {
        val vehicles = FakeVehicleRepository(ApiResult.HttpError(404, "Not Found"))

        assertEquals(VehicleLookup.IDLE, lookUp("Z797", vehicles).uiState.value.vehicleLookup)
        assertEquals(emptyList(), vehicles.requested)
    }

    @Test
    fun `an unknown plate and a failed lookup are told apart`() = runTest {
        assertEquals(
            VehicleLookup.NOT_FOUND,
            lookUp("XX999X", FakeVehicleRepository(ApiResult.HttpError(404, "Not Found"))).uiState.value.vehicleLookup
        )
        assertEquals(
            VehicleLookup.ERROR,
            lookUp("XX999X", FakeVehicleRepository(ApiResult.NetworkError(IOException()))).uiState.value.vehicleLookup
        )
    }

    // --- Officials' list: paging, search and filters by the server ------------------------------

    @Test
    fun `list loads a page at a time`() = runTest {
        val incidents = FakeIncidentRepository(total = 45)
        val viewModel = managementViewModel(incidents)

        viewModel.refreshIncidents()
        advanceUntilIdle()
        assertEquals(20, viewModel.uiState.value.filteredIncidents.size)
        assertEquals(45, viewModel.uiState.value.totalCount)
        assertTrue(viewModel.uiState.value.showLoadMore)

        viewModel.loadMoreIncidents()
        advanceUntilIdle()
        viewModel.loadMoreIncidents()
        advanceUntilIdle()
        assertEquals((1L..45L).toList(), viewModel.uiState.value.filteredIncidents.map { it.id })
        assertFalse(viewModel.uiState.value.showLoadMore)
        assertEquals(listOf(1, 2, 3), incidents.requests.map { it.page })
    }

    @Test
    fun `typing a search waits for the user to stop and searches on the server`() = runTest {
        val incidents = FakeIncidentRepository(total = 5)
        val viewModel = managementViewModel(incidents, displayName = { if (it == Category.TRAFFIC) "Verkeer" else it.name })

        viewModel.updateSearchQuery("v")
        viewModel.updateSearchQuery("ve")
        viewModel.updateSearchQuery("verk")
        viewModel.updateStatusFilter(setOf(Status.ASSIGNED))
        advanceUntilIdle()

        // one request, with the final search and the category whose Dutch name matches
        (val search, val searchCategories, val statuses) = incidents.requests.single().query
        assertEquals("verk", search)
        assertEquals(setOf(Category.TRAFFIC), searchCategories)
        assertEquals(setOf(Status.ASSIGNED), statuses)
    }

    @Test
    fun `map loads every matching incident`() = runTest {
        val incidents = FakeIncidentRepository(total = 250)
        val viewModel = managementViewModel(incidents)

        viewModel.loadAllIncidents()
        advanceUntilIdle()
        assertEquals(250, viewModel.uiState.value.filteredIncidents.size)
        assertFalse(viewModel.uiState.value.showLoadMore)
        assertEquals(listOf(100, 100, 100), incidents.requests.map { it.pageSize })
    }

    @Test
    fun `role comes from the session`() = runTest {
        val viewModel = managementViewModel(FakeIncidentRepository(total = 0))
        advanceUntilIdle()
        assertEquals(Role.OFFICIAL, viewModel.uiState.value.userRole)
    }

    private fun managementViewModel(
        incidents: IncidentRepository,
        displayName: (Enum<*>) -> String = { it.name }
    ) = IncidentManagementViewModel(
        incidents,
        sessionManager(InMemoryTokenStore(tokenWithRole(Role.OFFICIAL))),
        displayName
    )
}

private val date = LocalDateTime(2026, 10, 23, 12, 0)

private fun incident(id: Long) = IncidentResponse(
    reportedBy = null, category = Category.OTHER, description = "Incident $id", latitude = 51.59, longitude = 4.78,
    images = emptyList(), priority = Priority.LOW, status = Status.REPORTED, createdAt = date, updatedAt = date,
    completedAt = null, dueAt = date, isAnonymous = true, licensePlate = null, vehicle = null, id = id
)

// Pages through [total] incidents with ids 1..total; only what the tested ViewModels use is implemented
private class FakeIncidentRepository(private val total: Int = 0) : IncidentRepository {
    data class Request(val page: Int, val pageSize: Int, val query: IncidentQuery)

    val requests = mutableListOf<Request>()

    override suspend fun getPaginatedIncidents(
        page: Int,
        pageSize: Int,
        query: IncidentQuery
    ): ApiResult<PaginatedItemResponse<IncidentResponse>> {
        requests += Request(page, pageSize, query)
        val ids = (1L..total.toLong()).drop((page - 1) * pageSize).take(pageSize)
        return ApiResult.Success(PaginatedItemResponse(ids.map(::incident), total))
    }

    override suspend fun deleteIncident(incidentId: Long): ApiResult<Unit> = ApiResult.Success(Unit)

    override suspend fun getMyIncidents(): ApiResult<List<IncidentResponse>> = TODO()
    override suspend fun getAllIncidents(): ApiResult<List<IncidentResponse>> = TODO()
    override suspend fun getIncidentById(incidentId: Long): ApiResult<IncidentResponse> = TODO()
    override suspend fun createIncident(createIncidentRequest: CreateIncidentRequest): ApiResult<IncidentResponse> = TODO()
    override suspend fun updateIncident(incidentId: Long, updateRequest: UpdateIncidentRequest): ApiResult<IncidentResponse> = TODO()
    override suspend fun changeIncidentPriority(incidentId: Long, priority: Priority): ApiResult<IncidentResponse> = TODO()
    override suspend fun changeIncidentStatus(incidentId: Long, status: Status): ApiResult<IncidentResponse> = TODO()
    override suspend fun uploadImageToIncident(incidentId: Long, photo: PhotoData, description: String): ApiResult<ImageUploadResponse> = TODO()
    override suspend fun uploadMultipleImagesToIncident(incidentId: Long, photos: List<PhotoData>, description: String): ApiResult<List<ImageUploadResponse>> = TODO()
}

private object NoPhotos : PhotoStorage {
    override suspend fun load(ref: String): PhotoData? = null
    override suspend fun discard(ref: String) = Unit
    override suspend fun deleteStaleTemporaryFiles() = Unit
}
