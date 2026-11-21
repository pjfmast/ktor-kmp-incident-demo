package incident.android.util

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

class JwtDecoder {
    companion object {
        @OptIn(ExperimentalEncodingApi::class)
        fun getRoleFromToken(token: String): String? {
            return try {
                val parts = token.split(".")
                if (parts.size != 3) return null

                val payloadBytes = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(parts[1])
                val payload = payloadBytes.decodeToString()

                val jsonElement = Json.parseToJsonElement(payload)
                jsonElement.jsonObject["role"]?.jsonPrimitive?.content
            } catch (_: Exception) {
                null
            }
        }
    }
}