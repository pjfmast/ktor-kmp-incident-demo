package incident.client.auth.data

import incident.client.core.platform.KeyValueStore
import incident.client.core.platform.TokenCipher
import incident.client.core.platform.ioDispatcher
import incident.client.core.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext

/**
 * Where the tokens of the logged in user are kept; an interface so the session logic can be tested
 * without platform storage.
 */
interface TokenStore {
    suspend fun getToken(): String?
    suspend fun getRefreshToken(): String?
    suspend fun saveTokens(token: String, refreshToken: String?)
    suspend fun clearToken()
}

/**
 * [TokenStore] on the platform's key-value storage (DataStore `user_prefs` on Android).
 *
 * Both tokens are encrypted with [cipher] before they are stored; on Android that is an AES/GCM key
 * in the Android Keystore, so the stored values are useless on another device or after a backup is
 * restored. A value that cannot be decrypted is removed together with the other token: the user
 * simply logs in again.
 *
 * Migration: earlier versions stored the tokens in plain text under `auth_token` and `refresh_token`.
 * Reading such a token encrypts it under the new key and removes the plain-text one, so users stay
 * logged in after the update.
 */
class TokenPreferences(
    private val store: KeyValueStore,
    private val cipher: TokenCipher
) : TokenStore {
    companion object {
        const val TOKEN_KEY = "auth_token_enc"
        const val REFRESH_TOKEN_KEY = "refresh_token_enc"

        // plain-text keys of earlier versions; only read to migrate them
        const val LEGACY_TOKEN_KEY = "auth_token"
        const val LEGACY_REFRESH_TOKEN_KEY = "refresh_token"

        private const val TAG = "TokenPreferences"
    }

    override suspend fun saveTokens(token: String, refreshToken: String?) {
        store.put(TOKEN_KEY, encrypt(token))
        // an older server sends no refresh token: then the session ends with the access token
        if (refreshToken != null) store.put(REFRESH_TOKEN_KEY, encrypt(refreshToken)) else store.remove(REFRESH_TOKEN_KEY)
        store.remove(LEGACY_TOKEN_KEY, LEGACY_REFRESH_TOKEN_KEY)
    }

    override suspend fun getToken(): String? = read(TOKEN_KEY, LEGACY_TOKEN_KEY)

    override suspend fun getRefreshToken(): String? = read(REFRESH_TOKEN_KEY, LEGACY_REFRESH_TOKEN_KEY)

    override suspend fun clearToken() {
        store.remove(TOKEN_KEY, REFRESH_TOKEN_KEY, LEGACY_TOKEN_KEY, LEGACY_REFRESH_TOKEN_KEY)
    }

    // The decrypted value under [key], or a plain-text value under [legacyKey], which is then encrypted
    private suspend fun read(key: String, legacyKey: String): String? {
        store.get(key)?.let { encrypted ->
            return try {
                withContext(ioDispatcher) { cipher.decrypt(encrypted) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "A stored token could not be decrypted; logging out", e)
                clearToken()
                null
            }
        }

        val plainText = store.get(legacyKey) ?: return null
        try {
            store.put(key, encrypt(plainText))
            store.remove(legacyKey)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // encryption unavailable: do not keep the plain-text token around, log in again instead
            Log.w(TAG, "Could not encrypt a plain-text token; logging out", e)
            clearToken()
            return null
        }
        return plainText
    }

    // Keystore operations block, so they run on the I/O dispatcher
    private suspend fun encrypt(plainText: String): String = withContext(ioDispatcher) { cipher.encrypt(plainText) }
}
