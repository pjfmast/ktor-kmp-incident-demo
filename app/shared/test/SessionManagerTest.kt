package incident.client

import incident.client.auth.data.TokenStore
import incident.client.core.network.ApiResult
import incident.client.core.network.ServerConfig
import incident.client.core.network.SessionManager
import incident.core.users.Role
import io.ktor.client.*
import io.ktor.client.engine.mock.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest

// Keeps the tokens in memory instead of in the Android DataStore
class InMemoryTokenStore(var token: String? = null, var refreshToken: String? = null) : TokenStore {
    override suspend fun getToken() = token
    override suspend fun getRefreshToken() = refreshToken
    override suspend fun saveTokens(token: String, refreshToken: String?) {
        this.token = token
        this.refreshToken = refreshToken
    }
    override suspend fun clearToken() {
        token = null
        refreshToken = null
    }
}

// A token with the given role; only the payload matters to the app, the server checks the signature
fun tokenWithRole(role: Role): String {
    val payload = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT).encode("""{"role":"${role.name}"}""".encodeToByteArray())
    return "header.$payload.signature"
}

fun sessionManager(store: TokenStore, engine: MockEngine = MockEngine { error("no request expected") }) =
    SessionManager(
        HttpClient(engine) { install(ContentNegotiation) { json() } },
        store,
        ServerConfig("http://server")
    )

class SessionManagerTest {
    private val json = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString())

    @Test
    fun `refresh stores the new tokens`() = runTest {
        val store = InMemoryTokenStore("old", "refresh-1")
        val engine = MockEngine { request ->
            assertEquals("/api/auth/refresh", request.url.encodedPath)
            respond("""{"token":"new","refreshToken":"refresh-2"}""", HttpStatusCode.OK, json)
        }

        assertEquals(ApiResult.Success("new"), sessionManager(store, engine).refresh("old"))
        assertEquals("new", store.token)
        assertEquals("refresh-2", store.refreshToken)
    }

    @Test
    fun `a rejected refresh token ends the session`() = runTest {
        val store = InMemoryTokenStore("old", "expired")
        val engine = MockEngine { respond("", HttpStatusCode.Unauthorized) }

        assertEquals(ApiResult.Unauthorized, sessionManager(store, engine).refresh("old"))
        assertNull(store.token)
        assertNull(store.refreshToken)
    }

    @Test
    fun `a server error keeps the session`() = runTest {
        val store = InMemoryTokenStore("old", "refresh-1")
        val engine = MockEngine { respond("", HttpStatusCode.ServiceUnavailable) }

        assertEquals(503, (sessionManager(store, engine).refresh("old") as ApiResult.HttpError).code)
        assertEquals("old", store.token)
    }

    @Test
    fun `a token that was already refreshed is not refreshed again`() = runTest {
        // another request replaced "old" while this one waited
        val store = InMemoryTokenStore("newer", "refresh-2")

        assertEquals(ApiResult.Success("newer"), sessionManager(store).refresh("old"))
    }

    @Test
    fun `without a refresh token the user has to log in again`() = runTest {
        val store = InMemoryTokenStore("old", null)

        assertEquals(ApiResult.Unauthorized, sessionManager(store).refresh("old"))
        assertNull(store.token)
    }

    @Test
    fun `role comes from the access token`() = runTest {
        assertEquals(Role.OFFICIAL, sessionManager(InMemoryTokenStore(tokenWithRole(Role.OFFICIAL))).userRole())
        assertNull(sessionManager(InMemoryTokenStore("not-a-jwt")).userRole())
        assertNull(sessionManager(InMemoryTokenStore()).userRole())
    }
}
