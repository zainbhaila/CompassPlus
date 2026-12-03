package com.zainb.compassplus.location

import android.location.LocationManager
import android.location.LocationRequest
import java.io.IOException
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ForegroundLocationTest {
    @Test
    fun altitudeKeepsLastCorrectedMslValueUntilNextConversionCompletes() {
        val main = ManualDispatcher()
        val io = ManualDispatcher()
        val backend = FakeLocationBackend()
        val location = ForegroundLocation(backend, mainDispatcher = main, ioDispatcher = io)

        location.start(highAccuracy = true)

        // First fix: raw ellipsoid is 130m, MSL will convert to 100m.
        backend.emit(
            LocationSnapshot(
                latitude = 37.422,
                longitude = -122.084,
                timeMillis = 1_000L,
                elapsedRealtimeNanos = 1_000L,
                rawAltitudeMeters = 130.0,
            ),
        )
        // Before IO finishes, raw 130m is NOT flashed.
        assertNull(location.altitudeMeters)

        backend.nextMslResult = { 100.0 }
        io.runAll()
        main.runAll()
        assertEquals(100.0, location.altitudeMeters!!, 0.001)

        // Second fix: raw ellipsoid is 132m, MSL will convert to 102m.
        backend.emit(
            LocationSnapshot(
                latitude = 37.423,
                longitude = -122.085,
                timeMillis = 3_000L,
                elapsedRealtimeNanos = 3_000L,
                rawAltitudeMeters = 132.0,
            ),
        )
        // While second conversion is pending, last corrected altitude (100m) remains displayed.
        assertEquals(100.0, location.altitudeMeters!!, 0.001)

        backend.nextMslResult = { 102.0 }
        io.runAll()
        main.runAll()
        assertEquals(102.0, location.altitudeMeters!!, 0.001)
    }

    @Test
    fun altitudeFallsBackToRawEllipsoidWhenMslConversionFails() {
        val main = ManualDispatcher()
        val io = ManualDispatcher()
        val backend = FakeLocationBackend().apply {
            nextMslResult = { throw IOException("No geoid tile") }
        }
        val location = ForegroundLocation(backend, mainDispatcher = main, ioDispatcher = io)

        location.start(highAccuracy = true)
        backend.emit(
            LocationSnapshot(
                latitude = 37.0,
                longitude = -122.0,
                timeMillis = 1_000L,
                elapsedRealtimeNanos = 1_000L,
                rawAltitudeMeters = 85.5,
            ),
        )
        io.runAll()
        main.runAll()

        assertEquals(85.5, location.altitudeMeters!!, 0.001)
    }

    @Test
    fun trueNorthApproximateModeUsesSingleBalancedRequestOrCachedFix() {
        val main = ManualDispatcher()
        val io = ManualDispatcher()
        val backend = FakeLocationBackend()
        val location = ForegroundLocation(backend, mainDispatcher = main, ioDispatcher = io)

        // Without cached fix: requests 1 balanced-power update instead of continuous high-accuracy.
        location.start(highAccuracy = false)
        assertEquals(1, backend.requestedConfigs.size)
        assertEquals(LocationRequest.QUALITY_BALANCED_POWER_ACCURACY, backend.requestedConfigs.single().quality)
        assertEquals(1, backend.requestedConfigs.single().maxUpdates)

        // With cached fix: publishes immediately without starting radio polling.
        val cachedBackend = FakeLocationBackend(
            cachedFix = LocationSnapshot(
                latitude = 40.0,
                longitude = -74.0,
                timeMillis = 5_000L,
                elapsedRealtimeNanos = 5_000_000_000L,
            ),
            nowNanos = 10_000_000_000L,
        )
        val cachedLocation = ForegroundLocation(cachedBackend, mainDispatcher = main, ioDispatcher = io)
        cachedLocation.start(highAccuracy = false)
        assertEquals(LocationStatus.AVAILABLE, cachedLocation.status)
        assertTrue(cachedBackend.requestedConfigs.isEmpty())
    }

    @Test
    fun permissionAndProviderStatusTransitionsAreHandled() {
        assertFalse(resolveLocationPermissionState(granted = false, askedBefore = false, shouldShowRationale = false).settingsRequired)
        assertFalse(resolveLocationPermissionState(granted = false, askedBefore = true, shouldShowRationale = true).settingsRequired)
        assertTrue(resolveLocationPermissionState(granted = false, askedBefore = true, shouldShowRationale = false).settingsRequired)
        assertFalse(resolveLocationPermissionState(granted = true, askedBefore = true, shouldShowRationale = false).settingsRequired)

        val noPermBackend = FakeLocationBackend(hasCoarseOrFinePermission = false)
        val location = ForegroundLocation(noPermBackend, mainDispatcher = ManualDispatcher(), ioDispatcher = ManualDispatcher())
        location.start()
        assertEquals(LocationStatus.PERMISSION_REQUIRED, location.status)
    }
}

private class ManualDispatcher : CoroutineDispatcher() {
    private val queue = ArrayDeque<Runnable>()

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        queue.addLast(block)
    }

    fun runAll() {
        while (queue.isNotEmpty()) {
            queue.removeFirst().run()
        }
    }
}

private class FakeLocationBackend(
    override val hasCoarseOrFinePermission: Boolean = true,
    override val hasFinePermission: Boolean = true,
    private val cachedFix: LocationSnapshot? = null,
    private val nowNanos: Long = 10_000_000_000L,
) : LocationBackend {
    val requestedConfigs = mutableListOf<LocationRequestConfig>()
    var nextMslResult: () -> Double = { 0.0 }
    private var activeCallback: LocationFixCallback? = null

    override fun elapsedRealtimeNanos(): Long = nowNanos

    override fun hasProvider(provider: String): Boolean = provider == LocationManager.FUSED_PROVIDER

    override fun isProviderEnabled(provider: String): Boolean = true

    override fun getLastKnownLocation(provider: String): LocationSnapshot? = cachedFix

    override fun requestUpdates(
        provider: String,
        config: LocationRequestConfig,
        callback: LocationFixCallback,
    ) {
        requestedConfigs += config
        activeCallback = callback
    }

    override fun removeUpdates(callback: LocationFixCallback) {
        if (activeCallback === callback) activeCallback = null
    }

    override suspend fun computeMslAltitudeMeters(snapshot: LocationSnapshot): Double = nextMslResult()

    fun emit(snapshot: LocationSnapshot) {
        activeCallback?.onLocationChanged(snapshot)
    }
}
