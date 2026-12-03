package com.zainb.compassplus.math

import com.zainb.compassplus.data.CoordinateFormat
import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CompassMathTest {
    @Test
    fun defaultBearingUsesTargetOrCurrentHeadingAndWraps360() {
        assertEquals(135, defaultBearingSelection(target = 135, heading = 42f))
        assertEquals(42, defaultBearingSelection(target = null, heading = 42.4f))
        assertEquals(0, defaultBearingSelection(target = null, heading = 359.7f))
        assertEquals(0, defaultBearingSelection(target = null, heading = null))
    }

    @Test
    fun bearingInputAcceptsBothNorthEndpointsAndRejectsOutOfRangeValues() {
        assertEquals(0, parseBearing("0"))
        assertEquals(0, parseBearing("360"))
        assertEquals(359, parseBearing(" 359 "))
        for (invalid in listOf("", "-1", "361", "12.5", "east")) {
            assertNull(parseBearing(invalid))
        }
    }

    @Test
    fun bearingCorrectionCrossesNorthInTheShorterDirection() {
        assertEquals(20f, shortestTurn(350f, 10f), 0.001f)
        assertEquals(-20f, shortestTurn(10f, 350f), 0.001f)
        assertEquals(0f, shortestTurn(359f, 359f), 0.001f)
    }

    @Test
    fun dmsRoundingCarriesIntoTheNextDegree() {
        assertEquals(Dms(13, 0, 0), toDms(-12.99999))
        assertEquals(Dms(33, 51, 35), toDms(-33.859722))
    }

    @Test
    fun utmProjectsWgs84InBothHemispheres() {
        assertEquals(Utm(31, true, 500000, 0), toUtm(0.0, 3.0))
        assertEquals(Utm(56, false, 500000, 5017050), toUtm(-45.0, 153.0))
    }

    @Test
    fun utmHandlesExceptionalZonesAndCoverageLimits() {
        assertEquals(32, toUtm(60.0, 4.0)?.zone)
        assertEquals(33, toUtm(78.0, 20.0)?.zone)
        assertEquals(60, toUtm(0.0, 180.0)?.zone)
        assertEquals(1, toUtm(0.0, -180.0)?.zone)
        assertNull(toUtm(84.1, 0.0))
        assertNull(toUtm(-80.1, 0.0))
    }

    @Test
    fun unitConversionRespectsImperialAndMetric() {
        assertEquals(328, metersToUnits(100.0, imperial = true))
        assertEquals(100, metersToUnits(100.0, imperial = false))
    }

    @Test
    fun borderCoordinatesCapDdAtThreeDecimalsAndLocalizeCardinals() {
        assertEquals(
            Pair("37.422°N", "122.084°W"),
            formatBorderCoordinates(37.4220, -122.0841, CoordinateFormat.DD, locale = Locale.US),
        )
        assertEquals(
            Pair("37°N", "122.5°W"),
            formatBorderCoordinates(37.0001, -122.5000, CoordinateFormat.DD, locale = Locale.US),
        )
        val localized = CardinalDirections(north = "Norte", south = "Sur", east = "Este", west = "Oeste")
        assertEquals(
            Pair("33°51′35″Sur", "151°12′55″Este"),
            formatBorderCoordinates(-33.859722, 151.215278, CoordinateFormat.DMS, localized, Locale.US),
        )
        assertEquals(
            Pair("31Norte 500000Este", "0Norte"),
            formatBorderCoordinates(0.0, 3.0, CoordinateFormat.UTM, localized, Locale.US),
        )
        assertNull(formatBorderCoordinates(85.0, 0.0, CoordinateFormat.UTM, locale = Locale.US))
    }
}
