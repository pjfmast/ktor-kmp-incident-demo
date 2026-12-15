package incident.client.core.network

import incident.client.core.platform.ioDispatcher
import incident.client.core.util.Log
import io.ktor.client.call.*
import io.ktor.client.network.sockets.SocketTimeoutException
import io.ktor.client.statement.*
import io.ktor.http.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.io.IOException

/**
 * Sends a request and turns the response into an [ApiResult]. [block] gets the access token (null
 * when there is none) and must send it as Authorization header. When the server answers 401 to a
 * request with a token, the token has probably expired: the session is refreshed and the request is
 * sent once more, with the new token.
 */
suspend inline fun <reified T> performRequest(
    session: SessionManager,
    requiresAuth: Boolean = true,
    optionalAuth: Boolean = false,
    crossinline block: suspend (token: String?) -> HttpResponse
): ApiResult<T> = withContext(ioDispatcher) {
    val token = if (requiresAuth || optionalAuth) session.accessToken() else null

    // Only fail if auth is required AND token is missing
    if (requiresAuth && !optionalAuth && token == null) {
        return@withContext ApiResult.Unauthorized
    }

    try {
        var response = block(token)
        if (response.status == HttpStatusCode.Unauthorized && token != null) {
            response = when (val refreshed = session.refresh(token)) {
                is ApiResult.Success -> block(refreshed.data)
                is ApiResult.HttpError -> return@withContext refreshed
                // the session has ended: without an account, e.g. reporting, continue anonymously
                else -> if (optionalAuth) block(null) else return@withContext ApiResult.Unauthorized
            }
        }
        when {
            response.status == HttpStatusCode.Unauthorized -> {
                if (requiresAuth) session.logout()
                ApiResult.Unauthorized
            }
            response.status.isSuccess() -> ApiResult.Success(response.body())
            else -> {
                Log.w(API_LOG_TAG, "${response.request.method.value} ${response.request.url} failed: ${response.status}")
                ApiResult.HttpError(response.status.value, response.status.description)
            }
        }
    } catch (e: SocketTimeoutException) {
        Log.w(API_LOG_TAG, "Request timed out", e)
        ApiResult.Timeout(e)
    } catch (e: IOException) {
        // includes a connection that is refused or blocked, e.g. without the local network permission
        Log.w(API_LOG_TAG, "Network error", e)
        ApiResult.NetworkError(e)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(API_LOG_TAG, "Unexpected error", e)
        ApiResult.Unknown(e)
    }
}

// Filter logcat on this tag to see why a request failed: adb logcat -s ApiRequest
const val API_LOG_TAG = "ApiRequest"
