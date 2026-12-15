package incident.client.core.platform

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext

/**
 * Android photo source: camera (TakePicture into a FileProvider URI) and the system photo picker,
 * after the camera/media permissions from [PhotoUtils.getRequiredPermissions] were granted.
 */
@Composable
actual fun rememberPhotoPicker(
    onPermissionResult: (Boolean) -> Unit,
    onPhotoAdded: (String) -> Unit
): PhotoPicker {
    val context = LocalContext.current
    val currentOnPermissionResult by rememberUpdatedState(onPermissionResult)
    val currentOnPhotoAdded by rememberUpdatedState(onPhotoAdded)

    // The handler is the single receiver of the permission outcome: it reports "already granted"
    // itself and the launcher forwards the system dialog's answer to it.
    val permissionHandler = remember(context) {
        PhotoPermissionHandler(context = context, onPermissionsResult = { currentOnPermissionResult(it) })
    }
    val permissionLauncher = rememberPhotoPermissionLauncher { granted -> currentOnPermissionResult(granted) }

    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let { currentOnPhotoAdded(it.toString()) }
    }

    // Content URI the camera writes the photo to; it is only added to the report once the
    // camera reports success, because TakePicture returns just a boolean.
    var currentCameraUri by remember { mutableStateOf<Uri?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) currentCameraUri?.let { currentOnPhotoAdded(it.toString()) }
        currentCameraUri = null
    }

    return remember(context, permissionLauncher, galleryLauncher, cameraLauncher) {
        object : PhotoPicker {
            override val supportsCamera = true

            override fun requestPermissions() {
                if (permissionHandler.hasPermissions()) currentOnPermissionResult(true)
                else permissionHandler.requestPermissions(permissionLauncher)
            }

            override fun takePhoto() {
                PhotoUtils.createImageUri(context)?.let { uri ->
                    currentCameraUri = uri
                    cameraLauncher.launch(uri)
                }
            }

            override fun pickFromGallery() {
                galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        }
    }
}
