package incident.client

import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import incident.client.core.network.ApiResult
import incident.client.core.offline.Connectivity
import incident.client.core.offline.IncidentDatabase
import incident.client.core.offline.LocalIncidentStore
import incident.client.core.offline.SyncManager
import incident.client.core.offline.SyncTrigger
import incident.client.core.platform.PhotoData
import incident.client.incidents.data.ImageUploadResponse
import incident.client.incidents.data.IncidentQuery
import incident.client.incidents.data.IncidentRepository
import incident.client.incidents.data.OfflineIncidentRepository
import incident.core.core.PaginatedItemResponse
import incident.core.incidents.*
import incident.core.users.Role
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.datetime.LocalDateTime
import kotlinx.io.IOException

/**
 * The offline support end to end: OfflineIncidentRepository and SyncManager on a real Room 3
 * database (SQLite in memory), against a fake server that can be switched off.
 */
class OfflineSyncTest {

    private val database = Room.inMemoryDatabaseBuilder<IncidentDatabase>()
        .setDriver(BundledSQLiteDriver())
        .build()
    private val store = LocalIncidentStore(database)
    private val server = FakeServer()
    private val connectivity = Connectivity()
    private val repository = OfflineIncidentRepository(
        server, store, connectivity,
        sessionManager(InMemoryTokenStore(tokenWithRole(Role.OFFICIAL))),
        SyncTrigger()
    )
    private val sync = SyncManager(server, store, connectivity, SyncTrigger())

    @AfterTest
    fun close() = database.close()

    @Test
    fun `what was loaded online is shown offline`(): Unit = runBlocking {
        server.add(incident(1, "Kapotte lantaarnpaal"), incident(2, "Zinkgat", Category.TRAFFIC))
        assertTrue(repository.getAllIncidents() is ApiResult.Success)

        server.online = false
        assertEquals(setOf(1L, 2L), (repository.getAllIncidents() as ApiResult.Success).data.map { it.id }.toSet())
        assertEquals("Zinkgat", (repository.getIncidentById(2) as ApiResult.Success).data.description)
        val page = repository.getPaginatedIncidents(1, 10, IncidentQuery(categories = setOf(Category.TRAFFIC)))
        assertEquals(listOf(2L), (page as ApiResult.Success).data.data.map { it.id })
        assertTrue(connectivity.offline.value)
    }

    @Test
    fun `an offline change is shown at once and sent when the server is back`(): Unit = runBlocking {
        server.add(incident(1, "Kapotte lantaarnpaal"))
        assertTrue(repository.getAllIncidents() is ApiResult.Success)
        server.online = false

        val changed = repository.changeIncidentStatus(1, Status.ASSIGNED)
        assertEquals(Status.ASSIGNED, (changed as ApiResult.Success).data.status)
        assertEquals(1, store.pendingCount.first())
        assertEquals(Status.REPORTED, server.incidents.getValue(1).status)

        server.online = true
        assertTrue(sync.syncNow())
        assertEquals(Status.ASSIGNED, server.incidents.getValue(1).status)
        assertEquals(0, store.pendingCount.first())
        assertEquals(Status.ASSIGNED, store.byId(1)?.status)
    }

    @Test
    fun `several offline changes of one incident are all applied, in order`(): Unit = runBlocking {
        server.add(incident(1, "Kapotte lantaarnpaal"))
        assertTrue(repository.getAllIncidents() is ApiResult.Success)
        server.online = false

        assertTrue(repository.changeIncidentStatus(1, Status.ASSIGNED) is ApiResult.Success)
        assertTrue(repository.changeIncidentPriority(1, Priority.HIGH) is ApiResult.Success)
        assertTrue(repository.updateIncident(1, UpdateIncidentRequest(description = "Twee lantaarnpalen kapot")) is ApiResult.Success)

        server.online = true
        assertTrue(sync.syncNow())
        val onServer = server.incidents.getValue(1)
        assertEquals(Status.ASSIGNED, onServer.status)
        assertEquals(Priority.HIGH, onServer.priority)
        assertEquals("Twee lantaarnpalen kapot", onServer.description)
        assertTrue(database.noticeDao().all().first().isEmpty())
    }

    @Test
    fun `a conflicting offline change is not applied and the user is told`(): Unit = runBlocking {
        server.add(incident(1, "Kapotte lantaarnpaal"))
        assertTrue(repository.getAllIncidents() is ApiResult.Success)
        server.online = false
        assertEquals(Status.RESOLVED, (repository.changeIncidentStatus(1, Status.RESOLVED) as ApiResult.Success).data.status)

        // meanwhile a colleague changed the incident on the server
        server.change(1) { it.copy(priority = Priority.CRITICAL) }

        server.online = true
        assertTrue(sync.syncNow())
        assertEquals(Status.REPORTED, server.incidents.getValue(1).status)
        assertEquals(Priority.CRITICAL, store.byId(1)?.priority)
        assertEquals(Status.REPORTED, store.byId(1)?.status)
        assertEquals(1, database.noticeDao().all().first().size)
    }

    @Test
    fun `a change of an incident deleted on the server meanwhile is skipped with a notice`(): Unit = runBlocking {
        server.add(incident(1, "Kapotte lantaarnpaal"))
        assertTrue(repository.getAllIncidents() is ApiResult.Success)
        server.online = false
        assertTrue(repository.changeIncidentPriority(1, Priority.HIGH) is ApiResult.Success)
        server.incidents.remove(1)

        server.online = true
        assertTrue(sync.syncNow())
        assertNull(store.byId(1))
        assertEquals(1, database.noticeDao().all().first().size)
    }

    @Test
    fun `a report made offline gets its server id, with its photo and later changes`(): Unit = runBlocking {
        server.online = false
        val created = repository.createIncident(CreateIncidentRequest(Category.COMMUNAL, "Losse stoeptegel", 51.59, 4.78))
        val localId = (created as ApiResult.Success).data.id
        assertTrue(localId < 0)
        assertTrue(repository.uploadImageToIncident(localId, PhotoData("tegel.jpg", byteArrayOf(1, 2, 3))) is ApiResult.Success)
        assertTrue(repository.changeIncidentPriority(localId, Priority.NORMAL) is ApiResult.Success)
        assertEquals(listOf(localId), store.mine().map { it.id })

        server.online = true
        assertTrue(sync.syncNow())
        val onServer = server.incidents.values.single()
        assertEquals("Losse stoeptegel", onServer.description)
        assertEquals(Priority.NORMAL, onServer.priority)
        assertEquals(listOf("tegel.jpg"), server.uploads[onServer.id]?.toList())
        assertNull(store.byId(localId))
        assertEquals(listOf(onServer.id), store.mine().map { it.id })
    }

    @Test
    fun `an anonymous report made offline is sent anonymously`(): Unit = runBlocking {
        val anonymousRepository = OfflineIncidentRepository(server, store, connectivity, sessionManager(InMemoryTokenStore()), SyncTrigger())
        server.online = false
        assertTrue(anonymousRepository.createIncident(CreateIncidentRequest(Category.OTHER, "Anoniem", 51.59, 4.78)) is ApiResult.Success)

        server.online = true
        assertTrue(sync.syncNow())
        assertEquals(listOf(true), server.createdAnonymously)
    }

    @Test
    fun `a change the server refuses is dropped with a notice`(): Unit = runBlocking {
        server.add(incident(1, "Kapotte lantaarnpaal"))
        assertTrue(repository.getAllIncidents() is ApiResult.Success)
        server.online = false
        assertTrue(repository.deleteIncident(1) is ApiResult.Success)
        assertTrue((repository.getAllIncidents() as ApiResult.Success).data.isEmpty())

        server.online = true
        server.refuseDeletes = true
        assertTrue(sync.syncNow())
        assertEquals(1L, store.byId(1)?.id)
        assertEquals(1, database.noticeDao().all().first().size)
    }

    @Test
    fun `nothing is lost while the server stays unreachable`(): Unit = runBlocking {
        server.add(incident(1, "Kapotte lantaarnpaal"))
        assertTrue(repository.getAllIncidents() is ApiResult.Success)
        server.online = false
        assertTrue(repository.changeIncidentStatus(1, Status.ASSIGNED) is ApiResult.Success)

        assertTrue(!sync.syncNow())
        assertEquals(1, store.pendingCount.first())
    }

    @Test
    fun `another user logging in removes the previous user's local data`(): Unit = runBlocking {
        server.add(incident(1, "Kapotte lantaarnpaal"))
        assertTrue(repository.getAllIncidents() is ApiResult.Success)
        store.saveUser(incident.core.users.UserResponse("Sophie", "s@example.com", Role.OFFICIAL, id = "5"))

        store.onLogin("Sophie")
        assertEquals(1, store.all().size)
        store.onLogin("Henk")
        assertTrue(store.all().isEmpty())
    }
}

private var clock = 0

private fun timestamp(): LocalDateTime {
    clock++
    return LocalDateTime(2026, 12, 1, 12, clock / 60, clock % 60)
}

private fun incident(id: Long, description: String, category: Category = Category.COMMUNAL): IncidentResponse {
    val now = timestamp()
    return IncidentResponse(
        reportedBy = 5, category = category, description = description, latitude = 51.59, longitude = 4.78,
        images = emptyList(), priority = Priority.LOW, status = Status.REPORTED, createdAt = now, updatedAt = now,
        completedAt = null, dueAt = now, isAnonymous = false, id = id
    )
}

// The server, as far as the offline support uses it; updatedAt changes with every change, like the real one
private class FakeServer : IncidentRepository {
    var online = true
    var refuseDeletes = false
    val incidents = linkedMapOf<Long, IncidentResponse>()
    val uploads = mutableMapOf<Long, MutableList<String>>()
    val createdAnonymously = mutableListOf<Boolean>()
    private var nextId = 100L

    fun add(vararg list: IncidentResponse) = list.forEach { incidents[it.id] = it }

    fun change(id: Long, block: (IncidentResponse) -> IncidentResponse): IncidentResponse {
        val changed = block(incidents.getValue(id)).copy(updatedAt = timestamp())
        incidents[id] = changed
        return changed
    }

    private fun <T> call(block: () -> ApiResult<T>): ApiResult<T> =
        if (online) block() else ApiResult.NetworkError(IOException("offline"))

    private fun <T> found(id: Long, block: () -> T): ApiResult<T> =
        if (id in incidents) ApiResult.Success(block()) else ApiResult.HttpError(404, "Not Found")

    override suspend fun getMyIncidents() = call { ApiResult.Success(incidents.values.toList()) }
    override suspend fun getAllIncidents() = call { ApiResult.Success(incidents.values.toList()) }
    override suspend fun getPaginatedIncidents(page: Int, pageSize: Int, query: IncidentQuery) =
        call { ApiResult.Success(PaginatedItemResponse(incidents.values.toList(), incidents.size)) }
    override suspend fun getIncidentById(incidentId: Long) = call { found(incidentId) { incidents.getValue(incidentId) } }

    override suspend fun createIncident(createIncidentRequest: CreateIncidentRequest) = call { create(createIncidentRequest, false) }
    override suspend fun createIncidentAnonymously(createIncidentRequest: CreateIncidentRequest) = call { create(createIncidentRequest, true) }

    private fun create(request: CreateIncidentRequest, anonymous: Boolean): ApiResult<IncidentResponse> {
        createdAnonymously += anonymous
        val created = incident(nextId++, request.description, request.category).copy(priority = request.priority, isAnonymous = anonymous)
        incidents[created.id] = created
        return ApiResult.Success(created)
    }

    override suspend fun updateIncident(incidentId: Long, updateRequest: UpdateIncidentRequest) = call {
        found(incidentId) { change(incidentId) { it.copy(description = updateRequest.description ?: it.description) } }
    }
    override suspend fun changeIncidentPriority(incidentId: Long, priority: Priority) = call {
        found(incidentId) { change(incidentId) { it.copy(priority = priority) } }
    }
    override suspend fun changeIncidentStatus(incidentId: Long, status: Status) = call {
        found(incidentId) { change(incidentId) { it.copy(status = status) } }
    }
    override suspend fun deleteIncident(incidentId: Long): ApiResult<Unit> = call {
        if (refuseDeletes) ApiResult.HttpError(403, "Forbidden") else found(incidentId) { incidents.remove(incidentId); Unit }
    }
    override suspend fun uploadImageToIncident(incidentId: Long, photo: PhotoData, description: String) = call {
        found(incidentId) { uploads.getOrPut(incidentId) { mutableListOf() } += photo.fileName; ImageUploadResponse("ok") }
    }
    override suspend fun uploadMultipleImagesToIncident(incidentId: Long, photos: List<PhotoData>, description: String) =
        call<List<ImageUploadResponse>> { TODO() }
}
