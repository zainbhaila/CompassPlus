package com.zainb.compassplus.math

import com.zainb.compassplus.data.CoordinateFormat
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import org.locationtech.proj4j.CRSFactory
import org.locationtech.proj4j.CoordinateTransform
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

/**
 * A sexagesimal angle. [seconds] keeps its fraction so one conversion can serve both precisions:
 * the coordinates card shows the fraction, the bezel calls [roundedToSeconds] first.
 */
internal data class Dms(val degrees: Int, val minutes: Int, val seconds: Double)

internal fun toDms(value: Double): Dms {
    val totalSeconds = abs(value) * 3600.0
    val wholeMinutes = floor(totalSeconds / 60.0).toInt()
    return Dms(
        degrees = wholeMinutes / 60,
        minutes = wholeMinutes % 60,
        seconds = totalSeconds - wholeMinutes * 60.0,
    )
}

/**
 * Rounds to whole seconds, carrying into minutes and degrees so 12°59′59.96″ reads as 13°, not
 * 12°59′60″. Rounding here rather than in [toDms] is what keeps the card and the bezel agreeing:
 * both start from the same unrounded conversion.
 */
internal fun Dms.roundedToSeconds(): Dms {
    val totalSeconds = degrees * 3600 + minutes * 60 + seconds.roundToInt()
    return Dms(
        degrees = totalSeconds / 3600,
        minutes = totalSeconds / 60 % 60,
        seconds = (totalSeconds % 60).toDouble(),
    )
}

/**
 * A UTM grid reference. [easting] and [northing] are metres, kept unrounded so callers can choose
 * their own precision: the bezel rounds to whole metres, the coordinates card does not.
 */
internal data class Utm(
    val zone: Int,
    val north: Boolean,
    val easting: Double,
    val northing: Double,
)

private val crsFactory = CRSFactory()
private val transformFactory = CoordinateTransformFactory()
private val wgs84 = crsFactory.createFromParameters("WGS 84", "+proj=longlat +datum=WGS84")

/**
 * Cache of one transform per UTM zone and hemisphere. Building a transform parses a proj string,
 * which is too costly to repeat for every location fix. Access is guarded because neither the
 * cache nor [CoordinateTransform.transform] is thread safe.
 */
private val utmTransforms = HashMap<Int, CoordinateTransform>()

private fun projectToUtm(zone: Int, north: Boolean, latitude: Double, longitude: Double) =
    synchronized(utmTransforms) {
        val transform = utmTransforms.getOrPut(if (north) zone else -zone) {
            val hemisphere = if (north) "" else " +south"
            val target = crsFactory.createFromParameters(
                "UTM", "+proj=utm +zone=$zone +datum=WGS84 +units=m$hemisphere",
            )
            transformFactory.createTransform(wgs84, target)
        }
        transform.transform(ProjCoordinate(longitude, latitude), ProjCoordinate())
    }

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
    val projected = projectToUtm(zone, north, latitude, longitude)
    return Utm(zone, north, projected.x, projected.y)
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
            val lat = toDms(latitude).roundedToSeconds()
            val lon = toDms(longitude).roundedToSeconds()
            Pair(
                String.format(
                    locale,
                    "%d°%02d′%02d″%s",
                    lat.degrees,
                    lat.minutes,
                    lat.seconds.toInt(),
                    ns,
                ),
                String.format(
                    locale,
                    "%d°%02d′%02d″%s",
                    lon.degrees,
                    lon.minutes,
                    lon.seconds.toInt(),
                    ew,
                ),
            )
        }
        CoordinateFormat.UTM -> {
            val utm = toUtm(latitude, longitude) ?: return null
            val band = cardinals.utmBand(utm.north)
            Pair(
                String.format(
                    locale,
                    "%d%s %d%s",
                    utm.zone,
                    band,
                    utm.easting.roundToInt(),
                    cardinals.east,
                ),
                String.format(locale, "%d%s", utm.northing.roundToInt(), cardinals.north),
            )
        }
    }
}
