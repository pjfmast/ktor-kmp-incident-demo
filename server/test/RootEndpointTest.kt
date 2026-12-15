package incident.server

import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlin.test.Test
import kotlin.test.assertEquals

class RootEndpointTest {

    @Test
    fun `root endpoint returns running message`() = testApplication {
        application {
            module(testDependencies())
        }

        val response = client.get("/")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("Incident API is running", response.bodyAsText())
    }

    @Test
    fun `root endpoint supports HEAD request via AutoHeadResponse`() = testApplication {
        application {
            module(testDependencies())
        }

        val response = client.head("/")
        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("", response.bodyAsText())
    }

    @Test
    fun `serves the web app at the root next to the API`() = testApplication {
        val webDir = kotlin.io.path.createTempDirectory("web").toFile().apply {
            resolve("index.html").writeText("<html>web app</html>")
            resolve("web.wasm").writeBytes(byteArrayOf(0, 97, 115, 109))
            deleteOnExit()
        }
        application {
            module(testDependencies(), webDir = webDir)
        }

        val index = client.get("/")
        assertEquals(HttpStatusCode.OK, index.status)
        assertEquals("<html>web app</html>", index.bodyAsText())

        val wasm = client.get("/web.wasm")
        assertEquals(HttpStatusCode.OK, wasm.status)
        assertEquals(ContentType("application", "wasm"), wasm.contentType()?.withoutParameters())

        // the API still answers next to the web app
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/users/me").status)
        webDir.deleteRecursively()
    }
}
