package com.zainb.compassplus.location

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
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

internal fun Context.hasLocationPermission(): Boolean =
    checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
        checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

internal data class LocationPermissionState(
    val granted: Boolean,
    val settingsRequired: Boolean,
)

internal fun resolveLocationPermissionState(
    granted: Boolean,
    askedBefore: Boolean,
    shouldShowRationale: Boolean,
): LocationPermissionState = LocationPermissionState(
    granted = granted,
    settingsRequired = !granted && askedBefore && !shouldShowRationale,
)

internal enum class LocationStatus { PERMISSION_REQUIRED, DISABLED, WAITING, AVAILABLE, UNAVAILABLE }

internal data class LocationRequestConfig(
    val intervalMillis: Long,
    val minUpdateIntervalMillis: Long,
    val quality: Int,
    val maxUpdates: Int,
)

internal interface LocationFixCallback {
    fun onLocationChanged(fix: LocationSnapshot)
    fun onProviderEnabled()
    fun onProviderDisabled()
}

internal data class LocationSnapshot(
    val latitude: Double,
    val longitude: Double,
    val timeMillis: Long,
    val elapsedRealtimeNanos: Long,
    val accuracyMeters: Float? = null,
    val rawAltitudeMeters: Double? = null,
    val mslAltitudeMeters: Double? = null,
    val platformLocation: Location? = null,
) {
    fun declination(altitudeOverrideMeters: Double? = null): Float {
        val alt = altitudeOverrideMeters ?: mslAltitudeMeters ?: rawAltitudeMeters ?: 0.0
        return GeomagneticField(
            latitude.toFloat(),
            longitude.toFloat(),
            alt.toFloat(),
            timeMillis,
        ).declination
    }
}

internal interface LocationBackend {
    val hasCoarseOrFinePermission: Boolean
    val hasFinePermission: Boolean
    fun elapsedRealtimeNanos(): Long
    fun hasProvider(provider: String): Boolean
    fun isProviderEnabled(provider: String): Boolean
    fun getLastKnownLocation(provider: String): LocationSnapshot?
    fun requestUpdates(
        provider: String,
        config: LocationRequestConfig,
        callback: LocationFixCallback,
    )
    fun removeUpdates(callback: LocationFixCallback)
    suspend fun computeMslAltitudeMeters(snapshot: LocationSnapshot): Double
}

internal class ForegroundLocation internal constructor(
    private val backend: LocationBackend,
    private val mainDispatcher: CoroutineDispatcher = Dispatchers.Main.immediate,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    constructor(context: Context) : this(AndroidLocationBackend(context))

    private var activeCallback: LocationFixCallback? = null
    private var scope: CoroutineScope? = null
    private var nextAltitudeToken = 0L
    private var appliedAltitudeToken = 0L

    var status by mutableStateOf(LocationStatus.PERMISSION_REQUIRED)
        private set
    var fix by mutableStateOf<LocationSnapshot?>(null)
        private set
    var altitudeMeters by mutableStateOf<Double?>(null)
        private set

    fun start(highAccuracy: Boolean = true): Unit = start(highAccuracy, allowCachedFix = true)

    /**
     * Restarts the request while refusing the cached-fix shortcut, so the next fix published is
     * genuinely new.
     *
     * Only worth anything for the declination-only case, which asks for a single low-accuracy fix
     * and will happily reuse a cached one up to half an hour old. Note this clears [fix] until the
     * provider answers, so callers should expect a brief gap.
     */
    fun refresh(highAccuracy: Boolean = true): Unit = start(highAccuracy, allowCachedFix = false)

    private fun start(highAccuracy: Boolean, allowCachedFix: Boolean) {
        stop()
        if (!backend.hasCoarseOrFinePermission) {
            status = LocationStatus.PERMISSION_REQUIRED
            return
        }
        val fineGranted = backend.hasFinePermission
        val preferred = when {
            !highAccuracy -> listOf(
                LocationManager.FUSED_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
                LocationManager.GPS_PROVIDER,
            ).filter { it != LocationManager.GPS_PROVIDER || fineGranted }
            fineGranted -> listOf(
                LocationManager.FUSED_PROVIDER,
                LocationManager.GPS_PROVIDER,
                LocationManager.NETWORK_PROVIDER,
            )
            else -> listOf(LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER)
        }
        val available = preferred.filter(backend::hasProvider)
        val provider = available.firstOrNull(backend::isProviderEnabled) ?: available.firstOrNull()
        if (provider == null) {
            status = LocationStatus.UNAVAILABLE
            return
        }

        val activeScope = CoroutineScope(SupervisorJob() + mainDispatcher)
        scope = activeScope
        status = if (backend.isProviderEnabled(provider)) {
            LocationStatus.WAITING
        } else {
            LocationStatus.DISABLED
        }

        val callback = object : LocationFixCallback {
            override fun onLocationChanged(fix: LocationSnapshot) {
                if (activeCallback !== this) return
                publishFix(fix, activeScope, this)
            }

            override fun onProviderEnabled() {
                if (activeCallback === this && fix == null) {
                    status = LocationStatus.WAITING
                }
            }

            override fun onProviderDisabled() {
                if (activeCallback !== this) return
                fix = null
                altitudeMeters = null
                nextAltitudeToken = 0L
                appliedAltitudeToken = 0L
                status = LocationStatus.DISABLED
            }
        }
        activeCallback = callback

        try {
            if (allowCachedFix) {
                val maxCacheAgeNanos = if (highAccuracy) 300_000_000_000L else 1_800_000_000_000L
                val nowNanos = backend.elapsedRealtimeNanos()
                val cached = available.mapNotNull { candidate ->
                    runCatching { backend.getLastKnownLocation(candidate) }.getOrNull()
                }.filter { cachedFix ->
                    val ageNanos = nowNanos - cachedFix.elapsedRealtimeNanos
                    ageNanos in 0..maxCacheAgeNanos
                }.maxByOrNull { it.elapsedRealtimeNanos }

                if (cached != null) {
                    publishFix(cached, activeScope, callback)
                    if (!highAccuracy) {
                        // One approximate location is sufficient for true north declination.
                        return
                    }
                }
            }

            val config = if (highAccuracy) {
                LocationRequestConfig(
                    intervalMillis = 2_000L,
                    minUpdateIntervalMillis = 1_000L,
                    quality = if (fineGranted) {
                        LocationRequest.QUALITY_HIGH_ACCURACY
                    } else {
                        LocationRequest.QUALITY_BALANCED_POWER_ACCURACY
                    },
                    maxUpdates = Int.MAX_VALUE,
                )
            } else {
                LocationRequestConfig(
                    intervalMillis = 2_000L,
                    minUpdateIntervalMillis = 1_000L,
                    quality = LocationRequest.QUALITY_BALANCED_POWER_ACCURACY,
                    maxUpdates = 1,
                )
            }
            backend.requestUpdates(provider, config, callback)
        } catch (error: SecurityException) {
            Log.w("ForegroundLocation", "Unable to access location provider", error)
            stop()
            status = if (backend.hasCoarseOrFinePermission) {
                LocationStatus.UNAVAILABLE
            } else {
                LocationStatus.PERMISSION_REQUIRED
            }
        }
    }

    private fun publishFix(
        snapshot: LocationSnapshot,
        activeScope: CoroutineScope,
        owner: LocationFixCallback,
    ) {
        val token = ++nextAltitudeToken
        fix = snapshot
        status = LocationStatus.AVAILABLE

        val directMsl = snapshot.mslAltitudeMeters
        val rawAlt = snapshot.rawAltitudeMeters
        when {
            directMsl != null && directMsl.isFinite() -> {
                appliedAltitudeToken = token
                altitudeMeters = directMsl
            }
            rawAlt == null || !rawAlt.isFinite() -> {
                appliedAltitudeToken = token
                altitudeMeters = null
            }
            else -> {
                // Keep showing the last corrected altitude until the new MSL conversion finishes.
                activeScope.launch(ioDispatcher) {
                    val resolved = try {
                        backend.computeMslAltitudeMeters(snapshot).takeIf { it.isFinite() } ?: rawAlt
                    } catch (_: IOException) {
                        rawAlt
                    } catch (_: IllegalArgumentException) {
                        rawAlt
                    }
                    launch(mainDispatcher) {
                        if (activeCallback === owner && token >= appliedAltitudeToken) {
                            appliedAltitudeToken = token
                            altitudeMeters = resolved
                        }
                    }
                }
            }
        }
    }

    fun stop() {
        scope?.cancel()
        scope = null
        val current = activeCallback
        activeCallback = null
        if (current != null) backend.removeUpdates(current)
        fix = null
        altitudeMeters = null
        nextAltitudeToken = 0L
        appliedAltitudeToken = 0L
    }
}

private class AndroidLocationBackend(private val context: Context) : LocationBackend {
    private val manager = context.getSystemService(LocationManager::class.java)
    private val altitudeConverter = AltitudeConverter()
    private val listeners = HashMap<LocationFixCallback, LocationListener>()

    override val hasCoarseOrFinePermission: Boolean
        get() = context.hasLocationPermission()

    override val hasFinePermission: Boolean
        get() = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) ==
            PackageManager.PERMISSION_GRANTED

    override fun elapsedRealtimeNanos(): Long = SystemClock.elapsedRealtimeNanos()

    override fun hasProvider(provider: String): Boolean = manager.hasProvider(provider)

    override fun isProviderEnabled(provider: String): Boolean = manager.isProviderEnabled(provider)

    @SuppressLint("MissingPermission")
    override fun getLastKnownLocation(provider: String): LocationSnapshot? =
        manager.getLastKnownLocation(provider)?.toSnapshot()

    @SuppressLint("MissingPermission")
    override fun requestUpdates(
        provider: String,
        config: LocationRequestConfig,
        callback: LocationFixCallback,
    ) {
        val listener = object : LocationListener {
            override fun onLocationChanged(location: Location) {
                callback.onLocationChanged(location.toSnapshot())
            }

            override fun onProviderEnabled(provider: String) {
                callback.onProviderEnabled()
            }

            override fun onProviderDisabled(provider: String) {
                callback.onProviderDisabled()
            }
        }
        listeners[callback] = listener
        val request = LocationRequest.Builder(config.intervalMillis)
            .setMinUpdateIntervalMillis(config.minUpdateIntervalMillis)
            .setQuality(config.quality)
            .setMaxUpdates(config.maxUpdates)
            .build()
        manager.requestLocationUpdates(provider, request, context.mainExecutor, listener)
    }

    override fun removeUpdates(callback: LocationFixCallback) {
        val listener = listeners.remove(callback) ?: return
        manager.removeUpdates(listener)
    }

    override suspend fun computeMslAltitudeMeters(snapshot: LocationSnapshot): Double {
        val enriched = snapshot.platformLocation?.let(::Location) ?: Location("snapshot").apply {
            latitude = snapshot.latitude
            longitude = snapshot.longitude
            time = snapshot.timeMillis
            elapsedRealtimeNanos = snapshot.elapsedRealtimeNanos
            snapshot.rawAltitudeMeters?.let { altitude = it }
        }
        altitudeConverter.addMslAltitudeToLocation(context, enriched)
        return enriched.mslAltitudeMeters
    }
}

private fun Location.toSnapshot(): LocationSnapshot = LocationSnapshot(
    latitude = latitude,
    longitude = longitude,
    timeMillis = time,
    elapsedRealtimeNanos = elapsedRealtimeNanos,
    accuracyMeters = if (hasAccuracy() && accuracy.isFinite()) accuracy else null,
    rawAltitudeMeters = if (hasAltitude() && altitude.isFinite()) altitude else null,
    mslAltitudeMeters = if (hasMslAltitude() && mslAltitudeMeters.isFinite()) mslAltitudeMeters else null,
    platformLocation = this,
)
