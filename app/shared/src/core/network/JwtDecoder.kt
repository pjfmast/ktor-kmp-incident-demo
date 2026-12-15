package incident.client.core.network

import kotlin.io.encoding.Base64
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

// kotlin.io.encoding.Base64 and kotlinx.serialization, so it works on every platform and in unit tests
class JwtDecoder {
    companion object {
        fun getRoleFromToken(token: String): String? {
            return try {
                val parts = token.split(".")
                if (parts.size != 3) return null

                val payload = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL).decode(parts[1]).decodeToString()
                Json.parseToJsonElement(payload).jsonObject["role"]?.jsonPrimitive?.content
            } catch (e: Exception) {
                null
            }
        }
    }
}
