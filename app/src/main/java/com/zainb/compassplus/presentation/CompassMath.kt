package com.zainb.compassplus.presentation

import java.util.Locale
import org.locationtech.proj4j.CRSFactory
import org.locationtech.proj4j.CoordinateTransformFactory
import org.locationtech.proj4j.ProjCoordinate
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun normalizeBearing(degrees: Float): Float = (degrees % 360f + 360f) % 360f

internal fun shortestTurn(from: Float, to: Float): Float =
    normalizeBearing(to - from + 180f) - 180f

internal fun parseBearing(text: String): Int? =
    text.trim().toIntOrNull()?.takeIf { it in 0..360 }?.rem(360)

internal fun metersToUnits(meters: Double, imperial: Boolean): Int =
    (if (imperial) meters / 0.3048 else meters).roundToInt()

internal data class Dms(val degrees: Int, val minutes: Int, val seconds: Int)

internal fun toDms(value: Double): Dms {
    val seconds = (abs(value) * 3600).roundToInt()
    return Dms(seconds / 3600, seconds / 60 % 60, seconds % 60)
}

internal data class Utm(val zone: Int, val north: Boolean, val easting: Int, val northing: Int)

internal fun toUtm(latitude: Double, longitude: Double): Utm? {
    if (latitude !in -80.0..84.0 || longitude !in -180.0..180.0) return null

    // Norway and Svalbard use wider zones than the standard six-degree grid.
    val zone = when {
        latitude in 56.0..<64.0 && longitude in 3.0..<12.0 -> 32
        latitude in 72.0..84.0 && longitude in 0.0..<42.0 -> when {
            longitude < 9 -> 31
            longitude < 21 -> 33
            longitude < 33 -> 35
            else -> 37
        }
        else -> (((longitude + 180) / 6).toInt() + 1).coerceAtMost(60)
    }
    val north = latitude >= 0
    val crs = CRSFactory()
    val source = crs.createFromParameters("WGS 84", "+proj=longlat +datum=WGS84")
    val hemisphere = if (north) "" else " +south"
    val target = crs.createFromParameters(
        "UTM", "+proj=utm +zone=$zone +datum=WGS84 +units=m$hemisphere",
    )
    val projected = CoordinateTransformFactory().createTransform(source, target)
        .transform(ProjCoordinate(longitude, latitude), ProjCoordinate())
    return Utm(zone, north, projected.x.roundToInt(), projected.y.roundToInt())
}

internal fun formatBorderCoordinates(
    latitude: Double,
    longitude: Double,
    format: CoordinateFormat,
    locale: Locale = Locale.getDefault(),
): Pair<String, String>? {
    val ns = if (latitude < 0) "S" else "N"
    val ew = if (longitude < 0) "W" else "E"
    return when (format) {
        CoordinateFormat.DD -> Pair(
            String.format(locale, "%.4f°%s", abs(latitude), ns),
            String.format(locale, "%.4f°%s", abs(longitude), ew),
        )
        CoordinateFormat.DMS -> {
            val lat = toDms(latitude)
            val lon = toDms(longitude)
            Pair(
                String.format(locale, "%d°%02d′%02d″%s", lat.degrees, lat.minutes, lat.seconds, ns),
                String.format(locale, "%d°%02d′%02d″%s", lon.degrees, lon.minutes, lon.seconds, ew),
            )
        }
        CoordinateFormat.UTM -> {
            val utm = toUtm(latitude, longitude) ?: return null
            val band = if (utm.north) "N" else "S"
            Pair(
                String.format(locale, "%d%s %dE", utm.zone, band, utm.easting),
                String.format(locale, "%dN", utm.northing),
            )
        }
    }
}
