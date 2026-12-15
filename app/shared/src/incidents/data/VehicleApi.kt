package incident.client.incidents.data

import incident.client.core.network.ApiResult
import incident.client.core.network.ServerConfig
import incident.client.core.network.SessionManager
import incident.client.core.network.performRequest
import incident.core.vehicles.VehicleResponse
import io.ktor.client.*
import io.ktor.client.request.*

class VehicleApi(
    private val client: HttpClient,
    private val session: SessionManager,
    serverConfig: ServerConfig
) {
    private val baseUrl = serverConfig.apiUrl

    // Public endpoint; the server looks the plate up at the RDW. 404 means: not registered.
    suspend fun getVehicle(licensePlate: String): ApiResult<VehicleResponse> =
        performRequest(session, requiresAuth = false) {
            client.get("$baseUrl/vehicles/$licensePlate")
        }
}
