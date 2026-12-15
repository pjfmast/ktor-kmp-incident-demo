package incident.client

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.annotation.ExperimentalCoilApi
import coil3.compose.setSingletonImageLoaderFactory
import coil3.network.ktor3.KtorNetworkFetcherFactory
import incident.client.core.designsystem.components.ToastHost
import incident.client.core.designsystem.theme.IncidentsComposeTheme
import incident.client.core.network.ServerConfig
import incident.client.core.network.SessionManager
import incident.client.core.network.sendAccessTokenForImages
import incident.client.core.offline.Connectivity
import incident.client.core.offline.LocalIncidentStore
import incident.client.core.offline.SyncManager
import incident.client.core.offline.SyncNoticesDialog
import incident.client.core.offline.SyncStatusBanner
import incident.client.core.platform.RequestLocalNetworkPermission
import incident.client.core.platform.createHttpClient
import incident.client.incidents.ui.DisplayNames
import incident.client.navigation.AppNavigation
import kotlinx.coroutines.launch
import org.koin.compose.koinInject

/**
 * Root composable shared by the Android, desktop and web apps. Koin must have been started (see
 * [incident.client.di.initKoin]) before.
 *
 * Coil loads every image (incident photos, map tiles) through its own Ktor client that adds the
 * access token for requests to the backend, so the private incident photos can be shown.
 */
@OptIn(ExperimentalCoilApi::class)
@Composable
fun App() {
    val serverConfig = koinInject<ServerConfig>()
    val session = koinInject<SessionManager>()
    setSingletonImageLoaderFactory { context ->
        val imageClient = createHttpClient {}.apply { sendAccessTokenForImages(serverConfig, session) }
        ImageLoader.Builder(context)
            .components { add(KtorNetworkFetcherFactory(imageClient)) }
            .build()
    }

    // The translated enum names used for searching are read once, before the first screen
    // offline support: send the queued offline changes while the app is open, and show the state
    val syncManager = koinInject<SyncManager>()
    val localStore = koinInject<LocalIncidentStore>()
    val connectivity = koinInject<Connectivity>()
    LaunchedEffect(syncManager) { syncManager.start(this) }
    val offline by connectivity.offline.collectAsStateWithLifecycle()
    val pendingChanges by localStore.pendingCount.collectAsStateWithLifecycle(initialValue = 0)
    val notices by localStore.notices.collectAsStateWithLifecycle(initialValue = emptyList())
    val scope = rememberCoroutineScope()

    val displayNames = koinInject<DisplayNames>()
    var namesLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(displayNames) {
        displayNames.load()
        namesLoaded = true
    }

    IncidentsComposeTheme {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background
        ) {
            ToastHost {
                RequestLocalNetworkPermission()
                Column(Modifier.fillMaxSize()) {
                    SyncStatusBanner(offline = offline, pendingChanges = pendingChanges)
                    // the banner already took the status bar area: the screens below must not add it again
                    val belowBanner = if (offline || pendingChanges > 0) Modifier.consumeWindowInsets(WindowInsets.statusBars) else Modifier
                    Box(Modifier.weight(1f).then(belowBanner)) {
                        if (namesLoaded) AppNavigation()
                    }
                }
                SyncNoticesDialog(notices) { scope.launch { localStore.clearNotices() } }
            }
        }
    }
}
