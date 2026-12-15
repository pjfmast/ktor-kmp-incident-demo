package incident.client

import incident.client.auth.data.TokenPreferences
import incident.client.auth.data.TokenPreferences.Companion.LEGACY_REFRESH_TOKEN_KEY
import incident.client.auth.data.TokenPreferences.Companion.LEGACY_TOKEN_KEY
import incident.client.auth.data.TokenPreferences.Companion.REFRESH_TOKEN_KEY
import incident.client.auth.data.TokenPreferences.Companion.TOKEN_KEY
import incident.client.core.platform.KeyValueStore
import incident.client.core.platform.TokenCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class InMemoryKeyValueStore(initial: Map<String, String> = emptyMap()) : KeyValueStore {
    val values = MutableStateFlow(initial)
    override fun observe(key: String): Flow<String?> = values.map { it[key] }
    override suspend fun get(key: String): String? = values.value[key]
    override suspend fun put(key: String, value: String) { values.value += (key to value) }
    override suspend fun remove(vararg keys: String) { values.value -= keys.toSet() }
}

// Reversible stand-in for the Android Keystore cipher
object FakeCipher : TokenCipher {
    override fun encrypt(plainText: String) = "enc:" + plainText.reversed()
    override fun decrypt(encoded: String): String {
        require(encoded.startsWith("enc:")) { "not encrypted by this key" }
        return encoded.removePrefix("enc:").reversed()
    }
}

class TokenPreferencesTest {

    @Test
    fun `tokens are stored encrypted and read back`() = runTest {
        val store = InMemoryKeyValueStore()
        val tokens = TokenPreferences(store, FakeCipher)

        tokens.saveTokens("access", "refresh")

        assertEquals("enc:ssecca", store.values.value[TOKEN_KEY])
        assertEquals("enc:hserfer", store.values.value[REFRESH_TOKEN_KEY])
        assertEquals("access", tokens.getToken())
        assertEquals("refresh", tokens.getRefreshToken())
    }

    @Test
    fun `plain-text tokens of an earlier version are migrated`() = runTest {
        val store = InMemoryKeyValueStore(mapOf(LEGACY_TOKEN_KEY to "access", LEGACY_REFRESH_TOKEN_KEY to "refresh"))
        val tokens = TokenPreferences(store, FakeCipher)

        assertEquals("access", tokens.getToken())
        assertEquals("refresh", tokens.getRefreshToken())
        assertEquals(setOf(TOKEN_KEY, REFRESH_TOKEN_KEY), store.values.value.keys)
    }

    @Test
    fun `a token that cannot be decrypted logs out`() = runTest {
        // e.g. restored from a backup onto another device, where the Keystore key does not exist
        val store = InMemoryKeyValueStore(mapOf(TOKEN_KEY to "garbage", REFRESH_TOKEN_KEY to "enc:hserfer"))
        val tokens = TokenPreferences(store, FakeCipher)

        assertNull(tokens.getToken())
        assertTrue(store.values.value.isEmpty())
        assertNull(tokens.getRefreshToken())
    }

    @Test
    fun `without a refresh token only the access token is kept`() = runTest {
        val store = InMemoryKeyValueStore(mapOf(REFRESH_TOKEN_KEY to "enc:dlo"))
        val tokens = TokenPreferences(store, FakeCipher)

        tokens.saveTokens("access", null)

        assertFalse(REFRESH_TOKEN_KEY in store.values.value)
        assertNull(tokens.getRefreshToken())
    }
}
