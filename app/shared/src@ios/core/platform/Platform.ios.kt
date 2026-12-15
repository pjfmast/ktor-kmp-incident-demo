package incident.client.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import incident.client.core.offline.IncidentDatabase
import incident.client.core.offline.LOCAL_DATABASE_NAME
import incident.client.di.INCIDENT_DATA
import incident.client.di.USER_PREFS
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.darwin.Darwin
import io.ktor.client.plugins.UserAgent
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import org.koin.dsl.module
import platform.Foundation.NSDocumentDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSUserDefaults
import platform.Foundation.NSUserDomainMask

/*
 * iOS skeleton: the theme, settings shortcuts and plain-text token storage come from src@nonAndroid
 * (shared with desktop and web). The MapLibre map and Core Location provider are shared in src/;
 * photos are not supported on iOS yet.
 */

actual val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

/** Darwin (NSURLSession). The User-Agent identifies the app in its HTTP requests. */
actual fun createHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Darwin) {
    install(UserAgent) { agent = "IncidentsIos/1.0 (Kotlin Multiplatform demo app)" }
    config()
}

internal actual fun platformLog(level: String, tag: String, message: String, throwable: Throwable?) {
    println("$level/$tag: $message" + (throwable?.let { "\n${it.stackTraceToString()}" } ?: ""))
}

/** Stores values in the app's NSUserDefaults, prefixed per store. */
private class UserDefaultsBackend(storeName: String) : KeyValueBackend {
    private val defaults = NSUserDefaults.standardUserDefaults
    private val prefix = "incident-demo/$storeName/"
    override fun read(key: String): String? = defaults.stringForKey(prefix + key)
    override fun write(key: String, value: String) = defaults.setObject(value, forKey = prefix + key)
    override fun delete(key: String) = defaults.removeObjectForKey(prefix + key)
}

actual val platformModule = module {
    // local database for offline use, in the app's Documents folder
    single<IncidentDatabase> {
        Room.databaseBuilder<IncidentDatabase>(name = "${documentsDirectory()}/$LOCAL_DATABASE_NAME")
            .setDriver(BundledSQLiteDriver())
            .build()
    }
    single<KeyValueStore>(USER_PREFS) { ObservableKeyValueStore(UserDefaultsBackend("user_prefs")) }
    single<KeyValueStore>(INCIDENT_DATA) { ObservableKeyValueStore(UserDefaultsBackend("incident_data")) }
    single<TokenCipher> { PlainTokenCipher }
    single<PhotoStorage> { NoPhotoStorage }
}

@OptIn(ExperimentalForeignApi::class)
private fun documentsDirectory(): String {
    val url = NSFileManager.defaultManager.URLForDirectory(
        directory = NSDocumentDirectory,
        inDomain = NSUserDomainMask,
        appropriateForURL = null,
        create = true,
        error = null
    )
    return requireNotNull(url?.path) { "The app's Documents folder is not available" }
}

/** No photos on iOS yet: [rememberPhotoPicker] never creates a reference. */
private object NoPhotoStorage : PhotoStorage {
    override suspend fun load(ref: String): PhotoData? = null

    override suspend fun discard(ref: String) = Unit

    override suspend fun deleteStaleTemporaryFiles() = Unit
}

actual fun photoImageModel(ref: String): Any? = null

/**
 * iOS skeleton: no camera or photo library integration yet (that needs PHPickerViewController /
 * UIImagePickerController). The permission is reported as granted and picking does nothing.
 */
@Composable
actual fun rememberPhotoPicker(
    onPermissionResult: (Boolean) -> Unit,
    onPhotoAdded: (String) -> Unit
): PhotoPicker {
    val currentOnPermissionResult by rememberUpdatedState(onPermissionResult)

    return remember {
        object : PhotoPicker {
            override val supportsCamera = false

            override fun requestPermissions() = currentOnPermissionResult(true)

            override fun takePhoto() = Unit

            override fun pickFromGallery() = Unit
        }
    }
}
