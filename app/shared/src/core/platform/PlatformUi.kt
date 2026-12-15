package incident.client.core.platform

import androidx.compose.runtime.Composable

/**
 * False while the app may not reach the local network (Android 17+ asks for this permission before
 * the app can connect to a backend on the local network); always true elsewhere.
 */
@Composable
expect fun hasLocalNetworkPermission(): Boolean

/** Asks for the local network permission when it is missing (Android 17+); does nothing elsewhere. */
@Composable
expect fun RequestLocalNetworkPermission()

/** Opens the app's page in the system settings, or null where there is none (desktop, web). */
@Composable
expect fun rememberOpenAppSettings(): (() -> Unit)?
