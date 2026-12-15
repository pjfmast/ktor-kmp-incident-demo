package incident.client

import incident.client.core.network.ApiResult
import incident.client.core.network.ServerConfig
import incident.client.core.util.FailureKind
import incident.client.core.util.failureKind
import incident.client.core.network.map
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlinx.io.IOException

class DataLayerTest {
    @Test
    fun `server config builds the API and image URLs`() {
        val config = ServerConfig("http://10.0.2.2:8080/")

        assertEquals("http://10.0.2.2:8080/api", config.apiUrl)
        // the photos are served per incident, only to the reporter and officials
        assertEquals(
            "http://10.0.2.2:8080/api/incidents/7/images/incident1-image1.jpeg",
            config.incidentImageUrl(7, "incident1-image1.jpeg")
        )
        assertEquals("https://example.com/a.png", config.incidentImageUrl(7, "https://example.com/a.png"))
        assertNull(config.incidentImageUrl(7, " "))
    }

    // (the R class is not available in these JVM tests, so the classification is tested, not the texts)
    @Test
    fun `kind of failure decides the message`() {
        assertEquals(FailureKind.NETWORK, ApiResult.NetworkError(IOException()).failureKind())
        assertEquals(FailureKind.TIMEOUT, ApiResult.Timeout(IOException()).failureKind())
        assertEquals(FailureKind.SESSION_EXPIRED, ApiResult.Unauthorized.failureKind())
        assertEquals(FailureKind.INVALID_REQUEST, ApiResult.HttpError(400, "Bad Request").failureKind())
        assertEquals(FailureKind.FORBIDDEN, ApiResult.HttpError(403, "Forbidden").failureKind())
        assertEquals(FailureKind.NOT_FOUND, ApiResult.HttpError(404, "Not Found").failureKind())
        assertEquals(FailureKind.TOO_MANY_REQUESTS, ApiResult.HttpError(429, "Too Many Requests").failureKind())
        assertEquals(FailureKind.SERVER, ApiResult.HttpError(500, "Internal Server Error").failureKind())
        assertEquals(FailureKind.SERVER, ApiResult.HttpError(502, "Bad Gateway").failureKind())
        assertEquals(FailureKind.UNKNOWN, ApiResult.Unknown(IllegalStateException()).failureKind())
    }

    @Test
    fun `map transforms only a success`() {
        assertEquals(ApiResult.Success(3), ApiResult.Success("abc").map { it.length })

        val exception = IOException("no connection")
        val failure: ApiResult<String> = ApiResult.NetworkError(exception)
        assertEquals(ApiResult.NetworkError(exception), failure.map { it.length })
        assertEquals(ApiResult.HttpError(429, "Too Many Requests"), ApiResult.HttpError(429, "Too Many Requests").map { 1 })
        assertSame(ApiResult.Unauthorized, (ApiResult.Unauthorized as ApiResult<String>).map { it.length })
    }
}
