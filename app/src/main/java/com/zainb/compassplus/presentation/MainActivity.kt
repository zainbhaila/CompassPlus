package com.zainb.compassplus.presentation

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.wear.compose.foundation.LocalAmbientModeManager
import androidx.wear.compose.foundation.rememberAmbientModeManager
import com.google.wear.Sdk
import com.google.wear.services.ambient.AmbientManager
import com.zainb.compassplus.R
import com.zainb.compassplus.data.CompassPreferences
import com.zainb.compassplus.location.ForegroundLocation
import com.zainb.compassplus.location.hasLocationPermission
import com.zainb.compassplus.location.resolveLocationPermissionState
import com.zainb.compassplus.presentation.theme.CompassPlusTheme
import com.zainb.compassplus.sensors.CompassSensors

class MainActivity : ComponentActivity() {
    private val storage by lazy { getSharedPreferences("compass", MODE_PRIVATE) }

    /**
     * State that must not follow the user to a new watch, kept out of backups by
     * `res/xml/data_extraction_rules.xml`.
     */
    private val deviceState by lazy { getSharedPreferences("compass_device", MODE_PRIVATE) }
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
            val ambientAvailable = remember { hasAmbientSdk(this@MainActivity) }
            val ambientModeManager = if (ambientAvailable) rememberAmbientModeManager() else null
            var preferences by remember { mutableStateOf(CompassPreferences.load(storage)) }
            CompositionLocalProvider(LocalAmbientModeManager provides ambientModeManager) {
                CompassPlusTheme {
                    CompassApp(
                        sensors = sensors,
                        location = location,
                        preferences = preferences,
                        locationGranted = locationGranted,
                        locationSettingsRequired = locationSettingsRequired,
                        showLocationRationale = showLocationRationale,
                        onDismissLocationRationale = { showLocationRationale = false },
                        onConfirmLocationRationale = {
                            showLocationRationale = false
                            launchLocationRequest()
                        },
                        onRequestLocationPermission = ::requestLocation,
                        onOpenLocationSettings = {
                            openSettings(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                        },
                        onPreferencesChange = {
                            preferences = it
                            it.save(storage)
                        },
                    )
                }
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
        val state = resolveLocationPermissionState(
            granted = hasLocationPermission(),
            askedBefore = deviceState.getBoolean("asked_for_location", false),
            shouldShowRationale = shouldShowLocationRationale(),
        )
        locationGranted = state.granted
        locationSettingsRequired = state.settingsRequired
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
        deviceState.edit { putBoolean("asked_for_location", true) }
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
}

private fun hasAmbientSdk(context: Context): Boolean = runCatching {
    Sdk.getWearManager(context.applicationContext, AmbientManager::class.java) != null
}.getOrDefault(false)
