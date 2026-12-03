package com.zainb.compassplus.presentation

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.util.Log
import android.view.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

internal class CompassSensors(context: Context, private val displayRotation: () -> Int) :
    SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val rotationVector = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gravity = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetometer = manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val barometer = manager.getDefaultSensor(Sensor.TYPE_PRESSURE)

    private val gravityValues = FloatArray(3)
    private val magneticValues = FloatArray(3)
    private val matrix = FloatArray(9)
    private val screenMatrix = FloatArray(9)
    private var hasRotationVector = false
    private var hasGravity = false
    private var hasMagneticField = false

    var compassAvailable by mutableStateOf(
        magnetometer != null && (rotationVector != null || gravity != null),
    )
        private set
    var barometerAvailable by mutableStateOf(barometer != null)
        private set
    var heading by mutableStateOf<Float?>(null)
        private set
    var pressure by mutableStateOf<Float?>(null)
        private set
    var accuracy by mutableStateOf<Int?>(null)
        private set
    var fieldStrength by mutableStateOf<Float?>(null)
        private set

    fun start(readPressure: Boolean, calibrating: Boolean = false) {
        manager.unregisterListener(this)
        hasRotationVector = false
        hasGravity = false
        hasMagneticField = false

        val rate = if (calibrating) SensorManager.SENSOR_DELAY_GAME else SensorManager.SENSOR_DELAY_UI
        val magRegistered = magnetometer != null && register(magnetometer, rate)
        val rotRegistered = rotationVector != null && register(rotationVector, rate)
        val gravRegistered = if (gravity != null) {
            register(gravity, if (rotRegistered) SensorManager.SENSOR_DELAY_UI else rate)
        } else {
            false
        }

        compassAvailable = magRegistered && (rotRegistered || gravRegistered)
        if (!compassAvailable) manager.unregisterListener(this)

        if (readPressure) {
            barometerAvailable = barometer != null &&
                register(barometer, SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop() {
        manager.unregisterListener(this)
        hasRotationVector = false
        hasGravity = false
        hasMagneticField = false
        heading = null
        pressure = null
        accuracy = null
        fieldStrength = null
    }

    private fun register(sensor: Sensor, rate: Int): Boolean =
        manager.registerListener(this, sensor, rate).also {
            if (!it) Log.w("CompassSensors", "Could not register sensor type ${sensor.type}")
        }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_PRESSURE -> {
                val raw = event.values[0]
                if (raw.isFinite() && raw > 0f) {
                    val current = pressure
                    val filtered = if (current == null) raw else current + 0.25f * (raw - current)
                    val quantized = kotlin.math.round(filtered * 20f) / 20f
                    if (current == null || kotlin.math.abs(quantized - current) >= 0.05f) {
                        pressure = quantized
                    }
                }
                return
            }
            Sensor.TYPE_ROTATION_VECTOR -> {
                SensorManager.getRotationMatrixFromVector(matrix, event.values)
                hasRotationVector = true
                updateHeadingFromMatrix()
                return
            }
            Sensor.TYPE_GRAVITY, Sensor.TYPE_ACCELEROMETER -> {
                if (event.sensor.type == Sensor.TYPE_ACCELEROMETER && hasGravity) {
                    for (i in gravityValues.indices) {
                        gravityValues[i] += (event.values[i] - gravityValues[i]) * 0.2f
                    }
                } else {
                    event.values.copyInto(gravityValues, endIndex = 3)
                }
                hasGravity = true
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                event.values.copyInto(magneticValues, endIndex = 3)
                hasMagneticField = true
                accuracy = event.accuracy
                fieldStrength = sqrt(magneticValues.sumOf { (it * it).toDouble() }).toFloat()
            }
        }

        if (hasRotationVector) return
        if (!hasGravity || !hasMagneticField) return
        if (!SensorManager.getRotationMatrix(matrix, null, gravityValues, magneticValues)) {
            return
        }
        updateHeadingFromMatrix()
    }

    private fun updateHeadingFromMatrix() {
        val (xAxis, yAxis) = when (displayRotation()) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        SensorManager.remapCoordinateSystem(matrix, xAxis, yAxis, screenMatrix)

        // Use the watch's 12-o'clock (+Y) horizontal projection when mostly flat, and smoothly
        // fall back to the gaze (-Z / +Z) vector when tilted upright toward the user's face.
        val yHoriz = hypot(screenMatrix[1], screenMatrix[4])
        val zHoriz = hypot(screenMatrix[2], screenMatrix[5])
        val (east, north) = when {
            yHoriz >= 0.25f -> screenMatrix[1] to screenMatrix[4]
            zHoriz >= 0.25f -> {
                if (screenMatrix[7] >= 0f) {
                    -screenMatrix[2] to -screenMatrix[5]
                } else {
                    screenMatrix[2] to screenMatrix[5]
                }
            }
            else -> return
        }

        val measured = normalizeBearing(Math.toDegrees(atan2(east.toDouble(), north.toDouble())).toFloat())
        heading = heading?.let { normalizeBearing(it + 0.3f * shortestTurn(it, measured)) } ?: measured
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) this.accuracy = accuracy
    }
}
