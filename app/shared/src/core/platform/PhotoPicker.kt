package incident.client.core.platform

import androidx.compose.runtime.Composable

/**
 * Platform photo source for the report form. The flow mirrors Android's: [requestPermissions]
 * reports the outcome through the `onPermissionResult` callback of [rememberPhotoPicker]; when
 * granted, the form shows a camera/gallery choice and calls [takePhoto] or [pickFromGallery].
 * Every photo obtained is reported through `onPhotoAdded` as a [PhotoStorage] reference.
 */
interface PhotoPicker {
    /** False where there is no camera integration (desktop, web); the form then hides the camera option. */
    val supportsCamera: Boolean

    fun requestPermissions()

    fun takePhoto()

    fun pickFromGallery()
}

@Composable
expect fun rememberPhotoPicker(
    onPermissionResult: (Boolean) -> Unit,
    onPhotoAdded: (String) -> Unit
): PhotoPicker

/** The model to hand to Coil's `AsyncImage` to show the picked photo [ref]. */
expect fun photoImageModel(ref: String): Any?

/**
 * Returns an action that opens the system language settings (the app follows the system language),
 * or null where the platform has no such screen; the menu item is then hidden.
 */
@Composable
expect fun rememberOpenLanguageSettings(): (() -> Unit)?
