package incident.server

import incident.server.incidents.FakeIncidentRepository
import incident.server.incidents.Incident
import incident.server.incidents.IncidentService
import incident.server.incidents.getImageUploadPath
import incident.server.utils.ImageType
import incident.server.utils.currentInstant
import incident.server.vehicles.FakeVehicleRegistry
import incident.core.incidents.Category
import incident.core.incidents.CreateIncidentRequest
import incident.core.incidents.IncidentResponse
import incident.core.users.Role
import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.request.*
import io.ktor.client.request.forms.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.coroutines.runBlocking
import java.io.File
import java.nio.file.Files
import kotlin.test.*
import kotlin.time.Duration.Companion.hours

/**
 * Photos of incidents: who may add and view them, and how they are stored. In the demo data,
 * incident 1 was reported by Anne and incident 2 by Henk; authenticate(Role.USER) logs in as Henk
 * and authenticate(Role.OFFICIAL) as Sophie.
 */
class IncidentImagesTest {

    private suspend fun HttpClient.upload(
        incidentId: Long,
        role: Role?,
        bytes: ByteArray = PNG_BYTES,
        fileName: String = "photo.png",
        contentType: String = "image/png"
    ): HttpResponse = submitFormWithBinaryData(
        url = "/api/incidents/$incidentId/images",
        formData = formData {
            append("image", bytes, Headers.build {
                append(HttpHeaders.ContentType, contentType)
                append(HttpHeaders.ContentDisposition, "filename=\"$fileName\"")
            })
        }
    ) { role?.let { authenticate(it) } }

    private suspend fun HttpClient.imagesOf(incidentId: Long): List<String> =
        get("/api/incidents/$incidentId") { authenticate(Role.OFFICIAL) }.body<IncidentResponse>().images

    // the tests write real files; remove them afterwards
    private fun deleteImages(fileNames: List<String>) = fileNames.forEach { File(getImageUploadPath(it)).delete() }

    @Test
    fun `upload - an official may add a photo, stored under a random name`() = testApplication {
        application { module(testDependencies()) }
        val client = createJsonClient()

        assertEquals(HttpStatusCode.OK, client.upload(1, Role.OFFICIAL).status)

        val images = client.imagesOf(1)
        try {
            val fileName = images.single()
            assertTrue(File(getImageUploadPath(fileName)).exists())
            // not guessable like "incident1-image1.png"
            assertFalse(fileName.startsWith("incident"))
            assertTrue(Regex("[0-9a-f-]{36}\\.png").matches(fileName))
        } finally {
            deleteImages(images)
        }
    }

    @Test
    fun `upload - the reporter may add a photo to their own incident`() = testApplication {
        application { module(testDependencies()) }
        val client = createJsonClient()

        assertEquals(HttpStatusCode.OK, client.upload(2, Role.USER).status)
        deleteImages(client.imagesOf(2))
    }

    @Test
    fun `upload - nobody else may add a photo to an incident`() = testApplication {
        application { module(testDependencies()) }
        val client = createJsonClient()

        // Henk to Anne's incident, and someone without an account
        assertEquals(HttpStatusCode.Forbidden, client.upload(1, Role.USER).status)
        assertEquals(HttpStatusCode.Forbidden, client.upload(1, role = null).status)
        assertEquals(emptyList(), client.imagesOf(1))
    }

    @Test
    fun `upload - photos can be added to a new anonymous incident`() = testApplication {
        application { module(testDependencies()) }
        val client = createJsonClient()

        val created = client.post("/api/incidents") {
            contentType(ContentType.Application.Json)
            setBody(CreateIncidentRequest(Category.OTHER, "Anonymous report", 51.59, 4.78))
        }.body<IncidentResponse>()

        assertEquals(HttpStatusCode.OK, client.upload(created.id, role = null).status)
        deleteImages(client.imagesOf(created.id))
    }

    @Test
    fun `upload - not to an anonymous incident older than 15 minutes`() = testApplication {
        val incidents = FakeIncidentRepository()
        runBlocking {
            val _ = incidents.save(
                Incident(
                    reportedBy = null, category = Category.OTHER, description = "Old anonymous report",
                    latitude = 51.59, longitude = 4.78, createdAt = currentInstant() - 1.hours
                )
            )
        }
        application { module(testDependencies(incidentRepository = incidents)) }

        assertEquals(HttpStatusCode.Forbidden, createJsonClient().upload(1, role = null).status)
    }

    @Test
    fun `upload - invalid extension is rejected with 400 Bad Request`() = testApplication {
        application { module(testDependencies()) }

        val response = createJsonClient().upload(1, Role.OFFICIAL, fileName = "script.exe", contentType = "application/octet-stream")

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue(response.bodyAsText().contains("Invalid file type 'exe'"))
    }

    @Test
    fun `upload - content that is not an image is rejected with 400 Bad Request`() = testApplication {
        application { module(testDependencies()) }
        val client = createJsonClient()

        // an executable renamed to .png
        val response = client.upload(1, Role.OFFICIAL, bytes = "MZ fake executable".toByteArray(), fileName = "innocent.png")

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertTrue(response.bodyAsText().contains("is not a valid PNG image"))
        assertEquals(emptyList(), client.imagesOf(1))
    }

    @Test
    fun `upload - JPEG content with png extension is rejected`() = testApplication {
        application { module(testDependencies()) }

        assertEquals(HttpStatusCode.BadRequest, createJsonClient().upload(1, Role.OFFICIAL, bytes = JPEG_BYTES).status)
    }

    @Test
    fun `view - only the reporter and officials get a photo`() = testApplication {
        application { module(testDependencies()) }
        val client = createJsonClient()

        client.upload(2, Role.USER)
        val images = client.imagesOf(2)
        try {
            val url = "/api/incidents/2/images/${images.single()}"
            client.get(url) { authenticate(Role.USER) }.apply {
                assertEquals(HttpStatusCode.OK, status)
                assertContentEquals(PNG_BYTES, body<ByteArray>())
            }
            assertEquals(HttpStatusCode.OK, client.get(url) { authenticate(Role.OFFICIAL) }.status)
            assertEquals(HttpStatusCode.Unauthorized, client.get(url).status)
        } finally {
            deleteImages(images)
        }
    }

    @Test
    fun `view - a photo of someone else's incident or another file is not found`() = testApplication {
        application { module(testDependencies()) }
        val client = createJsonClient()

        client.upload(1, Role.OFFICIAL)
        val images = client.imagesOf(1)
        try {
            // Henk asks for a photo of Anne's incident
            assertEquals(HttpStatusCode.NotFound, client.get("/api/incidents/1/images/${images.single()}") { authenticate(Role.USER) }.status)
            // a file that does not belong to the incident
            assertEquals(HttpStatusCode.NotFound, client.get("/api/incidents/1/images/..%2F..%2Fdata%2Fincidents.mv.db") { authenticate(Role.OFFICIAL) }.status)
            // the old public address of the photos no longer exists
            assertNotEquals(HttpStatusCode.OK, client.get("/api/incidents/images/${images.single()}").status)
        } finally {
            deleteImages(images)
        }
    }

    @Test
    fun `cleanup - only old files that belong to no incident are deleted`() = runBlocking {
        val dir = Files.createTempDirectory("incident-images").toFile()
        try {
            val now = currentInstant()
            val old = now.toEpochMilliseconds() - 2.hours.inWholeMilliseconds
            val referenced = File(dir, "kept.png").apply { writeBytes(PNG_BYTES); setLastModified(old) }
            val orphan = File(dir, "orphan.png").apply { writeBytes(PNG_BYTES); setLastModified(old) }
            val recentOrphan = File(dir, "uploading.png").apply { writeBytes(PNG_BYTES) }

            val incidents = FakeIncidentRepository()
            val _ = incidents.save(
                Incident(
                    reportedBy = null, category = Category.OTHER, description = "With a photo",
                    latitude = 51.59, longitude = 4.78, images = listOf("kept.png")
                )
            )
            val service = IncidentService(incidents, FakeVehicleRegistry())

            assertEquals(1, service.removeOrphanImages(dir, minAge = 1.hours, now = now))
            assertTrue(referenced.exists())
            assertFalse(orphan.exists())
            assertTrue(recentOrphan.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun `image type - recognized by signature`() {
        assertEquals(ImageType.PNG, ImageType.detect(PNG_BYTES))
        assertEquals(ImageType.JPEG, ImageType.detect(JPEG_BYTES))
        assertEquals(ImageType.WEBP, ImageType.detect("RIFF\u0000\u0000\u0000\u0000WEBPVP8 ".toByteArray()))
        assertNull(ImageType.detect("RIFF\u0000\u0000\u0000\u0000WAVEfmt ".toByteArray()))
        assertNull(ImageType.detect(byteArrayOf(1, 2, 3)))
        assertNull(ImageType.detect(ByteArray(0)))
    }

    private companion object {
        // only the file signature is checked, so the signature followed by some bytes is enough
        val PNG_BYTES = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0, 0, 0, 0x0D)
        val JPEG_BYTES = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 0, 0x10)
    }
}
