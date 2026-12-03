package com.zainb.compassplus.math

import com.zainb.compassplus.data.CoordinateFormat
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import org.locationtech.proj4j.CRSFactory
import org.locationtech.proj4j.CoordinateTransformFactory
import org.locationtech.proj4j.ProjCoordinate

internal fun normalizeBearing(degrees: Float): Float = (degrees % 360f + 360f) % 360f

internal fun shortestTurn(from: Float, to: Float): Float =
    normalizeBearing(to - from + 180f) - 180f

internal fun defaultBearingSelection(target: Int?, heading: Float?): Int =
    target?.mod(360) ?: heading?.roundToInt()?.mod(360) ?: 0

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

internal data class CardinalDirections(
    val north: String = "N",
    val south: String = "S",
    val east: String = "E",
    val west: String = "W",
) {
    fun latitudeHemisphere(latitude: Double): String = if (latitude < 0) south else north
    fun longitudeHemisphere(longitude: Double): String = if (longitude < 0) west else east
    fun utmBand(isNorth: Boolean): String = if (isNorth) north else south
}

internal fun formatBorderCoordinates(
    latitude: Double,
    longitude: Double,
    format: CoordinateFormat,
    cardinals: CardinalDirections = CardinalDirections(),
    locale: Locale = Locale.getDefault(),
): Pair<String, String>? {
    val ns = cardinals.latitudeHemisphere(latitude)
    val ew = cardinals.longitudeHemisphere(longitude)
    return when (format) {
        CoordinateFormat.DD -> {
            val decimalFormat = DecimalFormat("0.###", DecimalFormatSymbols.getInstance(locale)).apply {
                roundingMode = RoundingMode.HALF_UP
            }
            Pair(
                "${decimalFormat.format(abs(latitude))}°$ns",
                "${decimalFormat.format(abs(longitude))}°$ew",
            )
        }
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
            val band = cardinals.utmBand(utm.north)
            Pair(
                String.format(locale, "%d%s %d%s", utm.zone, band, utm.easting, cardinals.east),
                String.format(locale, "%d%s", utm.northing, cardinals.north),
            )
        }
    }
}
