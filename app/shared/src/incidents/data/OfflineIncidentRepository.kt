package incident.client.incidents.data

import incident.client.core.network.ApiResult
import incident.client.core.network.SessionManager
import incident.client.core.offline.Connectivity
import incident.client.core.offline.CreatePayload
import incident.client.core.offline.LocalIncidentStore
import incident.client.core.offline.OperationType
import incident.client.core.offline.SyncTrigger
import incident.client.core.platform.PhotoData
import incident.client.core.network.map
import incident.core.core.PaginatedItemResponse
import incident.core.incidents.*
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlinx.serialization.json.Json

/**
 * [IncidentRepository] that keeps working offline, on top of the server ([remote]) and the local
 * Room database ([store]):
 * - Reading: asks the server and stores the answer locally; when the server cannot be reached
 *   (network error, timeout) it answers from the local copy instead.
 * - Changing: sends the change to the server; when it cannot be reached, the change is applied to
 *   the local copy and queued, and the [incident.client.core.offline.SyncManager] sends it later.
 *   Once an incident has queued changes, later changes to it are queued as well, so they reach
 *   the server in the order they were made.
 *
 * The ViewModels see no difference: they get the (local) result as a success.
 */
class OfflineIncidentRepository(
    private val remote: IncidentRepository,
    private val store: LocalIncidentStore,
    private val connectivity: Connectivity,
    private val session: SessionManager,
    private val syncTrigger: SyncTrigger
) : IncidentRepository {

    private val json = Json { ignoreUnknownKeys = true }

    // --- reading --------------------------------------------------------------------------------

    override suspend fun getMyIncidents(): ApiResult<List<IncidentResponse>> {
        val result = remote.getMyIncidents()
        if (connectivity.record(result)) return ApiResult.Success(store.mine())
        if (result is ApiResult.Success) store.replaceFromServer(result.data, mine = true)
        return result.map { store.mine() }
    }

    override suspend fun getAllIncidents(): ApiResult<List<IncidentResponse>> {
        val result = remote.getAllIncidents()
        if (connectivity.record(result)) return ApiResult.Success(store.all())
        if (result is ApiResult.Success) store.replaceFromServer(result.data, mine = false)
        return result.map { store.all() }
    }

    override suspend fun getPaginatedIncidents(
        page: Int,
        pageSize: Int,
        query: IncidentQuery
    ): ApiResult<PaginatedItemResponse<IncidentResponse>> {
        val result = remote.getPaginatedIncidents(page, pageSize, query)
        if (connectivity.record(result)) {
            val matching = store.all().filter { it.matches(query) }
            return ApiResult.Success(PaginatedItemResponse(matching.drop((page - 1) * pageSize).take(pageSize), matching.size))
        }
        if (result !is ApiResult.Success) return result
        store.saveFromServer(result.data.data)
        // show the local version of incidents that have offline changes, hide those deleted offline
        val shown = result.data.data.mapNotNull { incident ->
            if (store.hasPendingFor(incident.id)) store.byId(incident.id) else incident
        }
        return ApiResult.Success(result.data.copy(data = shown))
    }

    override suspend fun getIncidentById(incidentId: Long): ApiResult<IncidentResponse> {
        // created offline: only known here until it is synchronised
        if (incidentId < 0) return store.byId(incidentId)?.let { ApiResult.Success(it) } ?: notFound()

        val result = remote.getIncidentById(incidentId)
        if (connectivity.record(result)) return store.byId(incidentId)?.let { ApiResult.Success(it) } ?: result
        if (result !is ApiResult.Success) return result
        if (store.hasPendingFor(incidentId)) return store.byId(incidentId)?.let { ApiResult.Success(it) } ?: result
        store.saveFromServer(listOf(result.data))
        return result
    }

    // --- changing -------------------------------------------------------------------------------

    override suspend fun createIncident(createIncidentRequest: CreateIncidentRequest): ApiResult<IncidentResponse> {
        val anonymous = session.accessToken() == null
        val result = remote.createIncident(createIncidentRequest)
        if (!connectivity.record(result)) {
            if (result is ApiResult.Success) store.saveFromServer(listOf(result.data), mine = !anonymous)
            return result
        }

        val local = createdLocally(createIncidentRequest, anonymous, store.newLocalId())
        store.saveLocal(local, pending = true, mine = !anonymous)
        store.enqueue(local.id, OperationType.CREATE, json.encodeToString(CreatePayload(createIncidentRequest, anonymous)), null)
        syncTrigger.request()
        return ApiResult.Success(local)
    }

    override suspend fun updateIncident(incidentId: Long, updateRequest: UpdateIncidentRequest): ApiResult<IncidentResponse> =
        change(incidentId, OperationType.UPDATE, json.encodeToString(updateRequest), { remote.updateIncident(incidentId, updateRequest) }) {
            val category = updateRequest.category ?: it.category
            it.copy(
                category = category,
                description = updateRequest.description ?: it.description,
                latitude = updateRequest.latitude ?: it.latitude,
                longitude = updateRequest.longitude ?: it.longitude,
                // as on the server: a license plate only belongs to a car nuisance report
                licensePlate = if (category == Category.CAR_NUISANCE) it.licensePlate else null,
                vehicle = if (category == Category.CAR_NUISANCE) it.vehicle else null
            )
        }

    override suspend fun changeIncidentPriority(incidentId: Long, priority: Priority): ApiResult<IncidentResponse> =
        change(incidentId, OperationType.PRIORITY, priority.name, { remote.changeIncidentPriority(incidentId, priority) }) {
            it.copy(priority = priority)
        }

    override suspend fun changeIncidentStatus(incidentId: Long, status: Status): ApiResult<IncidentResponse> =
        change(incidentId, OperationType.STATUS, status.name, { remote.changeIncidentStatus(incidentId, status) }) {
            it.copy(status = status, completedAt = if (status == Status.RESOLVED) now() else it.completedAt)
        }

    override suspend fun deleteIncident(incidentId: Long): ApiResult<Unit> {
        // never reached the server: forget it, with everything that was queued for it
        if (incidentId < 0) {
            store.dropPendingFor(incidentId)
            store.remove(incidentId)
            return ApiResult.Success(Unit)
        }
        if (!store.hasPendingFor(incidentId)) {
            val result = remote.deleteIncident(incidentId)
            if (!connectivity.record(result)) {
                if (result is ApiResult.Success) store.remove(incidentId)
                return result
            }
        }
        val entity = store.entity(incidentId) ?: return notFound()
        store.markDeleted(incidentId)
        store.enqueue(incidentId, OperationType.DELETE, "", entity.serverUpdatedAt)
        syncTrigger.request()
        return ApiResult.Success(Unit)
    }

    override suspend fun uploadImageToIncident(incidentId: Long, photo: PhotoData, description: String): ApiResult<ImageUploadResponse> {
        if (incidentId > 0 && !store.hasPendingFor(incidentId)) {
            val result = remote.uploadImageToIncident(incidentId, photo, description)
            if (!connectivity.record(result)) return result
        }
        store.enqueuePhoto(incidentId, photo, description)
        syncTrigger.request()
        return ApiResult.Success(ImageUploadResponse("queued"))
    }

    override suspend fun uploadMultipleImagesToIncident(
        incidentId: Long,
        photos: List<PhotoData>,
        description: String
    ): ApiResult<List<ImageUploadResponse>> {
        val results = photos.map { uploadImageToIncident(incidentId, it, description) }
        results.firstOrNull { it !is ApiResult.Success }?.let { failure -> return failure.map { emptyList<ImageUploadResponse>() } }
        return ApiResult.Success(results.map { (it as ApiResult.Success).data })
    }

    /**
     * Sends a change of an existing incident, or applies it locally ([applyLocally]) and queues it
     * when the server cannot be reached or earlier changes of this incident are still queued.
     */
    private suspend fun change(
        incidentId: Long,
        type: OperationType,
        payload: String,
        send: suspend () -> ApiResult<IncidentResponse>,
        applyLocally: (IncidentResponse) -> IncidentResponse
    ): ApiResult<IncidentResponse> {
        if (incidentId > 0 && !store.hasPendingFor(incidentId)) {
            val result = send()
            if (!connectivity.record(result)) {
                if (result is ApiResult.Success) store.saveFromServer(listOf(result.data))
                return result
            }
        }
        val entity = store.entity(incidentId) ?: return notFound()
        val current = store.byId(incidentId) ?: return notFound()
        val changed = applyLocally(current)
        store.saveLocal(changed, pending = true)
        store.enqueue(incidentId, type, payload, entity.serverUpdatedAt)
        syncTrigger.request()
        return ApiResult.Success(changed)
    }

    private fun <T> notFound(): ApiResult<T> = ApiResult.HttpError(404, "Not Found")

    private fun now() = Clock.System.now().toLocalDateTime(TimeZone.currentSystemDefault())

    // What the server would create; the real one replaces it when it is synchronised
    private suspend fun createdLocally(request: CreateIncidentRequest, anonymous: Boolean, localId: Long): IncidentResponse {
        val createdAt = now()
        val dueAfter = when (request.priority) {
            Priority.LOW -> 42.days
            Priority.NORMAL -> 7.days
            Priority.HIGH -> 3.days
            Priority.CRITICAL -> 12.hours
        }
        val zone = TimeZone.currentSystemDefault()
        return IncidentResponse(
            reportedBy = if (anonymous) null else store.cachedUser()?.id?.toLongOrNull(),
            category = request.category,
            description = request.description,
            latitude = request.latitude,
            longitude = request.longitude,
            images = emptyList(),
            priority = request.priority,
            status = Status.REPORTED,
            createdAt = createdAt,
            updatedAt = createdAt,
            completedAt = null,
            dueAt = (createdAt.toInstant(zone) + dueAfter).toLocalDateTime(zone),
            isAnonymous = anonymous,
            licensePlate = request.licensePlate.takeIf { request.category == Category.CAR_NUISANCE },
            id = localId
        )
    }
}

// The search and filters of the officials' list, applied locally when offline
private fun IncidentResponse.matches(query: IncidentQuery): Boolean {
    val search = query.search.trim()
    val matchesSearch = search.isEmpty() ||
            description.contains(search, ignoreCase = true) ||
            licensePlate?.contains(search.replace("-", ""), ignoreCase = true) == true ||
            category in query.searchCategories ||
            status in query.searchStatuses ||
            priority in query.searchPriorities
    return matchesSearch &&
            (query.categories.isEmpty() || category in query.categories) &&
            (query.statuses.isEmpty() || status in query.statuses) &&
            (query.priorities.isEmpty() || priority in query.priorities)
}
