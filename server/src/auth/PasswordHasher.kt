package incident.server.auth

import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Hashes passwords with PBKDF2-HMAC-SHA256 (part of the JDK, no extra dependency), with a random
 * salt per password. The stored format is self-describing, so the iteration count can be raised
 * later without breaking existing hashes:
 *
 *     pbkdf2-sha256$600000$<salt, base64>$<hash, base64>
 *
 * 600,000 iterations is the OWASP recommendation for PBKDF2-HMAC-SHA256. The result (about 87
 * characters) fits in the 100-character password column.
 */
object PasswordHasher {
    private const val ALGORITHM = "pbkdf2-sha256"
    private const val ITERATIONS = 600_000
    private const val SALT_BYTES = 16
    private const val HASH_BITS = 256

    private val random = SecureRandom()
    private val encoder = Base64.getEncoder().withoutPadding()
    private val decoder = Base64.getDecoder()

    fun hash(password: String): String {
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val hash = pbkdf2(password, salt, ITERATIONS)
        return listOf(ALGORITHM, ITERATIONS, encoder.encodeToString(salt), encoder.encodeToString(hash))
            .joinToString("$")
    }

    fun verify(password: String, storedHash: String): Boolean {
        val parts = storedHash.split("$")
        if (parts.size != 4 || parts[0] != ALGORITHM) return false

        val iterations = parts[1].toIntOrNull() ?: return false
        val salt = decoder.decode(parts[2])
        val expected = decoder.decode(parts[3])
        // constant-time comparison, so the response time does not reveal how much of the hash matched
        return MessageDigest.isEqual(pbkdf2(password, salt, iterations), expected)
    }

    // True for a value produced by hash(); false for e.g. a plaintext password from before hashing existed
    fun isHash(value: String): Boolean = value.startsWith("$ALGORITHM$")

    private fun pbkdf2(password: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(password.toCharArray(), salt, iterations, HASH_BITS)
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }
}
