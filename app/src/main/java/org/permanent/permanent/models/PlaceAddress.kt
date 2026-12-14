package org.permanent.permanent.models

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import org.permanent.permanent.network.models.LocnVO

// The place name and the five address texts of an item's location, as the member typed them,
// and how sure the member is of them.
@Parcelize
data class PlaceAddress(
    val name: String = "",
    val address: String = "",
    val city: String = "",
    val state: String = "",
    val postalCode: String = "",
    val country: String = "",
    val isApproximate: Boolean = false,
    val isUncertain: Boolean = false,
    val isUnknown: Boolean = false
) : Parcelable {

    // One part of a Google place's address.
    class Part(val types: List<String>, val name: String, val shortName: String?)

    val isEmpty: Boolean
        get() = precision == null && listOf(name, address, city, state, postalCode, country).all { it.isBlank() }

    val precision: String?
        get() = when {
            isUnknown -> UNKNOWN
            isApproximate && isUncertain -> APPROXIMATE_UNCERTAIN
            isApproximate -> APPROXIMATE
            isUncertain -> UNCERTAIN
            else -> null
        }

    // What a save keeps: an unknown place has no texts and no other option.
    val toSave: PlaceAddress
        get() = if (isUnknown) PlaceAddress(isUnknown = true) else this

    // All seven keys every time: a null clears that field on the server.
    val stelaFields: Map<String, String?>
        get() = with(toSave) {
            linkedMapOf(
                "name" to text(name),
                "sublocation" to text(address),
                "city" to text(city),
                "state" to text(state),
                "postalCode" to text(postalCode),
                "country" to text(country),
                "precision" to precision
            )
        }

    val rowName: String?
        get() = text(name)

    val rowAddress: String?
        get() {
            val region = listOfNotNull(text(state), text(postalCode)).joinToString(" ")
            return listOfNotNull(text(address), text(city), text(region), text(country))
                .joinToString(", ").ifEmpty { null }
        }

    companion object {
        private const val UNKNOWN = "unknown"
        private const val APPROXIMATE = "approximate"
        private const val UNCERTAIN = "uncertain"
        private const val APPROXIMATE_UNCERTAIN = "approximate-uncertain"

        private fun text(value: String?): String? = value?.trim()?.takeIf { it.isNotEmpty() }

        // The new Stela field first, else the old one, as Web reads it.
        fun from(location: LocnVO?): PlaceAddress {
            val oldStreet = listOfNotNull(text(location?.streetNumber), text(location?.streetName))
                .joinToString(" ")
            return PlaceAddress(
                name = text(location?.name) ?: text(location?.displayName) ?: "",
                address = text(location?.sublocation) ?: oldStreet,
                city = text(location?.city) ?: text(location?.locality) ?: "",
                state = text(location?.adminOneName) ?: "",
                postalCode = text(location?.postalCode) ?: "",
                country = text(location?.country) ?: "",
                isApproximate = location?.precision in listOf(APPROXIMATE, APPROXIMATE_UNCERTAIN),
                isUncertain = location?.precision in listOf(UNCERTAIN, APPROXIMATE_UNCERTAIN),
                isUnknown = location?.precision == UNKNOWN
            )
        }

        // A place picked from the search. The country reads as the app's list names it, found by its code.
        fun from(placeName: String?, parts: List<Part>): PlaceAddress {
            fun part(type: String) = parts.firstOrNull { type in it.types }
            val country = part("country")
            return PlaceAddress(
                name = placeName ?: "",
                address = listOfNotNull(text(part("street_number")?.name), text(part("route")?.name))
                    .joinToString(" "),
                city = part("locality")?.name ?: part("postal_town")?.name ?: "",
                state = part("administrative_area_level_1")?.name ?: "",
                postalCode = part("postal_code")?.name ?: "",
                country = country?.shortName?.let(CountryCatalog::nameForCode) ?: country?.name ?: ""
            )
        }
    }
}
