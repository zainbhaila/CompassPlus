package com.zainb.compassplus.data

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.zainb.compassplus.R

internal enum class PressureUnit(
    @param:StringRes val label: Int,
    @param:StringRes val valueFormat: Int,
    val factor: Double,
) {
    INHG(R.string.unit_inhg, R.string.value_two_decimals, 0.0295299831),
    HPA(R.string.unit_hpa, R.string.value_one_decimal, 1.0),
    MMHG(R.string.unit_mmhg, R.string.value_one_decimal, 0.750061683),
    PSI(R.string.unit_psi, R.string.value_two_decimals, 0.0145037738),
}

internal enum class CoordinateFormat(
    @param:StringRes val label: Int,
    @param:StringRes val nameLabel: Int,
) {
    DD(R.string.format_dd, R.string.format_dd_full),
    DMS(R.string.format_dms, R.string.format_dms_full),
    UTM(R.string.format_utm, R.string.format_utm_full),
}

internal data class CompassPreferences(
    val showBarometer: Boolean = true,
    val showCoordinates: Boolean = true,
    val showTime: Boolean = true,
    val showDialReadings: Boolean = true,
    val imperial: Boolean = true,
    val magneticNorth: Boolean = true,
    val pressureUnit: PressureUnit = PressureUnit.INHG,
    val coordinateFormat: CoordinateFormat = CoordinateFormat.DD,
) {
    val needsLocationPrompt: Boolean get() = showCoordinates || !magneticNorth
    val usesLocationWhenGranted: Boolean get() = showCoordinates || !magneticNorth || showBarometer
    val needsContinuousLocation: Boolean get() = showCoordinates || showBarometer

    fun save(storage: SharedPreferences) {
        storage.edit {
            putBoolean("show_barometer", showBarometer)
            putBoolean("show_coordinates_v2", showCoordinates)
            putBoolean("show_time", showTime)
            putBoolean("show_dial_readings", showDialReadings)
            putBoolean("imperial_v2", imperial)
            putBoolean("magnetic_north", magneticNorth)
            putString("pressure_unit_v2", pressureUnit.name)
            putString("coordinate_format", coordinateFormat.name)
        }
    }

    companion object {
        fun load(storage: SharedPreferences) = CompassPreferences(
            showBarometer = storage.getBoolean("show_barometer", true),
            showCoordinates = storage.getBoolean("show_coordinates_v2", true),
            showTime = storage.getBoolean("show_time", true),
            showDialReadings = storage.getBoolean("show_dial_readings", true),
            imperial = storage.getBoolean("imperial_v2", true),
            magneticNorth = storage.getBoolean("magnetic_north", true),
            pressureUnit = PressureUnit.entries.firstOrNull {
                it.name == storage.getString("pressure_unit_v2", null)
            } ?: PressureUnit.INHG,
            coordinateFormat = CoordinateFormat.entries.firstOrNull {
                it.name == storage.getString("coordinate_format", null)
            } ?: CoordinateFormat.DD,
        )
    }
}
