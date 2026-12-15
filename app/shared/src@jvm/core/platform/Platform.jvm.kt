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
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.UserAgent
import java.awt.FileDialog
import java.awt.Frame
import java.io.File
import java.util.prefs.Preferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.koin.dsl.module

actual val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

/** CIO, the same engine as on Android. The User-Agent identifies the app in its HTTP requests. */
actual fun createHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(CIO) {
    install(UserAgent) { agent = "IncidentsDesktop/1.0 (Kotlin Multiplatform demo app)" }
    config()
}

internal actual fun platformLog(level: String, tag: String, message: String, throwable: Throwable?) {
    System.err.println("$level/$tag: $message")
    throwable?.printStackTrace()
}

/** Stores values in the user's Java preferences (the registry on Windows, a plist/XML file elsewhere). */
private class JavaPreferencesBackend(nodeName: String) : KeyValueBackend {
    private val node = Preferences.userRoot().node("incident-demo/$nodeName")
    override fun read(key: String): String? = node.get(key, null)
    override fun write(key: String, value: String) { node.put(key, value); node.flush() }
    override fun delete(key: String) { node.remove(key); node.flush() }
}

actual val platformModule = module {
    // local database for offline use, in the user's home folder (~/.incident-demo/incidents.db)
    single<IncidentDatabase> {
        val file = File(System.getProperty("user.home"), ".incident-demo/$LOCAL_DATABASE_NAME").apply { parentFile.mkdirs() }
        Room.databaseBuilder<IncidentDatabase>(name = file.absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
    }
    single<KeyValueStore>(USER_PREFS) { ObservableKeyValueStore(JavaPreferencesBackend("user_prefs")) }
    single<KeyValueStore>(INCIDENT_DATA) { ObservableKeyValueStore(JavaPreferencesBackend("incident_data")) }
    single<TokenCipher> { PlainTokenCipher }
    single<PhotoStorage> { FilePhotoStorage }
}

/** Photos are absolute paths of files the user picked; they are read on upload and never deleted. */
private object FilePhotoStorage : PhotoStorage {
    override suspend fun load(ref: String): PhotoData? = withContext(Dispatchers.IO) {
        val file = File(ref)
        if (file.isFile) PhotoData(file.name, file.readBytes()) else null
    }

    override suspend fun discard(ref: String) = Unit

    override suspend fun deleteStaleTemporaryFiles() = Unit
}

actual fun photoImageModel(ref: String): Any? = File(ref)

private val imageExtensions = setOf("jpg", "jpeg", "png", "gif", "webp")

/** Desktop photo source: the native file dialog (multi-select, images only). No camera. */
@Composable
actual fun rememberPhotoPicker(
    onPermissionResult: (Boolean) -> Unit,
    onPhotoAdded: (String) -> Unit
): PhotoPicker {
    val currentOnPermissionResult by rememberUpdatedState(onPermissionResult)
    val currentOnPhotoAdded by rememberUpdatedState(onPhotoAdded)

    return remember {
        object : PhotoPicker {
            override val supportsCamera = false

            override fun requestPermissions() = currentOnPermissionResult(true)

            override fun takePhoto() = pickFromGallery()

            override fun pickFromGallery() {
                val dialog = FileDialog(null as Frame?, "Select photos", FileDialog.LOAD).apply {
                    isMultipleMode = true
                    // The filter works on macOS/Linux; Windows uses the wildcard in the file name field.
                    setFilenameFilter { _, name -> name.substringAfterLast('.').lowercase() in imageExtensions }
                    file = imageExtensions.joinToString(";") { "*.$it" }
                    isVisible = true // blocks until the dialog is closed
                }
                dialog.files
                    .filter { it.extension.lowercase() in imageExtensions }
                    .forEach { currentOnPhotoAdded(it.absolutePath) }
            }
        }
    }
}
