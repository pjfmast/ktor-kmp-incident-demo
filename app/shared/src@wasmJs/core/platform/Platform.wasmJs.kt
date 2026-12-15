package incident.client.core.platform

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.room3.Room
import androidx.sqlite.driver.web.WebWorkerSQLiteDriver
import incident.client.core.offline.IncidentDatabase
import incident.client.core.offline.LOCAL_DATABASE_NAME
import incident.client.di.INCIDENT_DATA
import incident.client.di.USER_PREFS
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.js.Js
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import org.khronos.webgl.get
import org.koin.dsl.module
import org.w3c.dom.HTMLInputElement
import org.w3c.dom.MODULE
import org.w3c.dom.Worker
import org.w3c.dom.WorkerOptions
import org.w3c.dom.WorkerType
import org.w3c.dom.events.Event
import org.w3c.files.FileReader
import org.w3c.files.get

/** The browser has a single thread; "blocking" work simply runs on the default dispatcher. */
actual val ioDispatcher: CoroutineDispatcher = Dispatchers.Default

/** Uses the browser's `fetch`. The server must allow the web app's origin (CORS, see the server's Application.kt). */
actual fun createHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(Js, config)

internal actual fun platformLog(level: String, tag: String, message: String, throwable: Throwable?) {
    val line = "$level/$tag: $message" + (throwable?.let { "\n${it.stackTraceToString()}" } ?: "")
    when (level) {
        "E" -> consoleError(line)
        "W" -> consoleWarn(line)
        else -> println(line)
    }
}

private fun consoleError(message: String): Unit = js("console.error(message)")
private fun consoleWarn(message: String): Unit = js("console.warn(message)")

/** Stores values in the browser's localStorage, prefixed per store. */
private class LocalStorageBackend(storeName: String) : KeyValueBackend {
    private val prefix = "incident-demo/$storeName/"
    override fun read(key: String): String? = localStorage.getItem(prefix + key)
    override fun write(key: String, value: String) = localStorage.setItem(prefix + key, value)
    override fun delete(key: String) = localStorage.removeItem(prefix + key)
}

actual val platformModule = module {
    // local database for offline use, in the browser's Origin Private File System via a web worker
    // (app/webApp/resources/sqlite-worker.js, which runs SQLite Wasm)
    single<IncidentDatabase> {
        Room.databaseBuilder<IncidentDatabase>(LOCAL_DATABASE_NAME)
            .setDriver(WebWorkerSQLiteDriver(Worker(sqliteWorkerUrl(), WorkerOptions(type = WorkerType.MODULE))))
            .build()
    }
    single<KeyValueStore>(USER_PREFS) { ObservableKeyValueStore(LocalStorageBackend("user_prefs")) }
    single<KeyValueStore>(INCIDENT_DATA) { ObservableKeyValueStore(LocalStorageBackend("incident_data")) }
    single<TokenCipher> { PlainTokenCipher }
    single<PhotoStorage> { BrowserPhotoStorage }
}

/**
 * Picked files only live in memory: a reference is a key into [photos]. After a page reload the
 * references in the restored form state no longer resolve, so those photos count as "not uploaded".
 */
private object BrowserPhotoStorage : PhotoStorage {
    val photos = mutableMapOf<String, PhotoData>()
    private var counter = 0

    fun add(photo: PhotoData): String {
        val ref = "browser-photo-${counter++}/${photo.fileName}"
        photos[ref] = photo
        return ref
    }

    override suspend fun load(ref: String): PhotoData? = photos[ref]

    override suspend fun discard(ref: String) {
        photos.remove(ref)
    }

    override suspend fun deleteStaleTemporaryFiles() = Unit
}

actual fun photoImageModel(ref: String): Any? = BrowserPhotoStorage.photos[ref]?.bytes

/** Web photo source: a hidden `<input type="file" multiple>` accepting images. No camera integration. */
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
                val input = document.createElement("input") as HTMLInputElement
                input.type = "file"
                input.accept = "image/*"
                input.multiple = true
                input.addEventListener("change", { _: Event ->
                    val files = input.files ?: return@addEventListener
                    for (index in 0 until files.length) {
                        val file = files[index] ?: continue
                        val reader = FileReader()
                        reader.addEventListener("load", { _: Event ->
                            val buffer = reader.result as ArrayBuffer
                            val bytes = Int8Array(buffer).let { array -> ByteArray(array.length) { array[it] } }
                            currentOnPhotoAdded(BrowserPhotoStorage.add(PhotoData(file.name, bytes)))
                        })
                        reader.readAsArrayBuffer(file)
                    }
                })
                input.click()
            }
        }
    }
}

// The worker script is served next to the app (app/webApp/resources); resolved against this module's URL
private fun sqliteWorkerUrl(): String = js("new URL('sqlite-worker.js', import.meta.url).href")
