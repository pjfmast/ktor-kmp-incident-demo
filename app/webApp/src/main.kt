package incident.web

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.window.ComposeViewport
import incident.client.App
import incident.client.di.initKoin
import kotlinx.browser.document
import kotlinx.browser.window
import kotlin.js.ExperimentalWasmJsInterop
import org.jetbrains.skiko.wasm.onWasmReady
import org.maplibre.compose.browser.installMaplibreCompose
import org.w3c.dom.url.URLSearchParams

/** Port of the local development web server (`./kotlin run -m webApp --port 8081`). */
private const val DEV_WEB_PORT = "8081"

/** Port of the local backend next to that development server. */
private const val DEV_SERVER_PORT = "8080"

/** Web entry point (Kotlin/Wasm). See [serverUrl] for which backend it talks to. */
@OptIn(ExperimentalComposeUiApi::class)
fun main() {
    onWasmReady {
        installMaplibreCompose()
        initKoin(serverUrl = serverUrl())
        ComposeViewport(document.body!!) {
            App()
        }
    }
}

/**
 * The backend this page talks to:
 * - `?server=<url>`, e.g. `http://127.0.0.1:8081/?server=https://incident-app.hosting.nodge.ai`,
 *   but only on a page served from this computer: a link to a hosted page could otherwise send the
 *   user's password to a server of the link's choosing;
 * - else, on the development web server (port 8081), the local backend on port 8080 of the same host;
 * - else the address the page came from: the server serves the web app itself when deployed
 *   (`WEB_DIR`, https on the default port), so the API is on the same origin.
 */
@OptIn(ExperimentalWasmJsInterop::class)
private fun serverUrl(): String {
    val location = window.location
    val isLocalPage = location.hostname == "localhost" || location.hostname == "127.0.0.1"
    val requested = URLSearchParams(location.search.toJsString()).get("server")
        ?.trim()?.trimEnd('/')
        ?.takeIf { it.startsWith("https://") || it.startsWith("http://") }
    return when {
        requested != null && isLocalPage -> requested
        location.port == DEV_WEB_PORT -> "${location.protocol}//${location.hostname}:$DEV_SERVER_PORT"
        else -> location.origin
    }
}
