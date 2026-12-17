package incident.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import incident.client.App
import incident.client.core.network.ServerConfig
import incident.client.di.initKoin
import org.maplibre.compose.map.ProvideDesktopMapPresentationHost
import org.maplibre.compose.map.rememberDesktopAwtMapPresentationHost

/**
 * Desktop entry point. Talks to the local backend on http://127.0.0.1:8080 by default; another address,
 * such as the hosted server on Nodge (https://incident-app.hosting.nodge.ai), can be given with the
 * INCIDENT_SERVER_URL environment variable.
 */
fun main() {
    initKoin(serverUrl = System.getenv("INCIDENT_SERVER_URL")?.takeIf { it.isNotBlank() } ?: ServerConfig.LOCAL_SERVER_URL)
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Incidents",
            state = rememberWindowState(width = 480.dp, height = 900.dp)
        ) {
            ProvideDesktopMapPresentationHost(host = rememberDesktopAwtMapPresentationHost(window)) {
                App()
            }
        }
    }
}
