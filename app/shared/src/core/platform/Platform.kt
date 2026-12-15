package incident.client.core.platform

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import org.koin.core.module.Module

/*
 * The small set of things that differ per platform. Everything else in the client (screens,
 * ViewModels, API wrappers) is shared code.
 *
 * | concern        | Android                     | Desktop (JVM)              | Web (Wasm)               | iOS                       |
 * |----------------|-----------------------------|----------------------------|--------------------------|---------------------------|
 * | HTTP engine    | CIO                         | CIO                        | browser fetch (Js)       | Darwin                    |
 * | key-value data | DataStore Preferences       | java.util.prefs            | localStorage             | NSUserDefaults            |
 * | token cipher   | Android Keystore AES/GCM    | none (plain text)          | none (plain text)        | none (plain text)         |
 * | photos         | camera + photo picker       | file dialog                | <input type="file">      | not yet                   |
 * | map            | MapLibre + platform location | MapLibre + platform location | MapLibre + browser location | MapLibre + platform location |
 */

/** Dispatcher for blocking I/O: `Dispatchers.IO` on Android/JVM, `Dispatchers.Default` in the browser. */
expect val ioDispatcher: CoroutineDispatcher

/** Creates the Ktor [HttpClient] with the platform's engine and applies the shared [config]. */
expect fun createHttpClient(config: HttpClientConfig<*>.() -> Unit): HttpClient

/** Writes a log line to the platform log (Logcat, stderr or the browser console). */
internal expect fun platformLog(level: String, tag: String, message: String, throwable: Throwable?)

/**
 * Koin module with the platform implementations of [KeyValueStore] (qualified with
 * [incident.client.di.USER_PREFS] and [incident.client.di.INCIDENT_DATA]), [TokenCipher] and [PhotoStorage].
 */
expect val platformModule: Module

/** Encrypts the tokens before they are written to a [KeyValueStore] (Android Keystore on Android). */
interface TokenCipher {
    fun encrypt(plainText: String): String

    /** Throws when [encoded] cannot be decrypted (tampered, malformed or the key is gone). */
    fun decrypt(encoded: String): String
}

/** Persistent string key-value storage (one instance per named store). */
interface KeyValueStore {
    /** Emits the current value of [key] and every later change; null when absent. */
    fun observe(key: String): Flow<String?>

    /** One-shot read of [key]. */
    suspend fun get(key: String): String?

    /** Stores [value] under [key]. */
    suspend fun put(key: String, value: String)

    /** Removes all [keys] (missing keys are ignored). */
    suspend fun remove(vararg keys: String)
}

/**
 * Loads and cleans up the photos added to an incident report. A photo is identified by an opaque
 * string reference created by [rememberPhotoPicker] (a content URI on Android, a file path on
 * desktop, an in-memory key in the browser), so the report form can keep it in its saved state.
 */
interface PhotoStorage {
    /** Reads the photo behind [ref], or null if it is no longer available. */
    suspend fun load(ref: String): PhotoData?

    /** Called after [ref] was uploaded: deletes files the app itself created (e.g. camera shots). */
    suspend fun discard(ref: String)

    /** Removes temporary photo files left over from earlier reports. */
    suspend fun deleteStaleTemporaryFiles()
}
