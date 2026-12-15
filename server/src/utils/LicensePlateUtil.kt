package incident.server.utils

/**
 * Normalizes a Dutch license plate to 6 uppercase letters/digits without dashes ("ab-123-c" -> "AB123C").
 * Returns null for an empty plate; throws IllegalArgumentException (400 Bad Request) for an invalid one.
 */
fun normalizeLicensePlate(rawPlate: String?): String? {
    val plate = rawPlate?.filterNot { it == '-' || it.isWhitespace() }?.uppercase()
    if (plate.isNullOrEmpty()) return null

    require(plate.length == 6 && plate.all { it in 'A'..'Z' || it in '0'..'9' }) {
        "Invalid license plate '$rawPlate': expected 6 letters or digits"
    }
    return plate
}
