package com.zainb.compassplus.presentation

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.Surface
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.AlertDialog
import androidx.wear.compose.material3.AlertDialogDefaults
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.material3.Text
import androidx.wear.compose.navigation3.rememberSwipeDismissableSceneStrategy
import com.zainb.compassplus.R
import com.zainb.compassplus.presentation.theme.CompassPlusTheme
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable private data object CompassRoute : NavKey
@Serializable private data object SettingsRoute : NavKey
@Serializable private data object CalibrationRoute : NavKey
@Serializable private data object BearingRoute : NavKey
@Serializable private data object PressureUnitRoute : NavKey
@Serializable private data object CoordinateFormatRoute : NavKey

class MainActivity : ComponentActivity() {
    private val storage by lazy { getSharedPreferences("compass", MODE_PRIVATE) }
    private val locationPermissions = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
    )
    private var locationGranted by mutableStateOf(false)
    private var showLocationRationale by mutableStateOf(false)
    private var locationSettingsRequired by mutableStateOf(false)
    private val locationRequest = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { updatePermissionState() }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        val sensors = CompassSensors(this) { display?.rotation ?: Surface.ROTATION_0 }
        val location = ForegroundLocation(this)
        setContent {
            var preferences by remember { mutableStateOf(CompassPreferences.load(storage)) }
            CompassPlusTheme {
                CompassApp(
                    sensors = sensors,
                    location = location,
                    preferences = preferences,
                    onPreferencesChange = {
                        preferences = it
                        it.save(storage)
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        updatePermissionState()
    }

    private fun shouldShowLocationRationale(): Boolean =
        shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_FINE_LOCATION) ||
            shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION)

    private fun updatePermissionState() {
        locationGranted = hasLocationPermission()
        locationSettingsRequired = !locationGranted &&
            storage.getBoolean("asked_for_location", false) &&
            !shouldShowLocationRationale()
    }

    private fun requestLocation() {
        updatePermissionState()
        when {
            locationGranted -> return
            locationSettingsRequired -> openSettings(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                    .setData(Uri.fromParts("package", packageName, null)),
            )
            shouldShowLocationRationale() -> showLocationRationale = true
            else -> launchLocationRequest()
        }
    }

    private fun launchLocationRequest() {
        storage.edit().putBoolean("asked_for_location", true).apply()
        locationRequest.launch(locationPermissions)
    }

    private fun openSettings(intent: Intent) {
        try {
            startActivity(intent)
        } catch (error: ActivityNotFoundException) {
            Log.w("MainActivity", "Settings screen unavailable: ${intent.action}", error)
            Toast.makeText(this, R.string.open_settings_failed, Toast.LENGTH_SHORT).show()
        }
    }

    @Composable
    private fun CompassApp(
        sensors: CompassSensors,
        location: ForegroundLocation,
        preferences: CompassPreferences,
        onPreferencesChange: (CompassPreferences) -> Unit,
    ) {
        val backStack = rememberNavBackStack(CompassRoute)
        val route = backStack.last()
        val showCompass = route == CompassRoute
        val calibrating = route == CalibrationRoute
        val readCompass = showCompass || calibrating
        val readPressure = showCompass && preferences.showBarometer
        val readLocation = showCompass && preferences.usesLocationWhenGranted && locationGranted
        val compassListState = rememberTransformingLazyColumnState()
        val scope = rememberCoroutineScope()
        var target by rememberSaveable { mutableStateOf<Int?>(null) }

        LifecycleResumeEffect(readCompass, readPressure, calibrating, lifecycleOwner = this) {
            if (readCompass) sensors.start(readPressure = readPressure, calibrating = calibrating)
            onPauseOrDispose { sensors.stop() }
        }
        LifecycleResumeEffect(readLocation, lifecycleOwner = this) {
            if (readLocation) location.start()
            onPauseOrDispose { location.stop() }
        }

        AppScaffold(timeText = {}) {
            NavDisplay(
                backStack = backStack,
                sceneStrategies = listOf(rememberSwipeDismissableSceneStrategy()),
                entryProvider = entryProvider {
                    entry<CompassRoute> {
                        val fix = location.fix
                        val declination = remember(fix, preferences.magneticNorth) {
                            if (preferences.magneticNorth) null else fix?.declination()
                        }
                        val headingProvider = remember(sensors, declination) {
                            {
                                sensors.heading?.let {
                                    normalizeBearing(it + (declination ?: 0f))
                                }
                            }
                        }
                        CompassScreen(
                            listState = compassListState,
                            preferences = preferences,
                            headingProvider = headingProvider,
                            trueNorth = declination != null,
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
                            target = target,
                            locationSettingsRequired = locationSettingsRequired,
                            onLocationPermission = ::requestLocation,
                            onLocationSettings = {
                                openSettings(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                            },
                            onBearing = { backStack.add(BearingRoute) },
                            onCalibrate = { backStack.add(CalibrationRoute) },
                            onSettings = { backStack.add(SettingsRoute) },
                        )
                    }
                    entry<BearingRoute> {
                        BearingScreen(target) {
                            target = it
                            backStack.removeLastOrNull()
                            scope.launch { compassListState.scrollToItem(0) }
                        }
                    }
                    entry<CalibrationRoute> {
                        CalibrationScreen(
                            available = sensors.compassAvailable,
                            accuracy = sensors.accuracy,
                            fieldStrength = sensors.fieldStrength,
                        )
                    }
                    entry<SettingsRoute> {
                        SettingsScreen(
                            preferences = preferences,
                            locationGranted = locationGranted,
                            locationSettingsRequired = locationSettingsRequired,
                            onLocationPermission = ::requestLocation,
                            onChange = {
                                if (it.magneticNorth != preferences.magneticNorth) target = null
                                onPreferencesChange(it)
                            },
                            onPressureUnit = { backStack.add(PressureUnitRoute) },
                            onCoordinateFormat = { backStack.add(CoordinateFormatRoute) },
                        )
                    }
                    entry<PressureUnitRoute> {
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
                    entry<CoordinateFormatRoute> {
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
            onDismissRequest = { showLocationRationale = false },
            title = { Text(stringResource(R.string.location_permission_title)) },
            text = { Text(stringResource(R.string.location_rationale)) },
            confirmButton = {
                AlertDialogDefaults.ConfirmButton(onClick = {
                    showLocationRationale = false
                    launchLocationRequest()
                })
            },
            dismissButton = {
                AlertDialogDefaults.DismissButton(onClick = { showLocationRationale = false })
            },
        )
    }
}
