package incident.client.core.offline

import incident.client.core.network.ApiResult
import incident.client.core.util.Log
import incident.client.core.util.UiText
import incident.client.core.util.failureReason
import incident.client.incidents.data.IncidentRepository
import incident.client.incidents.ui.IncidentDisplayHelper
import incident.client.resources.*
import incident.core.incidents.CreateIncidentRequest
import incident.core.incidents.IncidentResponse
import incident.core.incidents.Priority
import incident.core.incidents.Status
import incident.core.incidents.UpdateIncidentRequest
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** The payload of a queued [OperationType.CREATE]. */
@Serializable
data class CreatePayload(val request: CreateIncidentRequest, val anonymous: Boolean)

/**
 * Sends the changes made offline to the server, in the order they were made.
 *
 * Conflicts: before a change of an existing incident is sent, the incident is fetched from the
 * server. When it was changed there after the version the offline change was based on (its
 * `updatedAt` differs), or it was deleted, the server wins: the offline change, and any later
 * queued change of that incident, is not applied, and a notice tells the user what was skipped.
 * A change the server refuses (e.g. not allowed) is dropped with a notice as well.
 *
 * Stops at the first change that cannot be sent for lack of a connection (or an ended session),
 * and tries again later: on [SyncTrigger.request], and every [retryInterval] while changes wait.
 */
class SyncManager(
    private val remote: IncidentRepository,
    private val store: LocalIncidentStore,
    private val connectivity: Connectivity,
    private val trigger: SyncTrigger,
    private val retryInterval: Duration = 15.seconds
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    /** Keeps synchronising while [scope] is active (the app is open). */
    fun start(scope: CoroutineScope) {
        scope.launch { trigger.requests.collect { syncNow() } }
        scope.launch {
            while (true) {
                if (store.pendingCount.first() > 0) syncNow()
                delay(retryInterval)
            }
        }
    }

    /** Sends what can be sent now; true when nothing is left in the queue. */
    suspend fun syncNow(): Boolean = mutex.withLock {
        // Read each next change from the database: sending one can update the ones after it (a new
        // server id for an incident created offline, a new base version) or remove them (a conflict)
        var lastOpId = Long.MIN_VALUE
        while (true) {
            val operation = store.pendingOperations().firstOrNull { it.opId > lastOpId } ?: break
            lastOpId = operation.opId
            val outcome = try {
                send(operation)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Sending queued change ${operation.type} failed", e)
                Outcome.RETRY_LATER
            }
            if (outcome == Outcome.RETRY_LATER) return@withLock false
        }
        store.pendingOperations().isEmpty()
    }

    private enum class Outcome { DONE, RETRY_LATER }

    private suspend fun send(operation: PendingOperationEntity): Outcome {
        val type = OperationType.valueOf(operation.type)
        val incidentId = operation.incidentId

        when (type) {
            OperationType.CREATE -> {
                val payload = json.decodeFromString<CreatePayload>(operation.payload)
                val result = if (payload.anonymous) remote.createIncidentAnonymously(payload.request)
                else remote.createIncident(payload.request)
                return finish(operation, result, change = UiText.of(Res.string.sync_change_create)) { created ->
                    store.completed(operation)
                    store.assignServerId(incidentId, created)
                }
            }

            OperationType.PHOTO -> {
                val photo = store.photo(operation.opId)
                if (photo == null || incidentId < 0) {
                    // the incident was never created on the server: nothing to attach the photo to
                    store.completed(operation)
                    return Outcome.DONE
                }
                val result = remote.uploadImageToIncident(incidentId, photo, operation.payload)
                return finish(operation, result, change = UiText.of(Res.string.sync_change_photo, photo.fileName)) {
                    store.completed(operation)
                }
            }

            else -> {
                val change = describe(type, operation.payload)

                // the version the change was based on must still be the server's version
                val base = operation.baseUpdatedAt
                if (base != null) {
                    val current = remote.getIncidentById(incidentId)
                    if (connectivity.record(current)) return Outcome.RETRY_LATER
                    when {
                        current is ApiResult.HttpError && current.code == 404 -> {
                            conflict(incidentId, Res.string.sync_conflict_deleted, change, serverVersion = null)
                            return Outcome.DONE
                        }
                        current is ApiResult.Unauthorized -> return Outcome.RETRY_LATER
                        current is ApiResult.Success && current.data.updatedAt.toString() != base -> {
                            conflict(incidentId, Res.string.sync_conflict_changed, change, serverVersion = current.data)
                            return Outcome.DONE
                        }
                    }
                }

                return when (type) {
                    OperationType.DELETE -> finish(operation, remote.deleteIncident(incidentId), change) {
                        store.completed(operation)
                        store.dropPendingFor(incidentId)
                        store.remove(incidentId)
                    }
                    else -> {
                        val result = when (type) {
                            OperationType.UPDATE -> remote.updateIncident(incidentId, json.decodeFromString<UpdateIncidentRequest>(operation.payload))
                            OperationType.PRIORITY -> remote.changeIncidentPriority(incidentId, Priority.valueOf(operation.payload))
                            else -> remote.changeIncidentStatus(incidentId, Status.valueOf(operation.payload))
                        }
                        finish(operation, result, change) { updated ->
                            store.completed(operation)
                            // later queued changes were based on the version this change replaced
                            if (base != null) store.rebase(incidentId, base, updated.updatedAt.toString())
                            if (store.hasPendingFor(incidentId)) store.updateServerVersion(incidentId, updated.updatedAt.toString())
                            else store.replaceWithServerVersion(updated)
                        }
                    }
                }
            }
        }
    }

    /** Handles the server's answer to a queued change: applied, retry later, or refused (with a notice). */
    private suspend fun <T> finish(
        operation: PendingOperationEntity,
        result: ApiResult<T>,
        change: UiText,
        onSuccess: suspend (T) -> Unit
    ): Outcome {
        if (connectivity.record(result)) return Outcome.RETRY_LATER
        return when (result) {
            is ApiResult.Success -> {
                onSuccess(result.data)
                Outcome.DONE
            }
            // the session ended: keep the change, it is sent after logging in again
            is ApiResult.Unauthorized -> Outcome.RETRY_LATER
            // server errors may be temporary
            is ApiResult.HttpError if result.code >= 500 -> Outcome.RETRY_LATER
            else -> {
                // refused (e.g. not allowed, invalid): drop it and everything queued after it for this incident
                notice(UiText.Combined(listOf(
                    UiText.of(Res.string.sync_rejected, incidentLabel(operation.incidentId)), change, result.failureReason()
                )))
                restoreFromServer(operation.incidentId)
                Outcome.DONE
            }
        }
    }

    private suspend fun conflict(incidentId: Long, message: org.jetbrains.compose.resources.StringResource, change: UiText, serverVersion: IncidentResponse?) {
        notice(UiText.Combined(listOf(UiText.of(message, incidentLabel(incidentId)), change)))
        store.dropPendingFor(incidentId)
        if (serverVersion != null) store.replaceWithServerVersion(serverVersion) else store.remove(incidentId)
    }

    // Drops the queued changes of an incident and goes back to the server's version (or removes it)
    private suspend fun restoreFromServer(incidentId: Long) {
        store.dropPendingFor(incidentId)
        val current = if (incidentId > 0) remote.getIncidentById(incidentId) else null
        if (current is ApiResult.Success) store.replaceWithServerVersion(current.data) else store.remove(incidentId)
    }

    private suspend fun notice(text: UiText) = store.addNotice(json.encodeToString(UiText.serializer(), text))

    private fun incidentLabel(incidentId: Long) = if (incidentId > 0) "#$incidentId" else ""

    private fun describe(type: OperationType, payload: String): UiText = when (type) {
        OperationType.PRIORITY -> UiText.Combined(listOf(
            UiText.of(Res.string.sync_change_priority), UiText.of(IncidentDisplayHelper.priorityNameRes(Priority.valueOf(payload)))
        ))
        OperationType.STATUS -> UiText.Combined(listOf(
            UiText.of(Res.string.sync_change_status), UiText.of(IncidentDisplayHelper.statusNameRes(Status.valueOf(payload)))
        ))
        OperationType.DELETE -> UiText.of(Res.string.sync_change_delete)
        else -> UiText.of(Res.string.sync_change_edit)
    }

    private companion object {
        const val TAG = "SyncManager"
    }
}
