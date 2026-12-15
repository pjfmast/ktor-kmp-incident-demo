package incident.ios

import androidx.compose.ui.window.ComposeUIViewController
import incident.client.App
import incident.client.core.network.ServerConfig
import incident.client.di.initKoin
import platform.UIKit.UIViewController

private var koinStarted = false

/**
 * iOS entry point, shown by iosApp.swift. Talks to the hosted backend on Nodge, like the desktop app.
 * Koin is started once, before the first view controller is created.
 */
fun ViewController(): UIViewController {
    if (!koinStarted) {
        initKoin(serverUrl = ServerConfig.HOSTED_SERVER_URL)
        koinStarted = true
    }
    return ComposeUIViewController { App() }
}
