package incident.client.core.offline

import incident.client.core.network.ApiResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Whether the server could be reached the last time the app tried. There is no portable way to
 * ask the operating system (and a network can be up while the server is not), so this follows
 * the outcome of the requests: a network error or timeout means offline, any answer online.
 */
class Connectivity {
    private val _offline = MutableStateFlow(false)
    val offline: StateFlow<Boolean> = _offline.asStateFlow()

    /** Records the outcome of a request; returns true when it failed for lack of a connection. */
    fun record(result: ApiResult<*>): Boolean {
        val unreachable = result.isUnreachable()
        _offline.value = unreachable
        return unreachable
    }
}

/** A network error or timeout: the server could not be reached (as opposed to an answer with an error). */
fun ApiResult<*>.isUnreachable(): Boolean = this is ApiResult.NetworkError || this is ApiResult.Timeout
