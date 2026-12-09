package com.zainb.compassplus.presentation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.foundation.AmbientMode
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import com.zainb.compassplus.R
import com.zainb.compassplus.data.BorderSlot
import com.zainb.compassplus.data.CompassPreferences
import com.zainb.compassplus.data.CoordinateFormat
import com.zainb.compassplus.data.DialComplication
import com.zainb.compassplus.data.PressureUnit
import com.zainb.compassplus.location.ForegroundLocation
import com.zainb.compassplus.location.LocationStatus
import com.zainb.compassplus.math.defaultBearingSelection
import com.zainb.compassplus.math.normalizeBearing
import com.zainb.compassplus.sensors.CompassSensors
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable private data object CompassRoute : NavKey
@Serializable private data object SettingsRoute : NavKey
@Serializable private data object CardsRoute : NavKey
@Serializable private data object ComplicationsRoute : NavKey
@Serializable private data class ComplicationChoiceRoute(val slot: BorderSlot) : NavKey
@Serializable private data object CalibrationRoute : NavKey
@Serializable private data class BearingRoute(val initialBearing: Int) : NavKey
@Serializable private data object PressureUnitRoute : NavKey
@Serializable private data object CoordinateFormatRoute : NavKey

@Composable
internal fun CompassApp(
    sensors: CompassSensors,
    location: ForegroundLocation,
    preferences: CompassPreferences,
    locationGranted: Boolean,
    locationSettingsRequired: Boolean,
    showLocationRationale: Boolean,
    onDismissLocationRationale: () -> Unit,
    onConfirmLocationRationale: () -> Unit,
    onRequestLocationPermission: () -> Unit,
    onOpenLocationSettings: () -> Unit,
    onPreferencesChange: (CompassPreferences) -> Unit,
) {
    val ambientModeManager = LocalAmbientModeManager.current
    val isAmbient = ambientModeManager?.currentAmbientMode is AmbientMode.Ambient

    val backStack = rememberNavBackStack(CompassRoute)
    val route = backStack.last()
    val showCompass = route == CompassRoute
    val calibrating = route == CalibrationRoute
    val readCompass = (showCompass || calibrating) && !isAmbient
    val readPressure = showCompass && preferences.usesPressure && !isAmbient
    val readInclination = showCompass && preferences.usesInclinometer && !isAmbient
    val readLocation = showCompass && preferences.usesLocationWhenGranted && locationGranted && !isAmbient
    val highAccuracyLocation = preferences.needsContinuousLocation
    val compassListState = rememberTransformingLazyColumnState()
    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var target by rememberSaveable { mutableStateOf<Int?>(null) }

    LifecycleResumeEffect(
        readCompass,
        readPressure,
        calibrating,
        readInclination,
        lifecycleOwner = lifecycleOwner,
    ) {
        if (readCompass) {
            sensors.start(
                readPressure = readPressure,
                calibrating = calibrating,
                readInclination = readInclination,
            )
        }
        onPauseOrDispose { sensors.stop() }
    }
    LifecycleResumeEffect(readLocation, highAccuracyLocation, lifecycleOwner = lifecycleOwner) {
        if (readLocation) location.start(highAccuracy = highAccuracyLocation)
        onPauseOrDispose { location.stop() }
    }

    if (isAmbient) {
        AppScaffold(timeText = {}) {
            CompassAmbientScreen(ambientModeManager = ambientModeManager)
        }
        return
    }

    AppScaffold(timeText = {}) {
        NavDisplay(
            backStack = backStack,
            sceneStrategies = listOf(rememberSwipeDismissableSceneStrategy()),
            entryProvider = entryProvider {
                entry<CompassRoute>(metadata = WearNavTransitions) {
                    val fix = location.fix
                    val gpsAltitudeMeters = location.altitudeMeters
                    val declination = remember(fix, gpsAltitudeMeters, preferences.usesDeclination) {
                        if (preferences.usesDeclination) fix?.declination(gpsAltitudeMeters) else null
                    }
                    val headingCorrection = if (preferences.magneticNorth) null else declination
                    val headingProvider = remember(sensors, headingCorrection) {
                        {
                            sensors.heading?.let {
                                normalizeBearing(it + (headingCorrection ?: 0f))
                            }
                        }
                    }
                    val state = CompassUiState(
                        preferences = preferences,
                        headingProvider = headingProvider,
                        trueNorth = headingCorrection != null,
                        compassAvailable = sensors.compassAvailable,
                        accuracy = sensors.accuracy,
                        pressure = sensors.pressure,
                        barometerAvailable = sensors.barometerAvailable,
                        locationStatus = if (locationGranted) {
                            location.status
                        } else {
                            LocationStatus.PERMISSION_REQUIRED
                        },
                        fix = fix,
                        gpsAltitudeMeters = gpsAltitudeMeters,
                        target = target,
                        locationSettingsRequired = locationSettingsRequired,
                        declination = declination,
                        inclinationProvider = remember(sensors) { { sensors.inclination } },
                    )
                    val actions = remember(
                        headingProvider,
                        target,
                        onRequestLocationPermission,
                        onOpenLocationSettings,
                        location,
                        highAccuracyLocation,
                    ) {
                        CompassActions(
                            onLocationPermission = onRequestLocationPermission,
                            onLocationSettings = onOpenLocationSettings,
                            onRefreshLocation = {
                                location.refresh(highAccuracy = highAccuracyLocation)
                            },
                            onBearing = {
                                val initial = defaultBearingSelection(target, headingProvider())
                                backStack.add(BearingRoute(initial))
                            },
                            onCalibrate = { backStack.add(CalibrationRoute) },
                            onSettings = { backStack.add(SettingsRoute) },
                        )
                    }
                    CompassScreen(
                        state = state,
                        listState = compassListState,
                        actions = actions,
                    )
                }
                entry<BearingRoute>(metadata = WearNavTransitions) { key ->
                    BearingScreen(
                        initialBearing = key.initialBearing,
                        hasLockedTarget = target != null,
                    ) { selected ->
                        target = selected
                        backStack.removeLastOrNull()
                        scope.launch { compassListState.scrollToItem(0) }
                    }
                }
                entry<CalibrationRoute>(metadata = WearNavTransitions) {
                    CalibrationScreen(
                        available = sensors.compassAvailable,
                        accuracy = sensors.accuracy,
                        fieldStrength = sensors.fieldStrength,
                    )
                }
                entry<SettingsRoute>(metadata = WearNavTransitions) {
                    SettingsScreen(
                        preferences = preferences,
                        locationGranted = locationGranted,
                        locationSettingsRequired = locationSettingsRequired,
                        onLocationPermission = onRequestLocationPermission,
                        onChange = {
                            if (it.magneticNorth != preferences.magneticNorth) target = null
                            onPreferencesChange(it)
                        },
                        onPressureUnit = { backStack.add(PressureUnitRoute) },
                        onCoordinateFormat = { backStack.add(CoordinateFormatRoute) },
                        onCards = { backStack.add(CardsRoute) },
                        onComplications = { backStack.add(ComplicationsRoute) },
                    )
                }
                entry<CardsRoute>(metadata = WearNavTransitions) {
                    CardsSettingsScreen(preferences, onPreferencesChange)
                }
                entry<ComplicationsRoute>(metadata = WearNavTransitions) {
                    ComplicationsSettingsScreen(preferences) { slot ->
                        backStack.add(ComplicationChoiceRoute(slot))
                    }
                }
                entry<ComplicationChoiceRoute>(metadata = WearNavTransitions) { key ->
                    ChoiceScreen(
                        title = key.slot.label,
                        options = DialComplication.entries,
                        selected = preferences.complicationAt(key.slot),
                        label = { stringResource(it.label) },
                        detail = { option ->
                            when (option) {
                                DialComplication.COMBINED_ALTITUDE -> stringResource(R.string.altitude_combined_detail)
                                DialComplication.GPS_ALTITUDE -> stringResource(R.string.altitude_gps_only_detail)
                                DialComplication.BAROMETRIC_ALTITUDE -> stringResource(R.string.altitude_barometer_only_detail)
                                else -> null
                            }
                        },
                    ) {
                        onPreferencesChange(
                            preferences.copy(borderComplications = preferences.borderComplications + (key.slot to it)),
                        )
                        backStack.removeLastOrNull()
                    }
                }
                entry<PressureUnitRoute>(metadata = WearNavTransitions) {
                    ChoiceScreen(
                        title = R.string.pressure_unit,
                        options = PressureUnit.entries,
                        selected = preferences.pressureUnit,
                        label = { stringResource(it.label) },
                    ) {
                        onPreferencesChange(preferences.copy(pressureUnit = it))
                        backStack.removeLastOrNull()
                    }
                }
                entry<CoordinateFormatRoute>(metadata = WearNavTransitions) {
                    ChoiceScreen(
                        title = R.string.coordinate_format,
                        options = CoordinateFormat.entries,
                        selected = preferences.coordinateFormat,
                        label = { stringResource(it.nameLabel) },
                        detail = { stringResource(it.label) },
                    ) {
                        onPreferencesChange(preferences.copy(coordinateFormat = it))
                        backStack.removeLastOrNull()
                    }
                }
            },
        )
    }

    AlertDialog(
        visible = showLocationRationale,
        onDismissRequest = onDismissLocationRationale,
        title = { Text(stringResource(R.string.location_permission_title)) },
        text = { Text(stringResource(R.string.location_rationale)) },
        confirmButton = {
            AlertDialogDefaults.ConfirmButton(onClick = onConfirmLocationRationale)
        },
        dismissButton = {
            AlertDialogDefaults.DismissButton(onClick = onDismissLocationRationale)
        },
    )
}
