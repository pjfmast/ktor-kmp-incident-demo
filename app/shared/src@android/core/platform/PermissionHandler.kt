package incident.client.core.platform

import android.content.Context
import android.content.pm.PackageManager
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat

//General permission handler that can be used for any permission type
class PermissionHandler(
    private val context: Context,
    private val permission: String,
    private val onPermissionResult: (Boolean) -> Unit
) {
    fun hasPermission(): Boolean {
        return ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }

    fun requestPermission(launcher: ManagedActivityResultLauncher<String, Boolean>) {
        launcher.launch(permission)
    }
}

// photo and camera permission handler
class PhotoPermissionHandler(
    private val context: Context,
    private val onPermissionsResult: (Boolean) -> Unit
) {
    fun requestPermissions(launcher: ManagedActivityResultLauncher<Array<String>, Map<String, Boolean>>) {
        launcher.launch(PhotoUtils.getRequiredPermissions())
    }

    fun hasPermissions(): Boolean {
        return PhotoUtils.hasAllPermissions(context)
    }
}

// local network: Android 17+ (API 37) blocks connections to the local backend (10.0.2.2) without it
private const val ACCESS_LOCAL_NETWORK = "android.permission.ACCESS_LOCAL_NETWORK"

// Always true before Android 17, where the permission does not exist
fun hasLocalNetworkPermission(context: Context): Boolean =
    android.os.Build.VERSION.SDK_INT < 37 ||
            ContextCompat.checkSelfPermission(context, ACCESS_LOCAL_NETWORK) == PackageManager.PERMISSION_GRANTED

// The app's page in the system settings, where a permission that was denied can still be granted
fun openAppSettings(context: Context) {
    context.startActivity(
        android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(android.net.Uri.fromParts("package", context.packageName, null))
            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
    )
}

@Composable
actual fun RequestLocalNetworkPermission() {
    if (android.os.Build.VERSION.SDK_INT < 37) return

    val context = androidx.compose.ui.platform.LocalContext.current
    val handler = remember { PermissionHandler(context, ACCESS_LOCAL_NETWORK) {} }
    val launcher = rememberPermissionLauncher {}

    LaunchedEffect(Unit) {
        if (!handler.hasPermission()) {
            handler.requestPermission(launcher)
        }
    }
}

@Composable
fun rememberPermissionLauncher(
    onPermissionResult: (Boolean) -> Unit
): ManagedActivityResultLauncher<String, Boolean> {
    return rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        onPermissionResult(isGranted)
    }
}

@Composable
fun rememberPhotoPermissionLauncher(
    onPermissionsResult: (Boolean) -> Unit
): ManagedActivityResultLauncher<Array<String>, Map<String, Boolean>> {
    return rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val allRequiredGranted = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val hasCamera = permissions[android.Manifest.permission.CAMERA] == true
            val hasFullImageAccess = permissions[android.Manifest.permission.READ_MEDIA_IMAGES] == true
            val hasSelectedAccess = permissions[android.Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED] == true
            hasCamera && (hasFullImageAccess || hasSelectedAccess)
        } else {
            permissions.values.all { it }
        }
        onPermissionsResult(allRequiredGranted)
    }
}
@Composable
actual fun hasLocalNetworkPermission(): Boolean =
    hasLocalNetworkPermission(androidx.compose.ui.platform.LocalContext.current)

@Composable
actual fun rememberOpenAppSettings(): (() -> Unit)? {
    val context = androidx.compose.ui.platform.LocalContext.current
    return remember(context) { { openAppSettings(context) } }
}
