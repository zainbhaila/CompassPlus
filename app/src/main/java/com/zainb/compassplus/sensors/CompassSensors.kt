package com.zainb.compassplus.sensors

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
import com.zainb.compassplus.math.normalizeBearing
import com.zainb.compassplus.math.shortestTurn
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

internal data class Inclination(val pitch: Float, val roll: Float)

internal interface SensorBackend {
    val hasRotationVector: Boolean
    val hasGravity: Boolean
    val hasMagnetometer: Boolean
    val hasBarometer: Boolean
    fun registerRotationVector(rate: Int): Boolean
    fun registerGravity(rate: Int): Boolean
    fun registerMagnetometer(rate: Int): Boolean
    fun registerBarometer(rate: Int): Boolean
    fun unregisterAll()
    fun rotationMatrixFromVector(outMatrix: FloatArray, values: FloatArray)
    fun rotationMatrixFromGravityAndMagnetic(
        outMatrix: FloatArray,
        gravity: FloatArray,
        magnetic: FloatArray,
    ): Boolean
    fun remapCoordinateSystem(inR: FloatArray, x: Int, y: Int, outR: FloatArray)
}

internal class CompassSensors internal constructor(
    private val createBackend: (CompassSensors) -> SensorBackend,
    private val displayRotation: () -> Int,
) {
    constructor(context: Context, displayRotation: () -> Int) : this(
        createBackend = { owner -> AndroidSensorBackend(context, owner) },
        displayRotation = displayRotation,
    )

    private val backend: SensorBackend = createBackend(this)
    private val gravityValues = FloatArray(3)
    private val magneticValues = FloatArray(3)
    private val matrix = FloatArray(9)
    private val screenMatrix = FloatArray(9)
    private var receivedRotationVector = false
    private var receivedGravity = false
    private var receivedMagneticField = false
    private var readInclination = false

    var compassAvailable by mutableStateOf(
        backend.hasMagnetometer && (backend.hasRotationVector || backend.hasGravity),
    )
        private set
    var barometerAvailable by mutableStateOf(backend.hasBarometer)
        private set
    var heading by mutableStateOf<Float?>(null)
        private set
    var inclination by mutableStateOf<Inclination?>(null)
        private set
    var pressure by mutableStateOf<Float?>(null)
        private set
    var accuracy by mutableStateOf<Int?>(null)
        private set
    var fieldStrength by mutableStateOf<Float?>(null)
        private set

    fun start(readPressure: Boolean, calibrating: Boolean = false, readInclination: Boolean = false) {
        backend.unregisterAll()
        receivedRotationVector = false
        receivedGravity = false
        receivedMagneticField = false
        this.readInclination = readInclination
        inclination = null

        val rate = if (calibrating) SensorManager.SENSOR_DELAY_GAME else SensorManager.SENSOR_DELAY_UI
        val magRegistered = backend.hasMagnetometer && backend.registerMagnetometer(rate)
        val rotRegistered = backend.hasRotationVector && backend.registerRotationVector(rate)
        val gravRegistered = !rotRegistered && backend.hasGravity && backend.registerGravity(rate)

        compassAvailable = magRegistered && (rotRegistered || gravRegistered)
        if (!compassAvailable) backend.unregisterAll()

        if (readPressure) {
            barometerAvailable = backend.hasBarometer &&
                backend.registerBarometer(SensorManager.SENSOR_DELAY_NORMAL)
        }
    }

    fun stop() {
        backend.unregisterAll()
        receivedRotationVector = false
        receivedGravity = false
        receivedMagneticField = false
        heading = null
        inclination = null
        readInclination = false
        pressure = null
        accuracy = null
        fieldStrength = null
    }

    internal fun onPressureSample(raw: Float) {
        if (!raw.isFinite() || raw <= 0f) return
        val current = pressure
        // Publish the unrounded filtered value; callers round only for display.
        pressure = if (current == null) raw else current + 0.25f * (raw - current)
    }

    internal fun onRotationVectorSample(values: FloatArray) {
        backend.rotationMatrixFromVector(matrix, values)
        receivedRotationVector = true
        updateOrientationFromMatrix()
    }

    internal fun onGravitySample(values: FloatArray, isAccelerometer: Boolean) {
        if (isAccelerometer && receivedGravity) {
            for (i in gravityValues.indices) {
                gravityValues[i] += (values[i] - gravityValues[i]) * 0.2f
            }
        } else {
            values.copyInto(gravityValues, endIndex = 3)
        }
        receivedGravity = true
        updateFallbackHeading()
    }

    internal fun onMagneticFieldSample(values: FloatArray, sensorAccuracy: Int) {
        values.copyInto(magneticValues, endIndex = 3)
        receivedMagneticField = true
        accuracy = sensorAccuracy
        fieldStrength = sqrt(magneticValues.sumOf { (it * it).toDouble() }).toFloat()
        updateFallbackHeading()
    }

    internal fun onMagnetometerAccuracyChanged(sensorAccuracy: Int) {
        accuracy = sensorAccuracy
    }

    private fun updateFallbackHeading() {
        if (receivedRotationVector || !receivedGravity || !receivedMagneticField) return
        if (!backend.rotationMatrixFromGravityAndMagnetic(matrix, gravityValues, magneticValues)) {
            return
        }
        updateOrientationFromMatrix()
    }

    private fun updateOrientationFromMatrix() {
        val (xAxis, yAxis) = when (displayRotation()) {
            Surface.ROTATION_90 -> SensorManager.AXIS_Y to SensorManager.AXIS_MINUS_X
            Surface.ROTATION_180 -> SensorManager.AXIS_MINUS_X to SensorManager.AXIS_MINUS_Y
            Surface.ROTATION_270 -> SensorManager.AXIS_MINUS_Y to SensorManager.AXIS_X
            else -> SensorManager.AXIS_X to SensorManager.AXIS_Y
        }
        backend.remapCoordinateSystem(matrix, xAxis, yAxis, screenMatrix)

        if (readInclination) {
            // Same pitch and roll convention as SensorManager.getOrientation, in display axes.
            inclination = Inclination(
                pitch = Math.toDegrees(asin(-screenMatrix[7].toDouble().coerceIn(-1.0, 1.0))).toFloat(),
                roll = Math.toDegrees(atan2(-screenMatrix[6].toDouble(), screenMatrix[8].toDouble())).toFloat(),
            )
        }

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
}

private class AndroidSensorBackend(
    context: Context,
    private val target: CompassSensors,
) : SensorBackend, SensorEventListener {
    private val manager = context.getSystemService(SensorManager::class.java)
    private val rotationVector = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
    private val gravity = manager.getDefaultSensor(Sensor.TYPE_GRAVITY)
        ?: manager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
    private val magnetometer = manager.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
    private val barometer = manager.getDefaultSensor(Sensor.TYPE_PRESSURE)

    override val hasRotationVector: Boolean get() = rotationVector != null
    override val hasGravity: Boolean get() = gravity != null
    override val hasMagnetometer: Boolean get() = magnetometer != null
    override val hasBarometer: Boolean get() = barometer != null

    override fun registerRotationVector(rate: Int): Boolean =
        rotationVector != null && register(rotationVector, rate)

    override fun registerGravity(rate: Int): Boolean =
        gravity != null && register(gravity, rate)

    override fun registerMagnetometer(rate: Int): Boolean =
        magnetometer != null && register(magnetometer, rate)

    override fun registerBarometer(rate: Int): Boolean =
        barometer != null && register(barometer, rate)

    override fun unregisterAll() {
        manager.unregisterListener(this)
    }

    override fun rotationMatrixFromVector(outMatrix: FloatArray, values: FloatArray) {
        SensorManager.getRotationMatrixFromVector(outMatrix, values)
    }

    override fun rotationMatrixFromGravityAndMagnetic(
        outMatrix: FloatArray,
        gravity: FloatArray,
        magnetic: FloatArray,
    ): Boolean = SensorManager.getRotationMatrix(outMatrix, null, gravity, magnetic)

    override fun remapCoordinateSystem(inR: FloatArray, x: Int, y: Int, outR: FloatArray) {
        SensorManager.remapCoordinateSystem(inR, x, y, outR)
    }

    private fun register(sensor: Sensor, rate: Int): Boolean =
        manager.registerListener(this, sensor, rate).also {
            if (!it) Log.w("CompassSensors", "Could not register sensor type ${sensor.type}")
        }

    override fun onSensorChanged(event: SensorEvent) {
        when (event.sensor.type) {
            Sensor.TYPE_PRESSURE -> target.onPressureSample(event.values[0])
            Sensor.TYPE_ROTATION_VECTOR -> target.onRotationVectorSample(event.values)
            Sensor.TYPE_GRAVITY -> target.onGravitySample(event.values, isAccelerometer = false)
            Sensor.TYPE_ACCELEROMETER -> target.onGravitySample(event.values, isAccelerometer = true)
            Sensor.TYPE_MAGNETIC_FIELD ->
                target.onMagneticFieldSample(event.values, event.accuracy)
        }
    }

    override fun onAccuracyChanged(sensor: Sensor, accuracy: Int) {
        if (sensor.type == Sensor.TYPE_MAGNETIC_FIELD) {
            target.onMagnetometerAccuracyChanged(accuracy)
        }
    }
}
