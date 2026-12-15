package incident.client.core.platform

/**
 * A photo ready for upload, independent of the platform it came from (Android content URI,
 * desktop file or browser file input).
 *
 * @property fileName original file name, sent as the multipart `filename` and used to derive the MIME type.
 * @property bytes the encoded image (JPEG/PNG/...).
 */
class PhotoData(val fileName: String, val bytes: ByteArray) {
    /** MIME type derived from the file extension (`application/octet-stream` if unknown). */
    val contentType: String
        get() = when (fileName.substringAfterLast('.', "").lowercase()) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "webp" -> "image/webp"
            else -> "application/octet-stream"
        }
}
