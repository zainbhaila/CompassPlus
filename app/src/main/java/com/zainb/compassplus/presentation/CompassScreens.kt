package com.zainb.compassplus.presentation

import android.hardware.SensorManager
import android.location.Location
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalScrollCaptureInProgress
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnDefaults
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnItemScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnState
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.foundation.rotary.RotaryScrollableDefaults
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.ListHeaderDefaults
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.ScreenScaffoldDefaults
import androidx.wear.compose.material3.ScrollIndicator
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.TitleCard
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.zainb.compassplus.R
import kotlin.math.abs

@Composable
internal fun CompassScreen(
    listState: TransformingLazyColumnState,
    preferences: CompassPreferences,
    headingProvider: () -> Float?,
    trueNorth: Boolean,
    compassAvailable: Boolean,
    accuracy: Int?,
    pressure: Float?,
    barometerAvailable: Boolean,
    locationStatus: LocationStatus,
    fix: Location?,
    target: Int?,
    locationSettingsRequired: Boolean,
    onLocationPermission: () -> Unit,
    onLocationSettings: () -> Unit,
    onBearing: () -> Unit,
    onCalibrate: () -> Unit,
    onSettings: () -> Unit,
) {
    val elevationUnit = stringResource(if (preferences.imperial) R.string.unit_ft else R.string.unit_m)
    val pressureText = if (preferences.showBarometer) pressure?.let { hpa ->
        val unit = preferences.pressureUnit
        stringResource(
            R.string.measurement,
            stringResource(unit.valueFormat, hpa * unit.factor),
            stringResource(unit.label),
        )
    } else {
        null
    }
    val barometricAltitudeMeters = if (preferences.showBarometer) pressure?.let { hpa ->
        SensorManager.getAltitude(SensorManager.PRESSURE_STANDARD_ATMOSPHERE, hpa).toDouble()
    } else {
        null
    }
    val barometricAltitudeText = barometricAltitudeMeters?.let { meters ->
        stringResource(R.string.measurement, metersToUnits(meters, preferences.imperial).toString(), elevationUnit)
    }
    val gpsAltitudeMeters = if (preferences.showBarometer) fix?.altitudeMeters() else null
    val gpsAltitudeText = gpsAltitudeMeters?.let { meters ->
        stringResource(R.string.measurement, metersToUnits(meters, preferences.imperial).toString(), elevationUnit)
    }
    val primaryAltitudeText = gpsAltitudeText ?: barometricAltitudeText

    val borderCoordinates = if (preferences.showDialReadings && preferences.showCoordinates && fix != null) {
        remember(fix.latitude, fix.longitude, preferences.coordinateFormat) {
            formatBorderCoordinates(fix.latitude, fix.longitude, preferences.coordinateFormat)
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
            flingBehavior = TransformingLazyColumnDefaults.snapFlingBehavior(listState),
            rotaryScrollableBehavior = RotaryScrollableDefaults.snapBehavior(
                scrollableState = listState,
                snapSensitivity = 1.0f,
            ),
        ) {
            item(key = "face", contentType = "face") {
                CompassFace(
                    headingProvider = headingProvider,
                    target = target,
                    canCompare = preferences.magneticNorth || trueNorth,
                    compassAvailable = compassAvailable,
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
                    onClick = onBearing,
                    modifier = itemHorizontalPadding,
                    detail = target?.let { stringResource(R.string.target_bearing, it) },
                    enabled = compassAvailable,
                )
            }
            item(key = "calibrate", contentType = "action") {
                WatchAction(
                    label = R.string.calibrate,
                    onClick = onCalibrate,
                    modifier = itemHorizontalPadding,
                    detail = if (accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE ||
                        accuracy == SensorManager.SENSOR_STATUS_ACCURACY_LOW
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
                    onClick = onSettings,
                    modifier = itemHorizontalPadding,
                )
            }
            if (preferences.showBarometer) {
                item(key = "pressure", contentType = "card") {
                    SensorCard(
                        title = R.string.barometer,
                        value = pressureText ?: stringResource(
                            if (barometerAvailable) R.string.waiting_pressure
                            else R.string.barometer_unavailable,
                        ),
                        modifier = itemHorizontalPadding,
                        detail = barometricAltitudeText?.let {
                            stringResource(R.string.converted_altitude_detail, it)
                        },
                    )
                }
                if (barometerAvailable || gpsAltitudeText != null) {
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
                    locationStatus == LocationStatus.PERMISSION_REQUIRED ->
                        item(key = "location_perm", contentType = "action") {
                            LocationPermissionAction(
                                settingsRequired = locationSettingsRequired,
                                onClick = onLocationPermission,
                                modifier = itemHorizontalPadding,
                            )
                        }
                    locationStatus == LocationStatus.DISABLED ->
                        item(key = "location_disabled", contentType = "action") {
                            WatchAction(
                                label = R.string.enable_location,
                                onClick = onLocationSettings,
                                modifier = itemHorizontalPadding,
                            )
                        }
                    preferences.showCoordinates && fix != null ->
                        item(key = "location_coords", contentType = "card") {
                            CoordinatesCard(
                                fix = fix,
                                format = preferences.coordinateFormat,
                                imperial = preferences.imperial,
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
                                if (locationStatus == LocationStatus.UNAVAILABLE) {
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
private fun TransformingLazyColumnItemScope.CoordinatesCard(
    fix: Location,
    format: CoordinateFormat,
    imperial: Boolean,
    modifier: Modifier = Modifier,
) {
    val accuracyUnit = stringResource(if (imperial) R.string.unit_ft else R.string.unit_m)
    SensorCard(
        title = R.string.coordinates,
        value = coordinateReading(fix, format),
        modifier = modifier,
        detail = if (fix.hasAccuracy()) {
            stringResource(
                R.string.location_accuracy,
                metersToUnits(fix.accuracy.toDouble(), imperial),
                accuracyUnit,
            )
        } else {
            null
        },
    )
}

@Composable
private fun coordinateReading(fix: Location, format: CoordinateFormat): String {
    val latitude = fix.latitude
    val longitude = fix.longitude
    val ns = stringResource(if (latitude < 0) R.string.cardinal_south else R.string.cardinal_north)
    val ew = stringResource(if (longitude < 0) R.string.cardinal_west else R.string.cardinal_east)
    return when (format) {
        CoordinateFormat.DD ->
            stringResource(R.string.coordinates_dd, abs(latitude), ns, abs(longitude), ew)
        CoordinateFormat.DMS -> stringResource(
            R.string.coordinate_pair,
            dmsReading(latitude, if (latitude < 0) R.string.cardinal_south else R.string.cardinal_north),
            dmsReading(longitude, if (longitude < 0) R.string.cardinal_west else R.string.cardinal_east),
        )
        CoordinateFormat.UTM -> {
            val utm = remember(latitude, longitude) { toUtm(latitude, longitude) }
            if (utm == null) {
                stringResource(R.string.utm_unavailable)
            } else {
                stringResource(
                    R.string.coordinates_utm,
                    utm.zone,
                    stringResource(if (utm.north) R.string.cardinal_north else R.string.cardinal_south),
                    utm.easting,
                    utm.northing,
                )
            }
        }
    }
}

@Composable
private fun dmsReading(value: Double, @StringRes hemisphere: Int): String {
    val dms = toDms(value)
    return stringResource(
        R.string.coordinate_dms, dms.degrees, dms.minutes, dms.seconds, stringResource(hemisphere),
    )
}

@Composable
internal fun BearingScreen(currentTarget: Int?, onSet: (Int?) -> Unit) {
    var entry by rememberSaveable { mutableStateOf(currentTarget?.toString().orEmpty()) }
    val value = parseBearing(entry)
    WatchList {
        item { Header(R.string.bearing_lock) }
        item {
            Text(
                text = stringResource(R.string.bearing_prompt),
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        item {
            val fieldLabel = stringResource(R.string.bearing_field)
            val placeholder = stringResource(R.string.bearing_placeholder)
            val scheme = MaterialTheme.colorScheme
            BasicTextField(
                value = entry,
                onValueChange = { next ->
                    entry = next.filter { it.isDigit() }.take(3)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .background(scheme.surfaceContainer, CircleShape)
                    .semantics { contentDescription = fieldLabel }
                    .heightIn(min = 48.dp)
                    .padding(vertical = 8.dp, horizontal = 20.dp),
                textStyle = MaterialTheme.typography.numeralExtraSmall.copy(
                    color = scheme.onSurface,
                    textAlign = TextAlign.Center,
                ),
                singleLine = true,
                cursorBrush = SolidColor(scheme.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(onDone = { value?.let(onSet) }),
                decorationBox = { innerField ->
                    Box(contentAlignment = Alignment.Center) {
                        if (entry.isEmpty()) {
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
        if (entry.isNotEmpty() && value == null) {
            item {
                Text(
                    text = stringResource(R.string.bearing_invalid),
                    modifier = Modifier.fillMaxWidth(),
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        item { WatchAction(R.string.lock_bearing, { value?.let(onSet) }, enabled = value != null) }
        if (currentTarget != null) {
            item { WatchAction(R.string.clear_bearing, { onSet(null) }) }
        }
    }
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
                Text(
                    text = stringResource(R.string.calibration_instructions),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.bodySmall,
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
                    modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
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
            flingBehavior = TransformingLazyColumnDefaults.snapFlingBehavior(state),
            rotaryScrollableBehavior = RotaryScrollableDefaults.snapBehavior(
                scrollableState = state,
                snapSensitivity = RotaryScrollableDefaults.HighSnapSensitivity,
            ),
            content = content,
        )
    }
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
        modifier = Modifier.fillMaxWidth().transformedHeight(this, spec),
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
            .transformedHeight(this, spec),
        transformation = SurfaceTransformation(spec),
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}
