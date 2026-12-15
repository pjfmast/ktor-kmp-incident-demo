package incident.client.core.network

import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpSend
import io.ktor.client.plugins.plugin
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import kotlinx.io.IOException

/**
 * The incident photos are only shown to the reporter and to officials, so Coil must send the access
 * token as well, just like performRequest; only to this backend, never to other hosts (map tiles).
 * A 401 means the token expired: refresh it and try once more.
 *
 * Install this on the HttpClient that Coil uses (see App), not on the API client: [SessionManager]
 * refreshes through the API client, and refreshing from inside a refresh would wait on itself.
 */
fun HttpClient.sendAccessTokenForImages(serverConfig: ServerConfig, session: SessionManager) {
    plugin(HttpSend).intercept { request ->
        if (!request.url.buildString().startsWith(serverConfig.apiUrl + "/")) return@intercept execute(request)

        val token = session.accessToken() ?: return@intercept execute(request)
        val call = execute(request.withToken(token))
        if (call.response.status != HttpStatusCode.Unauthorized) return@intercept call

        val refreshed = try {
            session.refresh(token)
        } catch (e: IOException) {
            return@intercept call
        }
        if (refreshed !is ApiResult.Success) return@intercept call
        execute(request.withToken(refreshed.data))
    }
}

private fun HttpRequestBuilder.withToken(token: String): HttpRequestBuilder = apply {
    headers[HttpHeaders.Authorization] = "Bearer $token"
}
