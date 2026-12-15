package incident.server

import incident.server.vehicles.FakeVehicleRegistry
import incident.server.vehicles.RdwVehicle
import incident.server.vehicles.toVehicle
import incident.core.vehicles.VehicleResponse
import io.ktor.client.call.*
import io.ktor.client.request.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private val testJson = Json { ignoreUnknownKeys = true }

class VehiclesTest {
    @Test
    fun `get vehicle - happy path, anonymous`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val response = client.get("/api/vehicles/GX123B")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals(
            VehicleResponse(licensePlate = "GX123B", brand = "NISSAN", model = "QASHQAI", color = "Grijs"),
            response.body<VehicleResponse>()
        )
    }

    @Test
    fun `get vehicle - license plate with dashes and lowercase is normalized`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/vehicles/gx-123-b").apply {
            assertEquals(HttpStatusCode.OK, status)
        }
    }

    @Test
    fun `get vehicle - unknown license plate is 404 Not Found`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/vehicles/ZZ999Z").apply {
            assertEquals(HttpStatusCode.NotFound, status)
        }
    }

    @Test
    fun `get vehicle - invalid license plate is 400 Bad Request`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/vehicles/AB-12").apply {
            assertEquals(HttpStatusCode.BadRequest, status)
        }
    }

    @Test
    fun `get vehicle - unavailable registry is 502 Bad Gateway`() = testApplication {
        application {
            module(testDependencies(vehicleRegistry = FakeVehicleRegistry(unavailable = true)))
        }

        client.get("/api/vehicles/GX123B").apply {
            assertEquals(HttpStatusCode.BadGateway, status)
        }
    }

    @Test
    fun `RDW record - brand is removed from model and unregistered color is skipped`() {
        // Trimmed copy of a real response of https://opendata.rdw.nl/resource/m9d7-ebf2.json
        val json = """
            [{"kenteken":"Z797HL","voertuigsoort":"Personenauto","merk":"NISSAN",
              "handelsbenaming":"NISSAN QASHQAI","eerste_kleur":"GRIJS","tweede_kleur":"Niet geregistreerd"}]
        """.trimIndent()

        val vehicle = testJson.decodeFromString<List<RdwVehicle>>(json).single().toVehicle()

        assertEquals("NISSAN", vehicle.brand)
        assertEquals("QASHQAI", vehicle.model)
        assertEquals("Grijs", vehicle.color)
    }

    @Test
    fun `RDW record - two colors and missing trade name`() {
        val vehicle = RdwVehicle(
            licensePlate = "AB123C",
            brand = "VOLKSWAGEN",
            tradeName = null,
            primaryColor = "WIT",
            secondaryColor = "ZWART"
        ).toVehicle()

        assertNull(vehicle.model)
        assertEquals("Wit / Zwart", vehicle.color)
    }
}
