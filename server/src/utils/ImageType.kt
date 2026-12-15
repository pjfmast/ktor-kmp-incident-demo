package incident.server.utils

/**
 * The image formats accepted for incident photos, recognized by their file signature ("magic
 * bytes") instead of by the file name, which a client can choose freely.
 */
enum class ImageType(val extension: String) {
    JPEG("jpeg"),
    PNG("png"),
    WEBP("webp");

    companion object {
        private val JPEG_SIGNATURE = bytesOf(0xFF, 0xD8, 0xFF)
        private val PNG_SIGNATURE = bytesOf(0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        private val RIFF_MARKER = "RIFF".toByteArray()
        private val WEBP_MARKER = "WEBP".toByteArray()

        /**
         * The type of the image in [bytes], or null when it is none of the accepted formats.
         * Only the header is checked; the image is not decoded.
         */
        fun detect(bytes: ByteArray): ImageType? = when {
            bytes.startsWith(JPEG_SIGNATURE) -> JPEG
            bytes.startsWith(PNG_SIGNATURE) -> PNG
            // RIFF container: "RIFF", 4 bytes size, "WEBP"
            bytes.startsWith(RIFF_MARKER) && bytes.startsWith(WEBP_MARKER, offset = 8) -> WEBP
            else -> null
        }

        private fun ByteArray.startsWith(prefix: ByteArray, offset: Int = 0): Boolean =
            size >= offset + prefix.size && prefix.indices.all { this[offset + it] == prefix[it] }

        private fun bytesOf(vararg values: Int) = ByteArray(values.size) { values[it].toByte() }
    }
}
