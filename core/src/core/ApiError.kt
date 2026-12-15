package incident.core.core

import kotlinx.serialization.Serializable

@Serializable
data class ApiError(
    val message: String
)
