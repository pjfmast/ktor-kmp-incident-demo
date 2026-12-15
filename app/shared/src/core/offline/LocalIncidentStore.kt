package incident.client.core.offline

import incident.client.core.platform.PhotoData
import incident.core.incidents.IncidentResponse
import incident.core.users.UserResponse
import kotlin.time.Clock
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

/** The kinds of offline changes, in the order they were made per incident. */
enum class OperationType { CREATE, UPDATE, PRIORITY, STATUS, DELETE, PHOTO }

/**
 * The local data behind [incident.client.incidents.data.OfflineIncidentRepository]: incidents as
 * last loaded from the server with the offline changes applied, and the queue of changes that
 * still have to be sent. Converts between the database rows and the shared DTOs.
 */
class LocalIncidentStore(private val database: IncidentDatabase) {
    private val incidents get() = database.incidentDao()
    private val outbox get() = database.outboxDao()
    private val json = Json { ignoreUnknownKeys = true }

    // --- incidents ------------------------------------------------------------------------------

    suspend fun all(): List<IncidentResponse> = incidents.all().map { it.toResponse() }

    suspend fun mine(): List<IncidentResponse> = incidents.mine().map { it.toResponse() }

    /** The incident, also when deleted offline (then null). */
    suspend fun byId(id: Long): IncidentResponse? = incidents.byId(id)?.takeUnless { it.deleted }?.toResponse()

    suspend fun entity(id: Long): IncidentEntity? = incidents.byId(id)

    /**
     * Stores incidents as the server sent them. Incidents with local changes keep their local
     * version until those are synchronised. [mine]: these belong to the user's own list.
     */
    suspend fun saveFromServer(fromServer: List<IncidentResponse>, mine: Boolean = false) {
        val local = incidents.withLocalChanges().associateBy { it.id }
        incidents.upsert(fromServer.filter { it.id !in local }.map { incident ->
            val existing = incidents.byId(incident.id)
            incident.toEntity(mine = mine || existing?.mine == true)
        })
    }

    /**
     * Replaces a whole list with the server's version: incidents that are no longer in it (deleted
     * on the server) disappear, unless they have local changes. [mine]: the user's own list.
     */
    suspend fun replaceFromServer(fromServer: List<IncidentResponse>, mine: Boolean) {
        val serverIds = fromServer.map { it.id }.toSet()
        val stale = (if (mine) incidents.mine() else incidents.all())
            .filter { it.id !in serverIds && !it.pending && !it.deleted && it.id > 0 }
        stale.forEach { incidents.delete(it.id) }
        saveFromServer(fromServer, mine)
    }

    /** Stores a local version of an incident (with offline changes); [pending] = not on the server yet. */
    suspend fun saveLocal(incident: IncidentResponse, pending: Boolean, mine: Boolean? = null) {
        val existing = incidents.byId(incident.id)
        incidents.upsert(listOf(
            incident.toEntity(mine = mine ?: existing?.mine ?: false).copy(
                serverUpdatedAt = existing?.serverUpdatedAt ?: incident.updatedAt.toString().takeIf { incident.id > 0 },
                pending = pending
            )
        ))
    }

    /** The server's version replaces the local one (no local changes left); keeps it in the user's own list. */
    suspend fun replaceWithServerVersion(incident: IncidentResponse) {
        val mine = incidents.byId(incident.id)?.mine ?: false
        incidents.upsert(listOf(incident.toEntity(mine)))
    }

    /** The server now has version [updatedAt] of an incident that still has queued changes. */
    suspend fun updateServerVersion(id: Long, updatedAt: String) {
        incidents.byId(id)?.let { incidents.upsert(listOf(it.copy(serverUpdatedAt = updatedAt))) }
    }

    suspend fun markDeleted(id: Long) {
        incidents.byId(id)?.let { incidents.upsert(listOf(it.copy(deleted = true, pending = true))) }
    }

    suspend fun remove(id: Long) = incidents.delete(id)

    /** A new negative id for an incident created offline. */
    suspend fun newLocalId(): Long = minOf(incidents.lowestId() ?: 0L, 0L) - 1

    // --- outbox ---------------------------------------------------------------------------------

    val pendingCount: Flow<Int> get() = outbox.count()

    suspend fun pendingOperations(): List<PendingOperationEntity> = outbox.all()

    suspend fun hasPendingFor(incidentId: Long): Boolean = outbox.countFor(incidentId) > 0

    suspend fun enqueue(incidentId: Long, type: OperationType, payload: String, baseUpdatedAt: String?): Long =
        outbox.insert(
            PendingOperationEntity(
                incidentId = incidentId,
                type = type.name,
                payload = payload,
                baseUpdatedAt = baseUpdatedAt,
                createdAtMillis = Clock.System.now().toEpochMilliseconds()
            )
        )

    suspend fun enqueuePhoto(incidentId: Long, photo: PhotoData, description: String) {
        val opId = enqueue(incidentId, OperationType.PHOTO, description, baseUpdatedAt = null)
        outbox.insertPhoto(PendingPhotoEntity(opId, photo.fileName, photo.bytes))
    }

    suspend fun photo(opId: Long): PhotoData? = outbox.photo(opId)?.let { PhotoData(it.fileName, it.bytes) }

    suspend fun completed(operation: PendingOperationEntity) {
        outbox.delete(operation.opId)
        outbox.deletePhoto(operation.opId)
    }

    /** Drops every queued change of an incident (e.g. after a conflict); returns how many. */
    suspend fun dropPendingFor(incidentId: Long): Int {
        val opIds = outbox.opIdsFor(incidentId)
        opIds.forEach { outbox.deletePhoto(it) }
        outbox.deleteFor(incidentId)
        return opIds.size
    }

    /** An incident created offline got [serverId] from the server: move its row and queued changes. */
    suspend fun assignServerId(localId: Long, created: IncidentResponse) {
        val mine = incidents.byId(localId)?.mine ?: false
        incidents.delete(localId)
        outbox.remap(localId, created.id)
        incidents.upsert(listOf(created.toEntity(mine = mine).copy(pending = hasPendingFor(created.id))))
    }

    /** After a change was applied on the server, later changes based on the old version are based on [newBase]. */
    suspend fun rebase(incidentId: Long, oldBase: String, newBase: String) = outbox.rebase(incidentId, oldBase, newBase)

    // --- notices --------------------------------------------------------------------------------

    val notices: Flow<List<String>> get() = database.noticeDao().all().map { list -> list.map { it.message } }

    suspend fun addNotice(message: String) =
        database.noticeDao().insert(SyncNoticeEntity(message = message, createdAtMillis = Clock.System.now().toEpochMilliseconds()))

    suspend fun clearNotices() = database.noticeDao().deleteAll()

    // --- the logged-in user ---------------------------------------------------------------------

    suspend fun cachedUser(): UserResponse? =
        database.userDao().get()?.let { runCatching { json.decodeFromString<UserResponse>(it.json) }.getOrNull() }

    suspend fun saveUser(user: UserResponse) =
        database.userDao().put(CachedUserEntity(username = user.username, json = json.encodeToString(user)))

    /**
     * Called after a successful login: when another user logs in on this device, the previous
     * user's local data (and unsent changes) are removed, so they never see it or send it as theirs.
     */
    suspend fun onLogin(username: String) {
        val previous = database.userDao().get()?.username
        if (previous != null && previous != username) clearAll()
    }

    /** Removes all local data, e.g. when logging out. */
    suspend fun clearAll() {
        incidents.deleteAll()
        outbox.deleteAll()
        outbox.deleteAllPhotos()
        database.noticeDao().deleteAll()
        database.userDao().delete()
    }

    // --- mapping --------------------------------------------------------------------------------

    private fun IncidentEntity.toResponse(): IncidentResponse = this@LocalIncidentStore.json.decodeFromString(json)

    private fun IncidentResponse.toEntity(mine: Boolean) = IncidentEntity(
        id = id,
        json = this@LocalIncidentStore.json.encodeToString(this),
        createdAt = createdAt.toString(),
        mine = mine,
        serverUpdatedAt = updatedAt.toString().takeIf { id > 0 }
    )
}
