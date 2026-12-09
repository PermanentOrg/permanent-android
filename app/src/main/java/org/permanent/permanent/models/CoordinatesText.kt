package org.permanent.permanent.models

import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor

data class Coordinates(val latitude: Double, val longitude: Double) {

    fun isSamePlaceAs(other: Coordinates?): Boolean =
        other != null && latitude == other.latitude && longitude == other.longitude
}

// Reads typed coordinates and writes them as text, by the same rules as iOS and Web.
object CoordinatesText {

    private class Angle(
        val degrees: Double,
        val minutes: Double,
        val seconds: Double,
        val hemisphere: Char?,
        val hasMinusSign: Boolean
    ) {
        val isLatitude: Boolean? get() = hemisphere?.let { it == 'N' || it == 'S' }

        val decimalDegrees: Double
            get() {
                val magnitude = abs(degrees) + minutes / 60 + seconds / 3600
                val isNegative = hemisphere?.let { it == 'S' || it == 'W' } ?: hasMinusSign
                return if (isNegative) -magnitude else magnitude
            }
    }

    private const val SIGNED = """[+-]?[0-9]+(?:\.[0-9]+)?"""
    private const val UNSIGNED = """[0-9]+(?:\.[0-9]+)?"""
    // Phone keyboards type curly quotes, so they count as minute and second marks too.
    private const val MINUTE_MARK = "['′’‘]"
    private const val SECOND_MARK = "(?:''|\"|″|”|“)"
    private const val ANGLE =
        "($SIGNED)\\s*[°º]?\\s*(?:($UNSIGNED)\\s*$MINUTE_MARK\\s*(?:($UNSIGNED)\\s*$SECOND_MARK\\s*)?)?([NSEW])?"
    // A separator is required: without it "38.70" would read as the pair 38.7 and 0.
    private const val SEPARATOR = """(?:\s*[,;]\s*|\s+)"""
    private val pairPattern = Regex("\\s*$ANGLE$SEPARATOR$ANGLE\\s*", RegexOption.IGNORE_CASE)

    fun parse(text: String): Coordinates? {
        val groups = pairPattern.matchEntire(text)?.groupValues ?: return null
        val first = angle(groups, 0) ?: return null
        val second = angle(groups, 4) ?: return null
        val angles = listOf(first, second)
        if (angles.any { it.minutes >= 60 || it.seconds >= 60 }) return null
        if (angles.any { it.hemisphere != null && it.hasMinusSign }) return null

        val firstIsLatitude = first.isLatitude
        val secondIsLatitude = second.isLatitude
        if (firstIsLatitude != null && firstIsLatitude == secondIsLatitude) return null

        val longitudeFirst = firstIsLatitude == false || secondIsLatitude == true
        val latitude = (if (longitudeFirst) second else first).decimalDegrees
        val longitude = (if (longitudeFirst) first else second).decimalDegrees
        if (abs(latitude) > 90 || abs(longitude) > 180) return null
        return Coordinates(latitude, longitude)
    }

    private fun angle(groups: List<String>, offset: Int): Angle? {
        val written = groups[offset + 1]
        val degrees = written.toDoubleOrNull() ?: return null
        return Angle(
            degrees = degrees,
            minutes = groups[offset + 2].toDoubleOrNull() ?: 0.0,
            seconds = groups[offset + 3].toDoubleOrNull() ?: 0.0,
            hemisphere = groups[offset + 4].firstOrNull()?.uppercaseChar(),
            hasMinusSign = written.startsWith("-")
        )
    }

    // "48.858370, 2.294481": six decimals and a point in every locale.
    fun decimalDegrees(coordinates: Coordinates): String =
        "${part(coordinates.latitude)}, ${part(coordinates.longitude)}"

    private fun part(value: Double): String {
        val magnitude = floor(abs(value) * 1_000_000 + 0.5) / 1_000_000
        val rounded = if (magnitude == 0.0) 0.0 else if (value < 0) -magnitude else magnitude
        return String.format(Locale.US, "%.6f", rounded)
    }
}
