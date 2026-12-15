package incident.client.core.platform

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room3.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import incident.client.core.offline.IncidentDatabase
import incident.client.core.offline.LOCAL_DATABASE_NAME
import incident.client.di.INCIDENT_DATA
import incident.client.di.USER_PREFS
import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.cio.CIO
import java.io.File
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

actual val ioDispatcher: CoroutineDispatcher = Dispatchers.IO

/** Ktor's coroutine-based CIO engine, as before the multiplatform conversion. */
actual fun createHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient = HttpClient(CIO, config)

internal actual fun platformLog(level: String, tag: String, message: String, throwable: Throwable?) {
    try {
        when (level) {
            "E" -> Log.e(tag, message, throwable)
            "W" -> Log.w(tag, message, throwable)
            else -> Log.i(tag, message, throwable)
        }
    } catch (e: RuntimeException) {
        // Unit tests run on a plain JVM, where android.util.Log only throws "not mocked"
        System.err.println("$level/$tag: $message")
        throwable?.printStackTrace()
    }
}

/** Preferences DataStore (file `user_prefs`) with the tokens; the same file as before the multiplatform conversion. */
private val Context.userPrefsDataStore by preferencesDataStore("user_prefs")

/** Preferences DataStore (file `incident_data`) holding the selected incident. */
private val Context.incidentDataStore by preferencesDataStore("incident_data")

actual val platformModule = module {
    // local database for offline use, in the app's private storage
    single<IncidentDatabase> {
        val context = androidContext()
        Room.databaseBuilder<IncidentDatabase>(context = context, name = context.getDatabasePath(LOCAL_DATABASE_NAME).absolutePath)
            .setDriver(BundledSQLiteDriver())
            .build()
    }
    single<KeyValueStore>(USER_PREFS) { DataStoreKeyValueStore(androidContext().userPrefsDataStore) }
    single<KeyValueStore>(INCIDENT_DATA) { DataStoreKeyValueStore(androidContext().incidentDataStore) }
    single<TokenCipher> { KeystoreTokenCipher }
    single<PhotoStorage> { AndroidPhotoStorage(androidContext()) }
}

/** [KeyValueStore] backed by a Preferences DataStore with string keys. */
private class DataStoreKeyValueStore(private val dataStore: DataStore<Preferences>) : KeyValueStore {
    override fun observe(key: String): Flow<String?> =
        dataStore.data.map { it[stringPreferencesKey(key)] }

    override suspend fun get(key: String): String? = observe(key).first()

    override suspend fun put(key: String, value: String) {
        dataStore.edit { it[stringPreferencesKey(key)] = value }
    }

    override suspend fun remove(vararg keys: String) {
        dataStore.edit { prefs -> keys.forEach { prefs.remove(stringPreferencesKey(it)) } }
    }
}

/**
 * Photos are `content://` URIs: from the photo picker, or camera shots in `cacheDir/images` that the
 * app shares through its FileProvider (see PhotoUtils.createImageUri).
 */
private class AndroidPhotoStorage(private val context: Context) : PhotoStorage {
    private val cameraDir get() = File(context.cacheDir, "images")

    override suspend fun load(ref: String): PhotoData? = withContext(Dispatchers.IO) {
        try {
            val bytes = context.contentResolver.openInputStream(ref.toUri())?.use { it.readBytes() }
                ?: return@withContext null
            PhotoData(fileName = "incident_image_${PhotoUtils.createTimestamp()}.jpg", bytes = bytes)
        } catch (e: Exception) {
            Log.w("PhotoStorage", "Could not read photo $ref", e)
            null
        }
    }

    // Only the app's own camera shots are deleted, never photos picked from the gallery
    override suspend fun discard(ref: String) = withContext(Dispatchers.IO) {
        val uri = ref.toUri()
        if (uri.authority == "${context.packageName}.fileprovider") {
            val _ = runCatching { context.contentResolver.delete(uri, null, null) }
        }
        Unit
    }

    // Camera shots of reports that were never sent, and copies older app versions left in cacheDir
    override suspend fun deleteStaleTemporaryFiles() = withContext(Dispatchers.IO) {
        val cutoff = System.currentTimeMillis() - 24L * 60 * 60 * 1000
        val files = (cameraDir.listFiles().orEmpty().toList() +
                context.cacheDir.listFiles { file -> file.name.startsWith("incident_image_") }.orEmpty())
        files.filter { it.isFile && it.lastModified() < cutoff }.forEach { it.delete() }
    }
}

actual fun photoImageModel(ref: String): Any? = ref.toUri()

@Composable
actual fun rememberOpenLanguageSettings(): (() -> Unit)? {
    val context = LocalContext.current
    return remember(context) {
        { context.startActivity(Intent(Settings.ACTION_LOCALE_SETTINGS)) }
    }
}
