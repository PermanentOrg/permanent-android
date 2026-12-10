package org.permanent.permanent.models

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.permanent.permanent.network.models.LocnVO

class PlaceAddressTest {

    private val westin = PlaceAddress(
        name = "The Westin",
        address = "1520 Texas Ave",
        city = "Houston",
        state = "Texas",
        postalCode = "77002",
        country = "United States of America"
    )

    @Test
    fun `the row address is address, city, state with postal code, country`() {
        assertThat(westin.rowName).isEqualTo("The Westin")
        assertThat(westin.rowAddress)
            .isEqualTo("1520 Texas Ave, Houston, Texas 77002, United States of America")
    }

    @Test
    fun `empty parts are left out of the row`() {
        assertThat(PlaceAddress(city = "Houston", postalCode = " 77002 ").rowAddress).isEqualTo("Houston, 77002")
        assertThat(PlaceAddress(name = "Home").rowAddress).isNull()
        assertThat(PlaceAddress(address = "  ").rowName).isNull()
    }

    @Test
    fun `only blank fields make an empty place`() {
        assertThat(PlaceAddress().isEmpty).isTrue()
        assertThat(PlaceAddress(name = " ", city = "\n").isEmpty).isTrue()
        assertThat(PlaceAddress(country = "Romania").isEmpty).isFalse()
    }

    @Test
    fun `the save sends all seven keys, with null for an empty field`() {
        val fields = PlaceAddress(name = " Home ", city = "Cluj-Napoca").stelaFields
        assertThat(fields.keys)
            .containsExactly("name", "sublocation", "city", "state", "postalCode", "country", "precision")
        assertThat(fields["precision"]).isNull()
        assertThat(fields["name"]).isEqualTo("Home")
        assertThat(fields["city"]).isEqualTo("Cluj-Napoca")
        assertThat(fields["sublocation"]).isNull()
        assertThat(fields["country"]).isNull()
    }

    @Test
    fun `the precision is one of the five values`() {
        assertThat(PlaceAddress(isApproximate = true).precision).isEqualTo("approximate")
        assertThat(PlaceAddress(isUncertain = true).precision).isEqualTo("uncertain")
        assertThat(PlaceAddress(isApproximate = true, isUncertain = true).precision).isEqualTo("approximate-uncertain")
        assertThat(PlaceAddress(isApproximate = true, isUnknown = true).precision).isEqualTo("unknown")
        assertThat(PlaceAddress(name = "Home").precision).isNull()
    }

    @Test
    fun `an unknown place saves no texts and is not empty`() {
        val place = PlaceAddress(name = "Home", city = "Cluj-Napoca", isUncertain = true, isUnknown = true)
        assertThat(place.isEmpty).isFalse()
        assertThat(place.toSave).isEqualTo(PlaceAddress(isUnknown = true))
        assertThat(place.stelaFields.filterValues { it != null }).containsExactly("precision", "unknown")
    }

    @Test
    fun `a saved precision is read back`() {
        fun read(precision: String?) = PlaceAddress.from(LocnVO().apply { this.precision = precision })
        assertThat(read("approximate-uncertain")).isEqualTo(PlaceAddress(isApproximate = true, isUncertain = true))
        assertThat(read("unknown")).isEqualTo(PlaceAddress(isUnknown = true))
        assertThat(read(null).isEmpty).isTrue()
    }

    @Test
    fun `a saved location reads the new fields first`() {
        val location = LocnVO().apply {
            name = "The Westin"
            displayName = "Old name"
            sublocation = "1520 Texas Ave"
            streetNumber = "1"
            streetName = "Old St"
            city = "Houston"
            locality = "Old city"
            adminOneName = "Texas"
            postalCode = "77002"
            country = "United States of America"
        }
        assertThat(PlaceAddress.from(location)).isEqualTo(westin)
    }

    @Test
    fun `a saved location falls back to the old fields`() {
        val location = LocnVO().apply {
            displayName = "Old name"
            streetNumber = "1"
            streetName = "Old St"
            locality = "Old city"
        }
        assertThat(PlaceAddress.from(location))
            .isEqualTo(PlaceAddress(name = "Old name", address = "1 Old St", city = "Old city"))
        assertThat(PlaceAddress.from(null).isEmpty).isTrue()
    }

    @Test
    fun `a picked place takes its parts, and the country name from the app's list`() {
        val parts = listOf(
            PlaceAddress.Part(listOf("street_number"), "1520", "1520"),
            PlaceAddress.Part(listOf("route"), "Texas Avenue", "Texas Ave"),
            PlaceAddress.Part(listOf("locality", "political"), "Houston", "Houston"),
            PlaceAddress.Part(listOf("administrative_area_level_1", "political"), "Texas", "TX"),
            PlaceAddress.Part(listOf("country", "political"), "United States", "US"),
            PlaceAddress.Part(listOf("postal_code"), "77002", "77002")
        )
        assertThat(PlaceAddress.from("The Westin", parts))
            .isEqualTo(westin.copy(address = "1520 Texas Avenue"))
    }

    @Test
    fun `a picked place with no locality uses the postal town, and an unknown country keeps Google's text`() {
        val parts = listOf(
            PlaceAddress.Part(listOf("postal_town"), "London", "London"),
            PlaceAddress.Part(listOf("country", "political"), "Atlantis", "ZZ")
        )
        assertThat(PlaceAddress.from(null, parts)).isEqualTo(PlaceAddress(city = "London", country = "Atlantis"))
    }

    @Test
    fun `the country list is in order and searchable`() {
        val names = CountryCatalog.all.map { it.name }
        assertThat(names.indexOf("Åland Islands")).isLessThan(names.indexOf("Albania"))
        assertThat(names.first()).isEqualTo("Afghanistan")
        assertThat(CountryCatalog.search("aland").map { it.name }).contains("Åland Islands")
        assertThat(CountryCatalog.search("us").map { it.name }).contains("United States of America")
        assertThat(CountryCatalog.search("  ")).hasSize(CountryCatalog.all.size)
        assertThat(CountryCatalog.search("Walhalla")).isEmpty()
        assertThat(CountryCatalog.nameForCode("ro")).isEqualTo("Romania")
    }
}
