package org.permanent.permanent.models

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.Test
import kotlin.math.abs

class CoordinatesTextTest {

    @Test
    fun `every accepted way of writing a place reads as the same place`() {
        listOf(
            "38°42'28.3\" N   9°24'00.5\" W",
            "38°42'28.3\"N, 9°24'00.5\"W",
            "9°24'00.5\" W 38°42'28.3\" N",
            "38°42′28.3″ N 9°24′00.5″ W",
            "38°42’28.3” N 9°24’00.5” W",
            "38°42'28.3'' n; 9°24'00.5'' w",
            "38.707861, -9.400139",
            "38.707861 N 9.400139 W",
            "+38.707861 -9.400139",
            "  38.707861;-9.400139  "
        ).forEach { text ->
            val place = CoordinatesText.parse(text)
            assertWithMessage(text).that(place).isNotNull()
            assertWithMessage(text).that(abs(place!!.latitude - 38.707861)).isLessThan(0.000001)
            assertWithMessage(text).that(abs(place.longitude + 9.400139)).isLessThan(0.000001)
        }
    }

    @Test
    fun `degrees with minutes and no seconds are read`() {
        assertThat(CoordinatesText.parse("38°30' S 9°15' E")).isEqualTo(Coordinates(-38.5, 9.25))
    }

    @Test
    fun `a minus sign before zero degrees is kept`() {
        assertThat(CoordinatesText.parse("-0°30' 0°15'")).isEqualTo(Coordinates(-0.5, 0.25))
        assertThat(CoordinatesText.parse("0.5, -0.25")?.longitude).isEqualTo(-0.25)
    }

    @Test
    fun `text that names no place on Earth is not read`() {
        listOf(
            "", "abc", "38.70", "38.70786", "95 N 10 E", "10 N 181 E", "91, 10", "10, -180.5",
            "38°60' N 9° W", "38°10'60\" N 9° W", "-38 N 9 W", "-0 N 9 W", "38 N 9 S", "38 E 9 W",
            "38 N 9 W 3", "38,7 9,4 1"
        ).forEach { text ->
            assertWithMessage(text).that(CoordinatesText.parse(text)).isNull()
        }
    }

    @Test
    fun `the limits of the Earth are places`() {
        assertThat(CoordinatesText.parse("90 S 180 W")).isEqualTo(Coordinates(-90.0, -180.0))
    }

    @Test
    fun `the written text has six decimals, a point and a minus sign`() {
        assertThat(CoordinatesText.decimalDegrees(Coordinates(48.85837, 2.294481)))
            .isEqualTo("48.858370, 2.294481")
        assertThat(CoordinatesText.decimalDegrees(Coordinates(38.7078614, -9.4001392)))
            .isEqualTo("38.707861, -9.400139")
        assertThat(CoordinatesText.decimalDegrees(Coordinates(-35.41, 138.87)))
            .isEqualTo("-35.410000, 138.870000")
    }

    @Test
    fun `a small number that rounds to zero has no minus sign`() {
        assertThat(CoordinatesText.decimalDegrees(Coordinates(-0.0000001, -0.0000004)))
            .isEqualTo("0.000000, 0.000000")
    }

    @Test
    fun `the written text reads back as the same place`() {
        listOf(
            38.707861 to -9.400139, -33.8688 to 151.2093, 0.0 to 0.0,
            89.99999 to -179.99999, 35.41 to 138.87, -90.0 to 180.0
        ).forEach { (latitude, longitude) ->
            val text = CoordinatesText.decimalDegrees(Coordinates(latitude, longitude))
            val place = CoordinatesText.parse(text)
            assertWithMessage(text).that(place).isNotNull()
            assertWithMessage(text).that(abs(place!!.latitude - latitude)).isAtMost(0.0000005 + 1e-12)
            assertWithMessage(text).that(abs(place.longitude - longitude)).isAtMost(0.0000005 + 1e-12)
        }
    }

    @Test
    fun `two places are the same only when both numbers match`() {
        val place = Coordinates(1.0, 2.0)
        assertThat(place.isSamePlaceAs(Coordinates(1.0, 2.0))).isTrue()
        assertThat(place.isSamePlaceAs(Coordinates(1.0, 3.0))).isFalse()
        assertThat(place.isSamePlaceAs(null)).isFalse()
    }
}
