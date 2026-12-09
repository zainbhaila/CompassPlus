package com.zainb.compassplus.presentation

import android.hardware.SensorManager
import android.text.format.DateFormat
import android.text.format.DateUtils
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.AmbientModeManager
import androidx.wear.compose.foundation.AmbientTickEffect
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CardDefaults
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Picker
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScreenScaffoldDefaults
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TextDefaults
import androidx.wear.compose.material3.TimeText
import androidx.wear.compose.material3.TimeTextDefaults
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import androidx.wear.compose.material3.rememberPickerState
import androidx.wear.compose.material3.timeTextCurvedText
import androidx.wear.compose.ui.tooling.preview.WearPreviewDevices
import androidx.wear.compose.ui.tooling.preview.WearPreviewFontScales
import com.zainb.compassplus.R
import com.zainb.compassplus.data.BorderSlot
import com.zainb.compassplus.data.CompassPreferences
import com.zainb.compassplus.data.CoordinateFormat
import com.zainb.compassplus.data.DialComplication
import com.zainb.compassplus.data.PressureUnit
import com.zainb.compassplus.location.LocationSnapshot
import com.zainb.compassplus.location.LocationStatus
import com.zainb.compassplus.math.CardinalDirections
import com.zainb.compassplus.math.formatBorderCoordinates
import com.zainb.compassplus.math.metersToUnits
import com.zainb.compassplus.math.parseBearing
import com.zainb.compassplus.math.toDms
import com.zainb.compassplus.math.toUtm
import com.zainb.compassplus.presentation.theme.CompassPlusTheme
import com.zainb.compassplus.sensors.Inclination
import java.math.MathContext
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class CompassUiState(
    val preferences: CompassPreferences,
    val headingProvider: () -> Float?,
    val trueNorth: Boolean,
    val compassAvailable: Boolean,
    val accuracy: Int?,
    val pressure: Float?,
    val barometerAvailable: Boolean,
    val locationStatus: LocationStatus,
    val fix: LocationSnapshot?,
    val gpsAltitudeMeters: Double?,
    val target: Int?,
    val locationSettingsRequired: Boolean,
    val declination: Float? = null,
    val inclinationProvider: () -> Inclination? = { null },
)

internal data class CompassActions(
    val onLocationPermission: () -> Unit = {},
    val onLocationSettings: () -> Unit = {},
    val onRefreshLocation: () -> Unit = {},
    val onBearing: () -> Unit = {},
    val onCalibrate: () -> Unit = {},
    val onSettings: () -> Unit = {},
)

@Composable
internal fun CompassScreen(
    state: CompassUiState,
    listState: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    actions: CompassActions = CompassActions(),
) {
    val preferences = state.preferences
    val fix = state.fix
    val cardinals = rememberCardinalDirections()
    // The inclinometer's zero reference, captured from a live reading when the user tares. Held
    // here rather than in the card so the bezel complication reports the same angles.
    var tarePitch by rememberSaveable { mutableStateOf(Float.NaN) }
    var tareRoll by rememberSaveable { mutableStateOf(Float.NaN) }
    val tared = !tarePitch.isNaN() && !tareRoll.isNaN()
    val elevationUnit = stringResource(if (preferences.imperial) R.string.unit_ft else R.string.unit_m)
    val barometricAltitudeMeters = state.pressure?.let { hpa ->
        SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, hpa)
    }
    val borderCoordinates = if (preferences.usesBorderCoordinates && fix != null) {
        val locale = LocalConfiguration.current.locales[0]
        remember(fix.latitude, fix.longitude, preferences.coordinateFormat, cardinals, locale) {
            formatBorderCoordinates(
                latitude = fix.latitude,
                longitude = fix.longitude,
                format = preferences.coordinateFormat,
                cardinals = cardinals,
                locale = locale,
            )
        }
    } else {
        null
    }

    val defaults = ScreenScaffoldDefaults.contentPadding
    val direction = LocalLayoutDirection.current
    val horizontalStart = defaults.calculateStartPadding(direction)
    val horizontalEnd = defaults.calculateEndPadding(direction)
    val itemHorizontalPadding = Modifier.padding(start = horizontalStart, end = horizontalEnd)

    val configuration = LocalConfiguration.current
    val viewportWidth = configuration.screenWidthDp.dp
    val viewportHeight = configuration.screenHeightDp.dp
    val showIndicator = !LocalScrollCaptureInProgress.current
    ScreenScaffold(
        scrollState = listState,
        scrollIndicator = { if (showIndicator) ScrollIndicator(listState) },
        contentPadding = PaddingValues(bottom = defaults.calculateBottomPadding()),
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp),
            flingBehavior = rememberCompassSnapFlingBehavior(listState),
            rotaryScrollableBehavior = rememberCompassRotarySnapBehavior(listState),
        ) {
            item(key = "face", contentType = "face") {
                val inclinationProvider = state.inclinationProvider
                val roundedTilt = if (preferences.hasComplication(DialComplication.INCLINOMETER)) {
                    // Rounding inside the derived state keeps the dial off the recomposition path
                    // until the displayed whole degrees actually change.
                    val rounded by remember(inclinationProvider, tarePitch, tareRoll) {
                        derivedStateOf {
                            inclinationProvider()
                                ?.relativeTo(tarePitch, tareRoll)
                                ?.roundedToDegrees()
                        }
                    }
                    rounded?.let {
                        stringResource(R.string.inclination_border, it.pitch, it.roll)
                    }
                } else {
                    null
                }
                val textForSlot: @Composable (BorderSlot) -> String? = { slot ->
                    when (preferences.complicationAt(slot)) {
                        DialComplication.NONE -> null
                        DialComplication.LATITUDE -> borderCoordinates?.first
                        DialComplication.LONGITUDE -> borderCoordinates?.second
                        DialComplication.DECLINATION -> state.declination?.let {
                            stringResource(
                                R.string.declination_border,
                                declinationReading(it, cardinals, compact = true),
                            )
                        }
                        DialComplication.INCLINOMETER -> roundedTilt
                        DialComplication.PRESSURE -> state.pressure?.let { hpa ->
                            val unit = preferences.pressureUnit
                            stringResource(
                                R.string.measurement,
                                stringResource(unit.valueFormat, hpa * unit.factor),
                                stringResource(unit.label),
                            )
                        }
                        DialComplication.COMBINED_ALTITUDE ->
                            (state.gpsAltitudeMeters ?: barometricAltitudeMeters?.toDouble())
                                ?.let { compactAltitude(it, preferences.imperial, elevationUnit) }
                        DialComplication.GPS_ALTITUDE -> state.gpsAltitudeMeters
                            ?.let { compactAltitude(it, preferences.imperial, elevationUnit) }
                        DialComplication.BAROMETRIC_ALTITUDE -> barometricAltitudeMeters?.toDouble()
                            ?.let { compactAltitude(it, preferences.imperial, elevationUnit) }
                    }
                }
                val borderText = BorderComplications(
                    upperLeft = textForSlot(BorderSlot.UPPER_LEFT),
                    upperRight = textForSlot(BorderSlot.UPPER_RIGHT),
                    lowerLeft = textForSlot(BorderSlot.LOWER_LEFT),
                    lowerRight = textForSlot(BorderSlot.LOWER_RIGHT),
                )
                CompassFace(
                    headingProvider = state.headingProvider,
                    target = state.target,
                    canCompare = preferences.magneticNorth || state.trueNorth,
                    compassAvailable = state.compassAvailable,
                    modifier = Modifier.size(viewportWidth, viewportHeight),
                    showTime = preferences.showTime,
                    complications = borderText,
                )
            }
            item(key = "bearing", contentType = "action") {
                WatchAction(
                    label = R.string.bearing_lock,
                    onClick = actions.onBearing,
                    modifier = itemHorizontalPadding,
                    detail = state.target?.let { stringResource(R.string.target_bearing, it) },
                    enabled = state.compassAvailable,
                )
            }
            item(key = "calibrate", contentType = "action") {
                WatchAction(
                    label = R.string.calibrate,
                    onClick = actions.onCalibrate,
                    modifier = itemHorizontalPadding,
                    detail = if (state.accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE ||
                        state.accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW
                    ) {
                        stringResource(R.string.low_accuracy)
                    } else {
                        null
                    },
                )
            }
            item(key = "settings", contentType = "action") {
                WatchAction(
                    label = R.string.settings,
                    onClick = actions.onSettings,
                    modifier = itemHorizontalPadding,
                )
            }
            if (preferences.showBarometer) {
                item(key = "pressure", contentType = "card") {
                    val unit = preferences.pressureUnit
                    SensorCard(
                        title = R.string.barometer,
                        value = state.pressure?.let { hpa ->
                            stringResource(
                                R.string.measurement,
                                roundedNumber(
                                hpa.toString().toBigDecimal() * unit.factor.toBigDecimal(),
                                PRESSURE_FRACTION_DIGITS,
                            ),
                                stringResource(unit.label),
                            )
                        } ?: stringResource(
                            if (state.barometerAvailable) R.string.waiting_pressure
                            else R.string.barometer_unavailable,
                        ),
                        modifier = itemHorizontalPadding,
                        detail = barometricAltitudeMeters?.let {
                            stringResource(
                                R.string.converted_altitude_detail,
                                // Whole units: this is derived from the standard atmosphere, so it
                                // is only ever good to a few metres whatever the arithmetic says.
                                distanceReading(
                                    meters = it,
                                    imperial = preferences.imperial,
                                    unit = elevationUnit,
                                    fractionDigits = BAROMETRIC_ALTITUDE_FRACTION_DIGITS,
                                ),
                            )
                        },
                    )
                }
            }
            if (preferences.showAltimeter) {
                item(key = "altitude", contentType = "card") {
                    val gpsAltitude = state.gpsAltitudeMeters
                    val altitude = gpsAltitude ?: barometricAltitudeMeters
                    SensorCard(
                        title = R.string.altimeter,
                        value = altitude?.let {
                            // Precision follows the source the subtitle names: a GPS fix earns
                            // its decimals, the standard-atmosphere fallback does not.
                            distanceReading(
                                meters = it,
                                imperial = preferences.imperial,
                                unit = elevationUnit,
                                fractionDigits = if (gpsAltitude != null) {
                                    DISTANCE_FRACTION_DIGITS
                                } else {
                                    BAROMETRIC_ALTITUDE_FRACTION_DIGITS
                                },
                            )
                        } ?: stringResource(
                            if (state.barometerAvailable) R.string.waiting_pressure
                            else state.locationStatus.readingLabel(),
                        ),
                        modifier = itemHorizontalPadding,
                        detail = when {
                            gpsAltitude != null -> stringResource(R.string.altitude_source_gps)
                            altitude != null -> stringResource(R.string.altitude_source_barometer)
                            else -> null
                        },
                    )
                }
            }
            if (preferences.showInclinometer) {
                item(key = "inclination", contentType = "card") {
                    val inclinationProvider = state.inclinationProvider
                    // Quantising inside the derived state is what keeps this card off the
                    // recomposition path: the raw floats differ on every sample, so formatting them
                    // directly re-laid out the text at the sensor's rate.
                    val tilt by remember(inclinationProvider, tarePitch, tareRoll) {
                        derivedStateOf {
                            inclinationProvider()
                                ?.relativeTo(tarePitch, tareRoll)
                                ?.quantisedToTenths()
                        }
                    }
                    val reading = tilt
                    SensorCard(
                        title = R.string.inclinometer,
                        value = reading?.let {
                            stringResource(
                                R.string.inclination_card,
                                roundedNumber(it.pitch, TILT_FRACTION_DIGITS),
                                roundedNumber(it.roll, TILT_FRACTION_DIGITS),
                            )
                        } ?: stringResource(
                            if (state.compassAvailable) R.string.waiting_sensor
                            else R.string.inclinometer_unavailable,
                        ),
                        modifier = itemHorizontalPadding,
                        detail = when {
                            tared -> stringResource(R.string.tilt_clear_zero)
                            reading != null -> stringResource(R.string.tilt_set_zero)
                            else -> null
                        },
                        onClick = if (tared || reading != null) {
                            {
                                if (tared) {
                                    tarePitch = Float.NaN
                                    tareRoll = Float.NaN
                                } else {
                                    // Read at click time, not composition time, so this card does
                                    // not resubscribe to the sensor. Tare also captures the
                                    // untared angle, so re-taring re-zeroes from level rather than
                                    // compounding the offset already applied.
                                    inclinationProvider()?.let {
                                        tarePitch = it.pitch
                                        tareRoll = it.roll
                                    }
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
            }
            if (preferences.showDeclination) {
                item(key = "declination", contentType = "card") {
                    val declinationFix = state.fix
                    // Declination is computed from a single cached fix that can outlive the walk
                    // that invalidated it, so show how old it is and let a tap ask for a new one.
                    val now by produceState(System.currentTimeMillis()) {
                        while (true) {
                            value = System.currentTimeMillis()
                            delay(FIX_AGE_TICK)
                        }
                    }
                    SensorCard(
                        title = R.string.declination,
                        value = state.declination?.let {
                            declinationReading(it, cardinals, compact = false)
                        } ?: stringResource(state.locationStatus.readingLabel()),
                        modifier = itemHorizontalPadding,
                        detail = declinationFix?.let {
                            // Clamped to the past: a fix carries the provider's clock, which can
                            // run ahead of ours, and "in 8 sec." is nonsense for a reading we
                            // already have. Sub-minute ages get their own wording for the same
                            // reason - "0 min. ago" is a worse way to say "just now".
                            val fixTime = minOf(it.timeMillis, now)
                            if (now - fixTime < DateUtils.MINUTE_IN_MILLIS) {
                                stringResource(R.string.declination_fix_fresh)
                            } else {
                                stringResource(
                                    R.string.declination_fix_age,
                                    DateUtils.getRelativeTimeSpanString(
                                        fixTime,
                                        now,
                                        DateUtils.MINUTE_IN_MILLIS,
                                        DateUtils.FORMAT_ABBREV_RELATIVE,
                                    ),
                                )
                            }
                        },
                        onClick = actions.onRefreshLocation.takeIf { declinationFix != null },
                    )
                }
            }
            if (preferences.needsLocationPrompt) {
                when {
                    state.locationStatus == LocationStatus.PERMISSION_REQUIRED ->
                        item(key = "location_perm", contentType = "action") {
                            LocationPermissionAction(
                                settingsRequired = state.locationSettingsRequired,
                                onClick = actions.onLocationPermission,
                                modifier = itemHorizontalPadding,
                            )
                        }
                    state.locationStatus == LocationStatus.DISABLED ->
                        item(key = "location_disabled", contentType = "action") {
                            WatchAction(
                                label = R.string.enable_location,
                                onClick = actions.onLocationSettings,
                                modifier = itemHorizontalPadding,
                            )
                        }
                    preferences.showCoordinates && fix != null ->
                        item(key = "location_coords", contentType = "card") {
                            CoordinatesCard(
                                fix = fix,
                                format = preferences.coordinateFormat,
                                imperial = preferences.imperial,
                                cardinals = cardinals,
                                modifier = itemHorizontalPadding,
                            )
                        }
                    fix == null && (preferences.showCoordinates || !preferences.magneticNorth) ->
                        item(key = "location_wait", contentType = "card") {
                            SensorCard(
                                title = if (preferences.showCoordinates) {
                                    R.string.coordinates
                                } else {
                                    R.string.true_north
                                },
                                value = stringResource(state.locationStatus.readingLabel()),
                                modifier = itemHorizontalPadding,
                            )
                        }
                }
            }
        }
    }
}

/** Pitch and roll as the whole degrees the bezel shows, so redraws track the visible value. */
private data class RoundedTilt(val pitch: Int, val roll: Int)

private fun Inclination.roundedToDegrees() = RoundedTilt(pitch.roundToInt(), roll.roundToInt())

/**
 * Pitch and roll snapped to the tenth of a degree the card shows.
 *
 * A tenth is already finer than the sensor can justify, and snapping is what lets the card compare
 * equal between samples so it stops recomposing on sensor noise alone.
 */
private fun Inclination.quantisedToTenths() = Inclination(
    pitch = round(pitch * 10f) / 10f,
    roll = round(roll * 10f) / 10f,
)

/** How often the declination card re-reads the clock to age its fix. */
private val FIX_AGE_TICK = 15.seconds

/**
 * Re-zeroes a reading against a tared reference, so the inclinometer measures slope relative to
 * whatever the user called level rather than relative to gravity.
 *
 * [Float.NaN] means no reference has been captured, in which case the reading passes through.
 */
private fun Inclination.relativeTo(pitchZero: Float, rollZero: Float): Inclination =
    if (pitchZero.isNaN() || rollZero.isNaN()) {
        this
    } else {
        Inclination(pitch = pitch - pitchZero, roll = roll - rollZero)
    }

@StringRes
private fun LocationStatus.readingLabel(): Int = when (this) {
    LocationStatus.PERMISSION_REQUIRED -> R.string.allow_location
    LocationStatus.DISABLED -> R.string.enable_location
    LocationStatus.UNAVAILABLE -> R.string.location_unavailable
    LocationStatus.WAITING -> R.string.waiting_location
    LocationStatus.AVAILABLE -> R.string.no_reading
}

// Decimal places each card keeps. Capping matters beyond taste: unit conversion rarely terminates,
// so an uncapped 43.3 m altitude reads as `142.0603674540682 ft` - sixteen digits of
// [MathContext.DECIMAL64], none of which the sensor earned.
private const val PRESSURE_FRACTION_DIGITS = 2
private const val DISTANCE_FRACTION_DIGITS = 2
private const val BAROMETRIC_ALTITUDE_FRACTION_DIGITS = 0
private const val COORDINATE_FRACTION_DIGITS = 4
private const val DECLINATION_FRACTION_DIGITS = 3
private const val TILT_FRACTION_DIGITS = 1

/**
 * Formats to exactly [fractionDigits] decimals, padding as well as rounding, so 43.399 at two
 * decimals reads `43.40` rather than `43.4`. The trailing zero is the point: it says the reading is
 * known to that place, where a ragged `43.4` would imply it stopped being known sooner.
 */
@Composable
private fun roundedNumber(value: Number, fractionDigits: Int): String {
    val locale = LocalConfiguration.current.locales[0]
    val formatter = remember(locale, fractionDigits) {
        NumberFormat.getNumberInstance(locale).apply {
            isGroupingUsed = false
            minimumFractionDigits = fractionDigits
            maximumFractionDigits = fractionDigits
        }
    }
    return formatter.format(value.toString().toBigDecimal())
}

@Composable
private fun compactAltitude(meters: Double, imperial: Boolean, unit: String): String =
    stringResource(R.string.altitude_border, metersToUnits(meters, imperial), unit)

/** A length in metres, shown in the user's unit: altitude, and horizontal accuracy. */
@Composable
private fun distanceReading(
    meters: Number,
    imperial: Boolean,
    unit: String,
    fractionDigits: Int = DISTANCE_FRACTION_DIGITS,
): String {
    val value = if (imperial) {
        meters.toString().toBigDecimal().divide(0.3048.toBigDecimal(), MathContext.DECIMAL64)
    } else {
        meters
    }
    return stringResource(R.string.measurement, roundedNumber(value, fractionDigits), unit)
}

@Composable
private fun declinationReading(degrees: Float, cardinals: CardinalDirections, compact: Boolean): String {
    val magnitude = abs(degrees)
    val value = if (compact) {
        stringResource(R.string.value_one_decimal, magnitude)
    } else {
        roundedNumber(magnitude, DECLINATION_FRACTION_DIGITS)
    }
    val hemisphere = when {
        degrees == 0f || compact && magnitude < 0.05f -> ""
        degrees < 0f -> cardinals.west
        else -> cardinals.east
    }
    return if (hemisphere.isEmpty()) stringResource(R.string.decimal_degrees, value)
    else stringResource(R.string.measurement, stringResource(R.string.decimal_degrees, value), hemisphere)
}

@Composable
internal fun CompassAmbientScreen(
    ambientModeManager: AmbientModeManager? = LocalAmbientModeManager.current,
) {
    var ambientTick by remember { mutableIntStateOf(0) }
    ambientModeManager?.AmbientTickEffect { ambientTick++ }
    val timeFormat = TimeTextDefaults.timeFormat()
    val baseTime = TimeTextDefaults.rememberTimeSource(timeFormat).currentTime()
    val displayedTime = remember(baseTime, ambientTick, timeFormat) {
        if (ambientTick == 0) {
            baseTime
        } else {
            DateFormat.format(timeFormat, System.currentTimeMillis()).toString()
        }
    }
    val scheme = MaterialTheme.colorScheme
    val timeStyle = TimeTextDefaults.timeTextStyle(color = scheme.onSurfaceVariant)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background),
        contentAlignment = Alignment.Center,
    ) {
        TimeText {
            timeTextCurvedText(
                time = displayedTime,
                style = timeStyle,
            )
        }
        Text(
            text = stringResource(R.string.ambient_no_reading),
            color = scheme.onSurfaceVariant,
            style = MaterialTheme.typography.numeralExtraSmall,
            textAlign = TextAlign.Center,
            maxLines = 1,
        )
    }
}

@Composable
private fun rememberCardinalDirections(): CardinalDirections {
    val north = stringResource(R.string.cardinal_north)
    val south = stringResource(R.string.cardinal_south)
    val east = stringResource(R.string.cardinal_east)
    val west = stringResource(R.string.cardinal_west)
    return remember(north, south, east, west) {
        CardinalDirections(north = north, south = south, east = east, west = west)
    }
}

@Composable
private fun TransformingLazyColumnItemScope.CoordinatesCard(
    fix: LocationSnapshot,
    format: CoordinateFormat,
    imperial: Boolean,
    cardinals: CardinalDirections,
    modifier: Modifier = Modifier,
) {
    val accuracyUnit = stringResource(if (imperial) R.string.unit_ft else R.string.unit_m)
    SensorCard(
        title = R.string.coordinates,
        value = coordinateReading(fix.latitude, fix.longitude, format, cardinals),
        modifier = modifier,
        detail = fix.accuracyMeters?.let { accuracy ->
            stringResource(
                R.string.location_accuracy,
                distanceReading(accuracy, imperial, accuracyUnit),
            )
        },
    )
}

@Composable
private fun coordinateReading(
    latitude: Double,
    longitude: Double,
    format: CoordinateFormat,
    cardinals: CardinalDirections,
): String {
    val ns = cardinals.latitudeHemisphere(latitude)
    val ew = cardinals.longitudeHemisphere(longitude)
    return when (format) {
        CoordinateFormat.DD -> stringResource(
            R.string.coordinates_dd,
            roundedNumber(abs(latitude), COORDINATE_FRACTION_DIGITS),
            ns,
            roundedNumber(abs(longitude), COORDINATE_FRACTION_DIGITS),
            ew,
        )
        CoordinateFormat.DMS -> stringResource(
            R.string.coordinate_pair,
            dmsReading(latitude, ns),
            dmsReading(longitude, ew),
        )
        CoordinateFormat.UTM -> {
            val utm = remember(latitude, longitude) { toUtm(latitude, longitude) }
            if (utm == null) {
                stringResource(R.string.utm_unavailable)
            } else {
                stringResource(
                    R.string.coordinates_utm,
                    utm.zone,
                    cardinals.utmBand(utm.north),
                    roundedNumber(utm.easting, COORDINATE_FRACTION_DIGITS),
                    cardinals.east,
                    roundedNumber(utm.northing, COORDINATE_FRACTION_DIGITS),
                    cardinals.north,
                )
            }
        }
    }
}

@Composable
private fun dmsReading(value: Double, hemisphere: String): String {
    // Same conversion the bezel uses, just without its rounding step.
    val dms = toDms(value)
    return stringResource(
        R.string.coordinate_dms,
        dms.degrees,
        dms.minutes,
        roundedNumber(dms.seconds, COORDINATE_FRACTION_DIGITS),
        hemisphere,
    )
}

@Composable
internal fun BearingScreen(
    initialBearing: Int,
    hasLockedTarget: Boolean,
    initialManualEntry: Boolean = false,
    onSet: (Int?) -> Unit,
) {
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()
    val pickerState = rememberPickerState(
        initialNumberOfOptions = 360,
        initiallySelectedIndex = initialBearing.mod(360),
        shouldRepeatOptions = true,
    )
    var manualEntry by rememberSaveable { mutableStateOf(initialManualEntry) }
    val textFieldState = rememberTextFieldState(initialBearing.mod(360).toString())

    fun openManualEntry() {
        textFieldState.setTextAndPlaceCursorAtEnd(pickerState.selectedOptionIndex.toString())
        manualEntry = true
    }

    if (manualEntry) {
        BearingManualInput(
            textFieldState = textFieldState,
            hasLockedTarget = hasLockedTarget,
            onConfirm = onSet,
            onClear = { onSet(null) },
            onUseWheel = {
                parseBearing(textFieldState.text.toString())?.let { valid ->
                    scope.launch { pickerState.scrollToOption(valid) }
                }
                manualEntry = false
            },
        )
        return
    }

    val scheme = MaterialTheme.colorScheme
    val enterBearingLabel = stringResource(R.string.enter_bearing)
    ScreenScaffold(timeText = {}) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 14.dp, bottom = 12.dp, start = 16.dp, end = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = stringResource(R.string.bearing_lock),
                style = MaterialTheme.typography.labelMedium,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Picker(
                state = pickerState,
                onSelected = ::openManualEntry,
                contentDescription = {
                    val degrees = pickerState.selectedOptionIndex
                    resources.getQuantityString(R.plurals.bearing_accessibility, degrees, degrees)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalSpacing = 2.dp,
            ) { optionIndex ->
                val isSelected = optionIndex == selectedOptionIndex
                Row(
                    modifier = Modifier
                        .then(
                            if (isSelected) {
                                Modifier
                                    .background(scheme.surfaceContainer, CircleShape)
                                    .clickable(
                                        onClickLabel = enterBearingLabel,
                                        onClick = ::openManualEntry,
                                    )
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.degrees, optionIndex),
                        style = MaterialTheme.typography.numeralSmall,
                        color = if (isSelected) scheme.primary else scheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    if (isSelected) {
                        Icon(
                            imageVector = EditVector,
                            contentDescription = enterBearingLabel,
                            tint = scheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (hasLockedTarget) {
                    FilledTonalIconButton(
                        onClick = { onSet(null) },
                        modifier = Modifier.size(IconButtonDefaults.SmallButtonSize),
                    ) {
                        Icon(
                            imageVector = CloseVector,
                            contentDescription = stringResource(R.string.clear_bearing),
                        )
                    }
                }
                FilledIconButton(
                    onClick = { onSet(pickerState.selectedOptionIndex) },
                    modifier = Modifier.size(IconButtonDefaults.SmallButtonSize),
                ) {
                    Icon(
                        imageVector = CheckVector,
                        contentDescription = stringResource(R.string.lock_bearing),
                    )
                }
            }
        }
    }
}

private val BearingDigitsTransformation = InputTransformation {
    val digits = asCharSequence().filter(Char::isDigit).take(3)
    if (digits.toString() != asCharSequence().toString()) {
        replace(0, length, digits)
    }
}

@Composable
private fun BearingManualInput(
    textFieldState: TextFieldState,
    hasLockedTarget: Boolean,
    onConfirm: (Int) -> Unit,
    onClear: () -> Unit,
    onUseWheel: () -> Unit,
) {
    val currentText = textFieldState.text.toString()
    val parsedValue = parseBearing(currentText)
    val focusRequester = remember { FocusRequester() }
    val inspectionMode = LocalInspectionMode.current
    if (!inspectionMode) {
        LaunchedEffect(Unit) {
            focusRequester.requestFocus()
        }
    }
    WatchList {
        item { Header(R.string.bearing_lock) }
        item { ListText(stringResource(R.string.bearing_prompt)) }
        item {
            val fieldLabel = stringResource(R.string.bearing_field)
            val placeholder = stringResource(R.string.bearing_placeholder)
            val scheme = MaterialTheme.colorScheme
            BasicTextField(
                state = textFieldState,
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .background(scheme.surfaceContainer, CircleShape)
                    .semantics { contentDescription = fieldLabel }
                    .heightIn(min = 48.dp)
                    .padding(vertical = 8.dp, horizontal = 20.dp),
                inputTransformation = BearingDigitsTransformation,
                textStyle = MaterialTheme.typography.numeralExtraSmall.copy(
                    color = scheme.onSurface,
                    textAlign = TextAlign.Center,
                ),
                lineLimits = TextFieldLineLimits.SingleLine,
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                onKeyboardAction = {
                    parseBearing(textFieldState.text.toString())?.let(onConfirm)
                },
                decorator = { innerField ->
                    Box(contentAlignment = Alignment.Center) {
                        if (textFieldState.text.isEmpty()) {
                            Text(
                                text = placeholder,
                                color = scheme.onSurfaceVariant,
                                style = MaterialTheme.typography.numeralExtraSmall,
                                textAlign = TextAlign.Center,
                            )
                        }
                        innerField()
                    }
                },
            )
        }
        if (currentText.isNotEmpty() && parsedValue == null) {
            item {
                ListText(
                    text = stringResource(R.string.bearing_invalid),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
        item {
            WatchAction(
                label = R.string.lock_bearing,
                onClick = { parsedValue?.let(onConfirm) },
                enabled = parsedValue != null,
            )
        }
        item {
            WatchAction(
                label = R.string.use_wheel_picker,
                onClick = onUseWheel,
            )
        }
        if (hasLockedTarget) {
            item {
                WatchAction(
                    label = R.string.clear_bearing,
                    onClick = onClear,
                )
            }
        }
    }
}

private val EditVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "Edit",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.White)) {
            moveTo(3f, 17.25f)
            verticalLineTo(21f)
            horizontalLineToRelative(3.75f)
            lineTo(17.81f, 9.94f)
            lineToRelative(-3.75f, -3.75f)
            lineTo(3f, 17.25f)
            close()
            moveTo(20.71f, 7.04f)
            curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
            lineToRelative(-2.34f, -2.34f)
            curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
            lineToRelative(-1.83f, 1.83f)
            lineToRelative(3.75f, 3.75f)
            lineToRelative(1.83f, -1.83f)
            close()
        }
    }.build()
}

private val CheckVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "Check",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.White)) {
            moveTo(9f, 16.17f)
            lineTo(4.83f, 12f)
            lineTo(3.41f, 13.41f)
            lineTo(9f, 19f)
            lineTo(21f, 7f)
            lineTo(19.59f, 5.59f)
            close()
        }
    }.build()
}

private val CloseVector: ImageVector by lazy {
    ImageVector.Builder(
        name = "Close",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        path(fill = SolidColor(Color.White)) {
            moveTo(19f, 6.41f)
            lineTo(17.59f, 5f)
            lineTo(12f, 10.59f)
            lineTo(6.41f, 5f)
            lineTo(5f, 6.41f)
            lineTo(10.59f, 12f)
            lineTo(5f, 17.59f)
            lineTo(6.41f, 19f)
            lineTo(12f, 13.41f)
            lineTo(17.59f, 19f)
            lineTo(19f, 17.59f)
            lineTo(13.41f, 12f)
            close()
        }
    }.build()
}

@Composable
internal fun CalibrationScreen(available: Boolean, accuracy: Int?, fieldStrength: Float?) {
    WatchList {
        item { Header(R.string.calibrate) }
        if (available) {
            item {
                SensorCard(
                    title = R.string.sensor_accuracy,
                    value = stringResource(
                        when (accuracy) {
                            SensorManager.SENSOR_STATUS_ACCURACY_HIGH -> R.string.accuracy_high
                            SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM -> R.string.accuracy_medium
                            SensorManager.SENSOR_STATUS_ACCURACY_LOW -> R.string.low_accuracy
                            SensorManager.SENSOR_STATUS_UNRELIABLE -> R.string.accuracy_unreliable
                            else -> R.string.waiting_sensor
                        },
                    ),
                    detail = fieldStrength?.let {
                        stringResource(R.string.field_value, it)
                    },
                )
            }
            item {
                ListText(
                    text = stringResource(R.string.calibration_instructions),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        } else {
            item {
                SensorCard(
                    title = R.string.sensor_accuracy,
                    value = stringResource(R.string.compass_unavailable),
                )
            }
        }
    }
}

@Composable
internal fun SettingsScreen(
    preferences: CompassPreferences,
    locationGranted: Boolean,
    locationSettingsRequired: Boolean,
    onLocationPermission: () -> Unit,
    onChange: (CompassPreferences) -> Unit,
    onPressureUnit: () -> Unit,
    onCoordinateFormat: () -> Unit,
    onCards: () -> Unit,
    onComplications: () -> Unit,
) {
    WatchList {
        item { Header(R.string.settings) }
        item {
            WatchAction(label = R.string.cards, onClick = onCards)
        }
        item {
            WatchAction(label = R.string.complications, onClick = onComplications)
        }
        item {
            WatchSwitch(R.string.show_time, preferences.showTime) {
                onChange(preferences.copy(showTime = it))
            }
        }
        item {
            WatchSwitch(
                label = R.string.imperial_units,
                checked = preferences.imperial,
                detail = stringResource(
                    if (preferences.imperial) R.string.imperial_detail else R.string.metric_detail,
                ),
            ) {
                onChange(preferences.copy(imperial = it))
            }
        }
        item {
            WatchSwitch(
                label = R.string.magnetic_north,
                checked = preferences.magneticNorth,
                detail = stringResource(
                    if (preferences.magneticNorth) R.string.true_north_uses_location else R.string.true_north,
                ),
            ) {
                onChange(preferences.copy(magneticNorth = it))
            }
        }
        if (preferences.needsLocationPrompt && !locationGranted) {
            item { LocationPermissionAction(locationSettingsRequired, onLocationPermission) }
        }
        item {
            WatchAction(
                label = R.string.pressure_unit,
                onClick = onPressureUnit,
                detail = stringResource(preferences.pressureUnit.label),
            )
        }
        item {
            WatchAction(
                label = R.string.coordinate_format,
                onClick = onCoordinateFormat,
                detail = stringResource(preferences.coordinateFormat.label),
            )
        }
    }
}

@Composable
internal fun CardsSettingsScreen(preferences: CompassPreferences, onChange: (CompassPreferences) -> Unit) {
    WatchList {
        item { Header(R.string.cards) }
        item {
            WatchSwitch(R.string.barometer, preferences.showBarometer) {
                onChange(preferences.copy(showBarometer = it))
            }
        }
        item {
            WatchSwitch(R.string.altimeter, preferences.showAltimeter) {
                onChange(preferences.copy(showAltimeter = it))
            }
        }
        item {
            WatchSwitch(R.string.coordinates, preferences.showCoordinates) {
                onChange(preferences.copy(showCoordinates = it))
            }
        }
        item {
            WatchSwitch(R.string.inclinometer, preferences.showInclinometer) {
                onChange(preferences.copy(showInclinometer = it))
            }
        }
        item {
            WatchSwitch(R.string.declination, preferences.showDeclination) {
                onChange(preferences.copy(showDeclination = it))
            }
        }
    }
}

@Composable
internal fun ComplicationsSettingsScreen(preferences: CompassPreferences, onChoose: (BorderSlot) -> Unit) {
    WatchList {
        item { Header(R.string.complications) }
        for (slot in BorderSlot.entries) {
            item(key = slot.name) {
                WatchAction(
                    label = slot.label,
                    onClick = { onChoose(slot) },
                    detail = stringResource(preferences.complicationAt(slot).label),
                )
            }
        }
    }
}

@Composable
private fun TransformingLazyColumnItemScope.LocationPermissionAction(
    settingsRequired: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    WatchAction(
        label = if (settingsRequired) R.string.location_app_settings else R.string.allow_location,
        onClick = onClick,
        modifier = modifier,
        detail = stringResource(R.string.location_permission_detail),
    )
}

@Composable
internal fun <T> ChoiceScreen(
    @StringRes title: Int,
    options: List<T>,
    selected: T,
    label: @Composable (T) -> String,
    detail: (@Composable (T) -> String?)? = null,
    onSelect: (T) -> Unit,
) {
    WatchList {
        item { Header(title) }
        options.forEach { option ->
            item {
                val spec = rememberTransformationSpec()
                val secondaryLabel = detail?.invoke(option)
                RadioButton(
                    selected = selected == option,
                    onSelect = { onSelect(option) },
                    label = { Text(label(option)) },
                    secondaryLabel = secondaryLabel?.let { { Text(it) } },
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .minimumVerticalContentPadding(
                            ButtonDefaults.minimumVerticalListContentPadding,
                        ),
                    transformation = SurfaceTransformation(spec),
                )
            }
        }
    }
}

@Composable
private fun WatchList(
    state: TransformingLazyColumnState = rememberTransformingLazyColumnState(),
    verticalSpacing: Dp = 4.dp,
    content: TransformingLazyColumnScope.() -> Unit,
) {
    val showIndicator = !LocalScrollCaptureInProgress.current
    ScreenScaffold(
        scrollState = state,
        scrollIndicator = { if (showIndicator) ScrollIndicator(state) },
    ) { contentPadding ->
        TransformingLazyColumn(
            state = state,
            modifier = Modifier.fillMaxSize(),
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(verticalSpacing),
            content = content,
        )
    }
}

/**
 * Body text as a list item. Plain text is not a Material surface, so it carries the scroll
 * transform itself rather than through a `transformation` parameter.
 */
@Composable
private fun TransformingLazyColumnItemScope.ListText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    val spec = rememberTransformationSpec()
    val transformation = SurfaceTransformation(spec)
    Text(
        text = text,
        modifier = modifier
            .fillMaxWidth()
            .transformedHeight(this, spec)
            .graphicsLayer {
                with(transformation) {
                    applyContentTransformation()
                    applyContainerTransformation()
                }
            }
            .minimumVerticalContentPadding(
                TextDefaults.minimumTopListContentPadding,
                TextDefaults.minimumBottomListContentPadding,
            ),
        color = color,
        textAlign = TextAlign.Center,
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun TransformingLazyColumnItemScope.Header(@StringRes title: Int) {
    val spec = rememberTransformationSpec()
    ListHeader(
        modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, spec)
            .minimumVerticalContentPadding(ListHeaderDefaults.minimumTopListContentPadding),
        transformation = SurfaceTransformation(spec),
    ) { Text(stringResource(title)) }
}

@Composable
private fun TransformingLazyColumnItemScope.WatchAction(
    @StringRes label: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    detail: String? = null,
    enabled: Boolean = true,
) {
    val spec = rememberTransformationSpec()
    Button(
        onClick = onClick,
        enabled = enabled,
        label = { Text(stringResource(label)) },
        secondaryLabel = detail?.let { { Text(it) } },
        modifier = modifier
            .fillMaxWidth()
            .transformedHeight(this, spec)
            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
        transformation = SurfaceTransformation(spec),
    )
}

@Composable
private fun TransformingLazyColumnItemScope.WatchSwitch(
    @StringRes label: Int,
    checked: Boolean,
    detail: String? = null,
    onCheckedChange: (Boolean) -> Unit,
) {
    val spec = rememberTransformationSpec()
    SwitchButton(
        checked = checked,
        onCheckedChange = onCheckedChange,
        label = { Text(stringResource(label)) },
        secondaryLabel = detail?.let { { Text(it) } },
        modifier = Modifier
            .fillMaxWidth()
            .transformedHeight(this, spec)
            .minimumVerticalContentPadding(ButtonDefaults.minimumVerticalListContentPadding),
        transformation = SurfaceTransformation(spec),
    )
}

@Composable
private fun TransformingLazyColumnItemScope.SensorCard(
    @StringRes title: Int,
    value: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val spec = rememberTransformationSpec()
    val cardModifier = modifier
        .fillMaxWidth()
        .transformedHeight(this, spec)
        .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding)
    val cardTitle: @Composable RowScope.() -> Unit = {
        Text(
            text = stringResource(title),
            color = MaterialTheme.colorScheme.primary,
            style = MaterialTheme.typography.labelSmall,
        )
    }
    val cardSubtitle: (@Composable ColumnScope.() -> Unit)? = detail?.let { { Text(it) } }
    val cardContent: @Composable () -> Unit = {
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
    // Material3 splits these into separate clickable and non-clickable overloads, so a card only
    // takes a tap target when it actually has something to do.
    if (onClick == null) {
        TitleCard(
            title = cardTitle,
            modifier = cardModifier,
            subtitle = cardSubtitle,
            transformation = SurfaceTransformation(spec),
            content = cardContent,
        )
    } else {
        TitleCard(
            onClick = onClick,
            title = cardTitle,
            modifier = cardModifier,
            subtitle = cardSubtitle,
            transformation = SurfaceTransformation(spec),
            content = cardContent,
        )
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun CompassScreenPreview() {
    CompassPlusTheme {
        CompassScreen(
            state = CompassUiState(
                preferences = CompassPreferences(
                    borderComplications = mapOf(
                        BorderSlot.UPPER_LEFT to DialComplication.DECLINATION,
                        BorderSlot.UPPER_RIGHT to DialComplication.INCLINOMETER,
                        BorderSlot.LOWER_LEFT to DialComplication.PRESSURE,
                        BorderSlot.LOWER_RIGHT to DialComplication.COMBINED_ALTITUDE,
                    ),
                ),
                headingProvider = { 42f },
                trueNorth = true,
                compassAvailable = true,
                accuracy = SensorManager.SENSOR_STATUS_ACCURACY_HIGH,
                pressure = 1013.25f,
                barometerAvailable = true,
                locationStatus = LocationStatus.AVAILABLE,
                fix = LocationSnapshot(
                    latitude = 37.4220,
                    longitude = -122.0841,
                    timeMillis = 0L,
                    elapsedRealtimeNanos = 0L,
                    accuracyMeters = 5f,
                    mslAltitudeMeters = 43.3,
                ),
                gpsAltitudeMeters = 43.3,
                declination = 12.856f,
                inclinationProvider = { Inclination(pitch = -8.56f, roll = 15.72f) },
                target = 90,
                locationSettingsRequired = false,
            ),
        )
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun BearingScreenPreview() {
    CompassPlusTheme {
        BearingScreen(
            initialBearing = 0,
            hasLockedTarget = true,
            onSet = {},
        )
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun BearingManualScreenPreview() {
    CompassPlusTheme {
        BearingScreen(
            initialBearing = 128,
            hasLockedTarget = true,
            initialManualEntry = true,
            onSet = {},
        )
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun CalibrationScreenPreview() {
    CompassPlusTheme {
        CalibrationScreen(
            available = true,
            accuracy = SensorManager.SENSOR_STATUS_ACCURACY_LOW,
            fieldStrength = 48.2f,
        )
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun SettingsScreenPreview() {
    CompassPlusTheme {
        SettingsScreen(
            preferences = CompassPreferences(),
            locationGranted = true,
            locationSettingsRequired = false,
            onLocationPermission = {},
            onChange = {},
            onPressureUnit = {},
            onCoordinateFormat = {},
            onCards = {},
            onComplications = {},
        )
    }
}

@WearPreviewDevices
@WearPreviewFontScales
@Composable
private fun ChoiceScreenPreview() {
    CompassPlusTheme {
        ChoiceScreen(
            title = R.string.pressure_unit,
            options = PressureUnit.entries,
            selected = PressureUnit.INHG,
            label = { stringResource(it.label) },
            onSelect = {},
        )
    }
}

@WearPreviewDevices
@Composable
private fun CompassAmbientScreenPreview() {
    CompassPlusTheme {
        CompassAmbientScreen(ambientModeManager = null)
    }
}
