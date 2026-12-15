package incident.server

import incident.core.auth.LoginRequest
import incident.core.auth.RefreshTokenRequest
import incident.core.auth.TokenResponse
import incident.core.core.ApiError
import incident.core.users.UpdateUserRequest
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class AuthTest {
    @Test
    fun `login bad password`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val response = client.post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("Henk", "pwd0"))
        }

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        val error = response.body<ApiError>()
        assertEquals("Authentication is required to access this resource.", error.message)
    }

    @Test
    fun `login happy path`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val response = client.post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("Henk", "pwd"))
        }

        assertEquals(HttpStatusCode.OK, response.status)
        val tokenResponse = response.body<TokenResponse>()
        assertNotNull(tokenResponse.token)
    }

    private suspend fun HttpClient.login(username: String = "Henk", password: String = "pwd"): TokenResponse =
        post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest(username, password))
        }.body()

    private suspend fun HttpClient.refresh(refreshToken: String): HttpResponse =
        post("/api/auth/refresh") {
            contentType(ContentType.Application.Json)
            setBody(RefreshTokenRequest(refreshToken))
        }

    @Test
    fun `refresh - a refresh token gives new working tokens`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val tokens = client.login()
        val refreshToken = assertNotNull(tokens.refreshToken)

        val response = client.refresh(refreshToken)
        assertEquals(HttpStatusCode.OK, response.status)
        val newTokens = response.body<TokenResponse>()
        assertNotNull(newTokens.refreshToken)

        client.get("/api/users/me") { bearerAuth(newTokens.token) }.apply {
            assertEquals(HttpStatusCode.OK, status)
        }
    }

    @Test
    fun `refresh - a refresh token is no access token and the other way round`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()
        val tokens = client.login()

        client.get("/api/users/me") { bearerAuth(tokens.refreshToken!!) }.apply {
            assertEquals(HttpStatusCode.Unauthorized, status)
        }
        assertEquals(HttpStatusCode.Unauthorized, client.refresh(tokens.token).status)
        assertEquals(HttpStatusCode.Unauthorized, client.refresh("not a token").status)
    }

    @Test
    fun `refresh - changing the password ends sessions elsewhere`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()
        val tokens = client.login()

        client.put("/api/users/me") {
            bearerAuth(tokens.token)
            contentType(ContentType.Application.Json)
            setBody(UpdateUserRequest(password = "new-password"))
        }.apply { assertEquals(HttpStatusCode.OK, status) }

        assertEquals(HttpStatusCode.Unauthorized, client.refresh(tokens.refreshToken!!).status)
    }

    @Test
    fun `login endpoint is rate limited after 10 attempts`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        repeat(10) {
            client.post("/api/auth/login") {
                contentType(ContentType.Application.Json)
                setBody(LoginRequest("Henk", "wrong"))
            }
        }

        val rateLimitedResponse = client.post("/api/auth/login") {
            contentType(ContentType.Application.Json)
            setBody(LoginRequest("Henk", "wrong"))
        }

        assertEquals(HttpStatusCode.TooManyRequests, rateLimitedResponse.status)
    }
}
