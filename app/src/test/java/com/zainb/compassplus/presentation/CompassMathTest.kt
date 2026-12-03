package com.zainb.compassplus.presentation

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CompassMathTest {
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
    fun borderCoordinatesSupportDdDmsAndUtm() {
        assertEquals(
            Pair("37.4220°N", "122.0841°W"),
            formatBorderCoordinates(37.4220, -122.0841, CoordinateFormat.DD, Locale.US),
        )
        assertEquals(
            Pair("33°51′35″S", "151°12′55″E"),
            formatBorderCoordinates(-33.859722, 151.215278, CoordinateFormat.DMS, Locale.US),
        )
        assertEquals(
            Pair("31N 500000E", "0N"),
            formatBorderCoordinates(0.0, 3.0, CoordinateFormat.UTM, Locale.US),
        )
        assertNull(formatBorderCoordinates(85.0, 0.0, CoordinateFormat.UTM, Locale.US))
    }
}
