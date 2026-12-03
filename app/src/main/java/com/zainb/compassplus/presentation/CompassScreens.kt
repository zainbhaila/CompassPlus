package com.zainb.compassplus.presentation

import android.hardware.SensorManager
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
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
import com.zainb.compassplus.data.CompassPreferences
import com.zainb.compassplus.data.CoordinateFormat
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
import kotlin.math.abs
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
)

internal data class CompassActions(
    val onLocationPermission: () -> Unit = {},
    val onLocationSettings: () -> Unit = {},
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
    val elevationUnit = stringResource(if (preferences.imperial) R.string.unit_ft else R.string.unit_m)
    val pressureText = if (preferences.showBarometer) state.pressure?.let { hpa ->
        val unit = preferences.pressureUnit
        stringResource(
            R.string.measurement,
            stringResource(unit.valueFormat, hpa * unit.factor),
            stringResource(unit.label),
        )
    } else {
        null
    }
    val barometricAltitudeMeters = if (preferences.showBarometer) state.pressure?.let { hpa ->
        SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, hpa).toDouble()
    } else {
        null
    }
    val barometricAltitudeText = barometricAltitudeMeters?.let { meters ->
        stringResource(
            R.string.measurement,
            metersToUnits(meters, preferences.imperial).toString(),
            elevationUnit,
        )
    }
    val gpsAltitudeMeters = if (preferences.showBarometer) state.gpsAltitudeMeters else null
    val gpsAltitudeText = gpsAltitudeMeters?.let { meters ->
        stringResource(
            R.string.measurement,
            metersToUnits(meters, preferences.imperial).toString(),
            elevationUnit,
        )
    }
    val primaryAltitudeText = gpsAltitudeText ?: barometricAltitudeText

    val borderCoordinates = if (preferences.showDialReadings && preferences.showCoordinates && fix != null) {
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
                CompassFace(
                    headingProvider = state.headingProvider,
                    target = state.target,
                    canCompare = preferences.magneticNorth || state.trueNorth,
                    compassAvailable = state.compassAvailable,
                    modifier = Modifier.size(viewportWidth, viewportHeight),
                    showTime = preferences.showTime,
                    coordinates = borderCoordinates,
                    pressure = pressureText.takeIf { preferences.showDialReadings },
                    altitude = primaryAltitudeText.takeIf { preferences.showDialReadings },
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
                    SensorCard(
                        title = R.string.barometer,
                        value = pressureText ?: stringResource(
                            if (state.barometerAvailable) R.string.waiting_pressure
                            else R.string.barometer_unavailable,
                        ),
                        modifier = itemHorizontalPadding,
                        detail = barometricAltitudeText?.let {
                            stringResource(R.string.converted_altitude_detail, it)
                        },
                    )
                }
                if (state.barometerAvailable || gpsAltitudeText != null) {
                    item(key = "altitude", contentType = "card") {
                        SensorCard(
                            title = R.string.altimeter,
                            value = primaryAltitudeText ?: stringResource(R.string.waiting_pressure),
                            modifier = itemHorizontalPadding,
                            detail = when {
                                gpsAltitudeText != null -> stringResource(R.string.altitude_source_gps)
                                barometricAltitudeText != null ->
                                    stringResource(R.string.altitude_source_barometer)
                                else -> null
                            },
                        )
                    }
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
                    fix == null -> item(key = "location_wait", contentType = "card") {
                        SensorCard(
                            title = if (preferences.showCoordinates) {
                                R.string.coordinates
                            } else {
                                R.string.true_north
                            },
                            value = stringResource(
                                if (state.locationStatus == LocationStatus.UNAVAILABLE) {
                                    R.string.location_unavailable
                                } else {
                                    R.string.waiting_location
                                },
                            ),
                            modifier = itemHorizontalPadding,
                        )
                    }
                }
            }
        }
    }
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
                metersToUnits(accuracy.toDouble(), imperial),
                accuracyUnit,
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
        CoordinateFormat.DD ->
            stringResource(R.string.coordinates_dd, abs(latitude), ns, abs(longitude), ew)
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
                    utm.easting,
                    cardinals.east,
                    utm.northing,
                    cardinals.north,
                )
            }
        }
    }
}

@Composable
private fun dmsReading(value: Double, hemisphere: String): String {
    val dms = toDms(value)
    return stringResource(R.string.coordinate_dms, dms.degrees, dms.minutes, dms.seconds, hemisphere)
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
) {
    WatchList {
        item { Header(R.string.settings) }
        item {
            WatchSwitch(R.string.show_barometer, preferences.showBarometer) {
                onChange(preferences.copy(showBarometer = it))
            }
        }
        item {
            WatchSwitch(R.string.show_coordinates, preferences.showCoordinates) {
                onChange(preferences.copy(showCoordinates = it))
            }
        }
        item {
            WatchSwitch(R.string.show_time, preferences.showTime) {
                onChange(preferences.copy(showTime = it))
            }
        }
        item {
            WatchSwitch(
                label = R.string.show_dial_readings,
                checked = preferences.showDialReadings,
                detail = stringResource(R.string.show_dial_readings_detail),
            ) {
                onChange(preferences.copy(showDialReadings = it))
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
    detail: (@Composable (T) -> String)? = null,
    onSelect: (T) -> Unit,
) {
    WatchList {
        item { Header(title) }
        options.forEach { option ->
            item {
                val spec = rememberTransformationSpec()
                RadioButton(
                    selected = selected == option,
                    onSelect = { onSelect(option) },
                    label = { Text(label(option)) },
                    secondaryLabel = detail?.let { { Text(it(option)) } },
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
) {
    val spec = rememberTransformationSpec()
    TitleCard(
        title = {
            Text(
                text = stringResource(title),
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.labelSmall,
            )
        },
        subtitle = detail?.let { { Text(it) } },
        modifier = modifier
            .fillMaxWidth()
            .transformedHeight(this, spec)
            .minimumVerticalContentPadding(CardDefaults.minimumVerticalListContentPadding),
        transformation = SurfaceTransformation(spec),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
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
                preferences = CompassPreferences(),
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
