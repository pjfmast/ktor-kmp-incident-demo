package incident.server.vehicles

import io.ktor.client.*
import io.ktor.client.call.*
import io.ktor.client.engine.cio.*
import io.ktor.client.plugins.*
import io.ktor.client.plugins.contentnegotiation.*
import io.ktor.client.request.*
import io.ktor.serialization.kotlinx.json.*
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * [VehicleRegistry] backed by the public RDW open data API ("Gekentekende voertuigen"), which
 * needs no API key: https://opendata.rdw.nl/resource/m9d7-ebf2.json?kenteken=GX123B
 *
 * An unknown plate is answered with an empty list, not with a 404.
 */
class RdwVehicleRegistry(
    private val client: HttpClient = defaultClient(),
    private val baseUrl: String = RDW_VEHICLES_URL
) : VehicleRegistry {

    override suspend fun findByLicensePlate(licensePlate: String): Vehicle? {
        val vehicles = try {
            client.get(baseUrl) {
                parameter("kenteken", licensePlate)
            }.body<List<RdwVehicle>>()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw VehicleRegistryUnavailableException("RDW lookup failed for '$licensePlate'", e)
        }
        return vehicles.firstOrNull()?.toVehicle()
    }

    companion object {
        const val RDW_VEHICLES_URL = "https://opendata.rdw.nl/resource/m9d7-ebf2.json"

        fun defaultClient(): HttpClient = HttpClient(CIO) {
            expectSuccess = true
            install(HttpTimeout) {
                requestTimeoutMillis = 5_000
            }
            install(ContentNegotiation) {
                // the RDW returns dozens of fields; only the ones in RdwVehicle are needed
                json(Json { ignoreUnknownKeys = true })
            }
        }
    }
}

/**
 * The fields of an RDW record that are shown to the reporter. All values are strings in the API.
 */
@Serializable
data class RdwVehicle(
    @SerialName("kenteken") val licensePlate: String,
    @SerialName("merk") val brand: String,
    @SerialName("handelsbenaming") val tradeName: String? = null,
    @SerialName("eerste_kleur") val primaryColor: String? = null,
    @SerialName("tweede_kleur") val secondaryColor: String? = null
)

// The RDW uses this value for an empty (color) field
private const val NOT_REGISTERED = "Niet geregistreerd"

fun RdwVehicle.toVehicle(): Vehicle = Vehicle(
    licensePlate = licensePlate,
    brand = brand,
    // the trade name often repeats the brand: "NISSAN QASHQAI" -> "QASHQAI"
    model = tradeName?.removePrefix(brand)?.trim()?.ifEmpty { null },
    color = listOfNotNull(primaryColor, secondaryColor)
        .filter { it.isNotBlank() && !it.equals(NOT_REGISTERED, ignoreCase = true) }
        .joinToString(" / ") { color -> color.lowercase().replaceFirstChar { it.uppercase() } }
        .ifEmpty { null }
)
