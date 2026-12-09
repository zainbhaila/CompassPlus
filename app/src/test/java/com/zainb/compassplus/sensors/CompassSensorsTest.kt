package com.zainb.compassplus.sensors

import android.hardware.SensorManager
import android.view.Surface
import kotlin.math.cos
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CompassSensorsTest {
    @Test
    fun gravitySensorIsNotRegisteredWhenRotationVectorIsAvailable() {
        val backend = FakeSensorBackend(hasRotationVector = true, hasGravity = true)
        val sensors = CompassSensors({ backend }, { Surface.ROTATION_0 })

        sensors.start(readPressure = false, calibrating = false)

        assertTrue(backend.rotationRegistered)
        assertFalse(backend.gravityRegistered)
        assertTrue(backend.magnetometerRegistered)
        assertFalse(backend.barometerRegistered)
    }

    @Test
    fun gravitySensorRegistersAsFallbackWhenRotationVectorMissing() {
        val backend = FakeSensorBackend(hasRotationVector = false, hasGravity = true)
        val sensors = CompassSensors({ backend }, { Surface.ROTATION_0 })

        sensors.start(readPressure = true, calibrating = true)

        assertFalse(backend.rotationRegistered)
        assertTrue(backend.gravityRegistered)
        assertTrue(backend.barometerRegistered)
        assertEquals(SensorManager.SENSOR_DELAY_GAME, backend.lastRate)
    }

    @Test
    fun pressureSmoothingAccumulatesSmallChangesWithoutSticking() {
        val backend = FakeSensorBackend()
        val sensors = CompassSensors({ backend }, { Surface.ROTATION_0 })

        sensors.onPressureSample(1013.00f)
        assertEquals(1013.00f, sensors.pressure!!, 0.0001f)

        repeat(20) {
            sensors.onPressureSample(1013.08f)
        }
        assertTrue(sensors.pressure!! > 1013.079f)

        val valid = sensors.pressure!!
        sensors.onPressureSample(Float.NaN)
        sensors.onPressureSample(-5f)
        assertEquals(valid, sensors.pressure!!, 0.0001f)
    }

    @Test
    fun headingSmoothsAcrossNorthAndResetsOnStop() {
        val backend = FakeSensorBackend()
        val sensors = CompassSensors({ backend }, { Surface.ROTATION_0 })

        sensors.onRotationVectorSample(floatArrayOf(355f))
        assertEquals(355f, sensors.heading!!, 0.01f)

        sensors.onRotationVectorSample(floatArrayOf(5f))
        // 355 + 0.3 * (+10) = 358 (crosses toward 0, never backward toward 180)
        assertEquals(358f, sensors.heading!!, 0.01f)

        sensors.onMagneticFieldSample(floatArrayOf(30f, 40f, 0f), SensorManager.SENSOR_STATUS_ACCURACY_HIGH)
        assertNotNull(sensors.fieldStrength)
        assertEquals(50f, sensors.fieldStrength!!, 0.01f)

        sensors.stop()
        assertNull(sensors.heading)
        assertNull(sensors.pressure)
        assertNull(sensors.accuracy)
        assertNull(sensors.fieldStrength)
    }

    @Test
    fun inclinometerUsesDisplayAxesAndOnlyPublishesWhenRequested() {
        val backend = FakeSensorBackend()
        val sensors = CompassSensors({ backend }, { Surface.ROTATION_90 })
        backend.remappedUp = floatArrayOf(0.75f, -0.5f, 0.4330127f)

        sensors.start(readPressure = false)
        sensors.onRotationVectorSample(floatArrayOf(0f))
        assertNull(sensors.inclination)

        sensors.start(readPressure = false, readInclination = true)
        sensors.onRotationVectorSample(floatArrayOf(0f))

        assertEquals(SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X, backend.remapAxes)
        assertEquals(30f, sensors.inclination!!.pitch, 0.001f)
        assertEquals(-60f, sensors.inclination!!.roll, 0.001f)
        assertFalse(backend.gravityRegistered)
        sensors.stop()
        assertNull(sensors.inclination)
    }
}

private class FakeSensorBackend(
    override val hasRotationVector: Boolean = true,
    override val hasGravity: Boolean = true,
    override val hasMagnetometer: Boolean = true,
    override val hasBarometer: Boolean = true,
) : SensorBackend {
    var rotationRegistered = false
    var gravityRegistered = false
    var magnetometerRegistered = false
    var barometerRegistered = false
    var lastRate: Int? = null
    var remappedUp: FloatArray? = null
    var remapAxes: Pair<Int, Int>? = null

    override fun registerRotationVector(rate: Int): Boolean {
        rotationRegistered = true
        lastRate = rate
        return true
    }

    override fun registerGravity(rate: Int): Boolean {
        gravityRegistered = true
        lastRate = rate
        return true
    }

    override fun registerMagnetometer(rate: Int): Boolean {
        magnetometerRegistered = true
        lastRate = rate
        return true
    }

    override fun registerBarometer(rate: Int): Boolean {
        barometerRegistered = true
        return true
    }

    override fun unregisterAll() {
        rotationRegistered = false
        gravityRegistered = false
        magnetometerRegistered = false
        barometerRegistered = false
    }

    override fun rotationMatrixFromVector(outMatrix: FloatArray, values: FloatArray) {
        val radians = Math.toRadians(values[0].toDouble())
        val sinA = sin(radians).toFloat()
        val cosA = cos(radians).toFloat()
        // Flat watch pointing at bearing `values[0]`: +Y world projection = (sinA, cosA, 0)
        outMatrix[0] = cosA
        outMatrix[1] = sinA
        outMatrix[2] = 0f
        outMatrix[3] = -sinA
        outMatrix[4] = cosA
        outMatrix[5] = 0f
        outMatrix[6] = 0f
        outMatrix[7] = 0f
        outMatrix[8] = 1f
    }

    override fun rotationMatrixFromGravityAndMagnetic(
        outMatrix: FloatArray,
        gravity: FloatArray,
        magnetic: FloatArray,
    ): Boolean = true

    override fun remapCoordinateSystem(inR: FloatArray, x: Int, y: Int, outR: FloatArray) {
        inR.copyInto(outR)
        remapAxes = x to y
        remappedUp?.copyInto(outR, destinationOffset = 6)
    }
}
