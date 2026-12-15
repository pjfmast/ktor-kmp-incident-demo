package incident.server

import incident.core.core.PaginatedItemResponse
import incident.core.incidents.Category
import incident.core.incidents.CreateIncidentRequest
import incident.core.incidents.IncidentResponse
import incident.core.incidents.UpdateIncidentRequest
import incident.core.vehicles.VehicleResponse
import incident.server.vehicles.FakeVehicleRegistry
import incident.core.users.Role
import io.ktor.client.call.*
import io.ktor.client.request.*
import io.ktor.client.statement.*
import io.ktor.http.*
import io.ktor.server.testing.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class IncidentsTest {
    @Test
    fun `list of incidents - happy path`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/incidents") {
            authenticate(Role.ADMIN)
        }.apply {
            assertEquals(HttpStatusCode.OK, status)
        }
    }

    @Test
    fun `list of incidents - no access`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/incidents").apply {
            assertEquals(HttpStatusCode.Unauthorized, status)
        }
    }

    @Test
    fun `list of incidents - OFFICIAL is allowed through role hierarchy`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/incidents") {
            authenticate(Role.OFFICIAL)
        }.apply {
            assertEquals(HttpStatusCode.OK, status)
        }
    }

    @Test
    fun `list of incidents - USER is forbidden`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/incidents") {
            authenticate(Role.USER)
        }.apply {
            assertEquals(HttpStatusCode.Forbidden, status)
        }
    }

    @Test
    fun `list of incidents paginated - happy path default parameters`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val response = client.get("/api/incidents/paginated") {
            authenticate(Role.OFFICIAL)
        }
        assertEquals(HttpStatusCode.OK, response.status)
        val paginated = response.body<PaginatedItemResponse<IncidentResponse>>()
        assertTrue(paginated.data.isNotEmpty())
        assertTrue(paginated.totalCount > 0)
    }

    @Test
    fun `list of incidents paginated - valid custom query parameters`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val response = client.get("/api/incidents/paginated?page=1&pageSize=2") {
            authenticate(Role.OFFICIAL)
        }
        assertEquals(HttpStatusCode.OK, response.status)
        val paginated = response.body<PaginatedItemResponse<IncidentResponse>>()
        assertEquals(2, paginated.data.size)
    }

    @Test
    fun `list of incidents paginated - invalid non-numeric parameter returns 400 Bad Request`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/incidents/paginated?page=invalid") {
            authenticate(Role.OFFICIAL)
        }.apply {
            assertEquals(HttpStatusCode.BadRequest, status)
        }
    }

    @Test
    fun `list of incidents paginated - non-positive parameter returns 400 Bad Request`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/incidents/paginated?page=-1") {
            authenticate(Role.OFFICIAL)
        }.apply {
            assertEquals(HttpStatusCode.BadRequest, status)
        }
    }

    @Test
    fun `my incidents - happy path`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/incidents/my-incidents") {
            authenticate(Role.USER)
        }.apply {
            assertEquals(HttpStatusCode.OK, status)
        }
    }

    @Test
    fun `my incidents - no access`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/incidents/my-incidents").apply {
            assertEquals(HttpStatusCode.Unauthorized, status)
        }
    }

    @Test
    fun `get incident by id - OFFICIAL receives nested reporter details`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val response = client.get("/api/incidents/1") {
            authenticate(Role.OFFICIAL)
        }
        assertEquals(HttpStatusCode.OK, response.status)
        val incident = response.body<IncidentResponse>()
        assertEquals("Anne", incident.reporter?.username)
    }

    @Test
    fun `get incident by id - USER can view own incident with reporter details`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val response = client.get("/api/incidents/2") {
            authenticate(Role.USER)
        }
        assertEquals(HttpStatusCode.OK, response.status)
        val incident = response.body<IncidentResponse>()
        assertEquals("Henk", incident.reporter?.username)
    }

    @Test
    fun `get incident by id - USER cannot view other user's incident (404 Not Found)`() = testApplication {
        application {
            module(testDependencies())
        }

        client.get("/api/incidents/1") {
            authenticate(Role.USER)
        }.apply {
            assertEquals(HttpStatusCode.NotFound, status)
        }
    }

    @Test
    fun `create car nuisance incident - license plate is normalized`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val response = client.post("/api/incidents") {
            contentType(ContentType.Application.Json)
            setBody(carNuisanceRequest(licensePlate = "ab-123-c"))
        }

        assertEquals(HttpStatusCode.Created, response.status)
        assertEquals("AB123C", response.body<IncidentResponse>().licensePlate)
    }

    @Test
    fun `create car nuisance incident - invalid license plate is 400 Bad Request`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        client.post("/api/incidents") {
            contentType(ContentType.Application.Json)
            setBody(carNuisanceRequest(licensePlate = "AB-12"))
        }.apply {
            assertEquals(HttpStatusCode.BadRequest, status)
        }
    }

    @Test
    fun `create incident - license plate is ignored for other categories`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val response = client.post("/api/incidents") {
            contentType(ContentType.Application.Json)
            setBody(carNuisanceRequest(licensePlate = "AB123C").copy(category = Category.TRAFFIC))
        }

        assertEquals(HttpStatusCode.Created, response.status)
        assertNull(response.body<IncidentResponse>().licensePlate)
    }

    @Test
    fun `create car nuisance incident - RDW vehicle of the license plate is stored`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val created = client.post("/api/incidents") {
            contentType(ContentType.Application.Json)
            setBody(carNuisanceRequest(licensePlate = "GX-123-B"))
        }.body<IncidentResponse>()

        val expectedVehicle = VehicleResponse(licensePlate = "GX123B", brand = "NISSAN", model = "QASHQAI", color = "Grijs")
        assertEquals(expectedVehicle, created.vehicle)

        // stored, not just returned
        val found = client.get("/api/incidents/${created.id}") {
            authenticate(Role.OFFICIAL)
        }.body<IncidentResponse>()
        assertEquals(expectedVehicle, found.vehicle)
    }

    @Test
    fun `create car nuisance incident - unknown license plate is stored without vehicle`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val created = client.post("/api/incidents") {
            contentType(ContentType.Application.Json)
            setBody(carNuisanceRequest(licensePlate = "ZZ999Z"))
        }.body<IncidentResponse>()

        assertEquals("ZZ999Z", created.licensePlate)
        assertNull(created.vehicle)
    }

    @Test
    fun `create car nuisance incident - unavailable RDW still creates the incident`() = testApplication {
        application {
            module(testDependencies(vehicleRegistry = FakeVehicleRegistry(listOf(testVehicle), unavailable = true)))
        }
        val client = createJsonClient()

        val response = client.post("/api/incidents") {
            contentType(ContentType.Application.Json)
            setBody(carNuisanceRequest(licensePlate = "GX123B"))
        }

        assertEquals(HttpStatusCode.Created, response.status)
        val created = response.body<IncidentResponse>()
        assertEquals("GX123B", created.licensePlate)
        assertNull(created.vehicle)
    }

    @Test
    fun `update incident - other category removes license plate and vehicle`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val created = client.post("/api/incidents") {
            contentType(ContentType.Application.Json)
            setBody(carNuisanceRequest(licensePlate = "GX123B"))
        }.body<IncidentResponse>()

        val updated = client.put("/api/incidents/${created.id}") {
            authenticate(Role.OFFICIAL)
            contentType(ContentType.Application.Json)
            setBody(UpdateIncidentRequest(category = Category.TRAFFIC))
        }.body<IncidentResponse>()

        assertNull(updated.licensePlate)
        assertNull(updated.vehicle)
    }

    @Test
    fun `list of incidents - newest first, also when paginated`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        val created = client.post("/api/incidents") {
            contentType(ContentType.Application.Json)
            setBody(carNuisanceRequest(licensePlate = null))
        }.body<IncidentResponse>()

        val all = client.get("/api/incidents") {
            authenticate(Role.OFFICIAL)
        }.body<List<IncidentResponse>>()
        assertEquals(created.id, all.first().id)
        assertEquals(all.sortedByDescending { it.id }, all)

        val firstPage = client.get("/api/incidents/paginated?page=1&pageSize=3") {
            authenticate(Role.OFFICIAL)
        }.body<PaginatedItemResponse<IncidentResponse>>()
        assertEquals(all.take(3).map { it.id }, firstPage.data.map { it.id })
    }

    @Test
    fun `create incident - rate limited after 10 reports per minute`() = testApplication {
        application {
            module(testDependencies())
        }
        val client = createJsonClient()

        repeat(10) {
            client.post("/api/incidents") {
                contentType(ContentType.Application.Json)
                setBody(carNuisanceRequest(licensePlate = null))
            }.apply { assertEquals(HttpStatusCode.Created, status) }
        }

        client.post("/api/incidents") {
            contentType(ContentType.Application.Json)
            setBody(carNuisanceRequest(licensePlate = null))
        }.apply { assertEquals(HttpStatusCode.TooManyRequests, status) }
    }

    private fun carNuisanceRequest(licensePlate: String?) = CreateIncidentRequest(
        category = Category.CAR_NUISANCE,
        description = "Car parked on the sidewalk",
        latitude = 52.37,
        longitude = 4.89,
        licensePlate = licensePlate
    )
}
