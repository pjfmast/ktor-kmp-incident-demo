package incident.desktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import incident.client.App
import incident.client.core.network.ServerConfig
import incident.client.di.initKoin
import org.maplibre.compose.desktop.ProvideMapPresentationHost
import org.maplibre.compose.desktop.rememberAwtComposeMapPresentationHost

/**
 * Desktop entry point. Talks to the hosted backend on Nodge by default; another address, such as a
 * server on this computer (http://127.0.0.1:8080), can be given with the INCIDENT_SERVER_URL
 * environment variable.
 */
fun main() {
    initKoin(serverUrl = System.getenv("INCIDENT_SERVER_URL")?.takeIf { it.isNotBlank() } ?: ServerConfig.HOSTED_SERVER_URL)
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = "Incidents",
            state = rememberWindowState(width = 480.dp, height = 900.dp)
        ) {
            ProvideMapPresentationHost(host = rememberAwtComposeMapPresentationHost(window)) {
                App()
            }
        }
    }
}
