package incident.core.vehicles

import kotlinx.serialization.Serializable

/**
 * A vehicle as registered at the RDW (Dutch vehicle authority), used to let a reporter check
 * that the entered license plate belongs to the car they see.
 */
@Serializable
data class VehicleResponse(
    // without dashes, e.g. "GX123B"
    val licensePlate: String,
    val brand: String,
    val model: String? = null,
    val color: String? = null
)
