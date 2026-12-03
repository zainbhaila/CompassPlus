package com.zainb.compassplus.presentation

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.GeomagneticField
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.LocationRequest
import android.location.altitude.AltitudeConverter
import android.os.SystemClock
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal fun Context.hasLocationPermission(): Boolean =
    checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

internal enum class LocationStatus { PERMISSION_REQUIRED, DISABLED, WAITING, AVAILABLE, UNAVAILABLE }

internal class ForegroundLocation(private val context: Context) {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val altitudeConverter = AltitudeConverter()
    private var listener: LocationListener? = null
    private var scope: CoroutineScope? = null

    var status by mutableStateOf(LocationStatus.PERMISSION_REQUIRED)
        private set
    var fix by mutableStateOf<Location?>(null)
        private set

    @SuppressLint("MissingPermission")
    fun start() {
        stop()
        if (!context.hasLocationPermission()) {
            status = LocationStatus.PERMISSION_REQUIRED
            return
        }
        val fineGranted =
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val preferred = if (fineGranted) {
            listOf(
                LocationManager.FUSED_PROVIDER,
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
            )
        } else {
            listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER)
        }
        val available = preferred.filter(manager::hasProvider)
        val provider = available.firstOrNull(manager::isProviderEnabled) ?: available.firstOrNull()
        if (provider == null) {
            status = LocationStatus.UNAVAILABLE
            return
        }
        val activeScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        scope = activeScope
        status = if (manager.isProviderEnabled(provider)) LocationStatus.WAITING else LocationStatus.DISABLED

        val updates = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                if (listener !== this) return
                publishFix(location, activeScope, this)
            }

            override fun onProviderEnabled(provider: String) {
                if (listener === this && fix == null) status = LocationStatus.WAITING
            }

            override fun onProviderDisabled(provider: String) {
                if (listener !== this) return
                fix = null
                status = LocationStatus.DISABLED
            }
        }
        listener = updates

        try {
            val cached = available.mapNotNull { candidate ->
                runCatching { manager.getLastKnownLocation(candidate) }.getOrNull()
            }.filter { cachedFix ->
                val ageNanos = SystemClock.elapsedRealtimeNanos() - cachedFix.elapsedRealtimeNanos
                ageNanos in 0..300_000_000_000L
            }.maxByOrNull { it.elapsedRealtimeNanos }
            if (cached != null) {
                publishFix(cached, activeScope, updates)
            }

            val request = LocationRequest.Builder(2_000L)
                .setMinUpdateIntervalMillis(1_000L)
                .setQuality(
                    if (fineGranted) LocationRequest.QUALITY_HIGH_ACCURACY
                    else LocationRequest.QUALITY_BALANCED_POWER_ACCURACY,
                )
                .build()
            manager.requestLocationUpdates(provider, request, context.mainExecutor, updates)
        } catch (error: SecurityException) {
            Log.w("ForegroundLocation", "Unable to access location provider", error)
            stop()
            status = if (context.hasLocationPermission()) {
                LocationStatus.UNAVAILABLE
            } else {
                LocationStatus.PERMISSION_REQUIRED
            }
        }
    }

    private fun publishFix(
        location: Location,
        activeScope: CoroutineScope,
        owner: LocationListener,
    ) {
        fix = location
        status = LocationStatus.AVAILABLE
        if (location.hasAltitude() && !location.hasMslAltitude()) {
            val enriched = Location(location)
            activeScope.launch(Dispatchers.IO) {
                try {
                    altitudeConverter.addMslAltitudeToLocation(context, enriched)
                    launch(Dispatchers.Main.immediate) {
                        if (listener === owner && fix?.elapsedRealtimeNanos == location.elapsedRealtimeNanos) {
                            fix = enriched
                        }
                    }
                } catch (_: IOException) {
                    // Fall back to WGS84 ellipsoid altitude already present on the fix.
                } catch (_: IllegalArgumentException) {
                    // Ignore out-of-range coordinates.
                }
            }
        }
    }

    fun stop() {
        scope?.cancel()
        scope = null
        val updates = listener
        listener = null
        if (updates != null) manager.removeUpdates(updates)
        fix = null
    }
}

internal fun Location.altitudeMeters(): Double? = when {
    hasMslAltitude() && mslAltitudeMeters.isFinite() -> mslAltitudeMeters
    hasAltitude() && altitude.isFinite() -> altitude
    else -> null
}

internal fun Location.declination(): Float =
    GeomagneticField(
        latitude.toFloat(),
        longitude.toFloat(),
        (altitudeMeters() ?: 0.0).toFloat(),
        time,
    ).declination
