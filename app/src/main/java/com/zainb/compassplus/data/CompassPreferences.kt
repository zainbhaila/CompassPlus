package com.zainb.compassplus.data

import android.content.SharedPreferences
import androidx.annotation.StringRes
import androidx.core.content.edit
import com.zainb.compassplus.R
import kotlinx.serialization.Serializable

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

internal enum class DialComplication(@param:StringRes val label: Int) {
    NONE(R.string.complication_none),
    LATITUDE(R.string.latitude),
    LONGITUDE(R.string.longitude),
    DECLINATION(R.string.declination),
    INCLINOMETER(R.string.pitch_roll),
    PRESSURE(R.string.barometric_pressure),
    COMBINED_ALTITUDE(R.string.altitude_combined),
    GPS_ALTITUDE(R.string.altitude_gps_only),
    BAROMETRIC_ALTITUDE(R.string.altitude_barometer_only),
}

@Serializable
internal enum class BorderSlot(
    @param:StringRes val label: Int,
    val storageKey: String,
    val defaultComplication: DialComplication,
) {
    UPPER_LEFT(R.string.slot_upper_left, "border_upper_left", DialComplication.LATITUDE),
    UPPER_RIGHT(R.string.slot_upper_right, "border_upper_right", DialComplication.LONGITUDE),
    LOWER_LEFT(R.string.slot_lower_left, "border_lower_left", DialComplication.PRESSURE),
    LOWER_RIGHT(R.string.slot_lower_right, "border_lower_right", DialComplication.COMBINED_ALTITUDE),
}

internal data class CompassPreferences(
    val showBarometer: Boolean = true,
    val showCoordinates: Boolean = true,
    val showTime: Boolean = true,
    val showAltimeter: Boolean = true,
    val showInclinometer: Boolean = true,
    val showDeclination: Boolean = true,
    val borderComplications: Map<BorderSlot, DialComplication> =
        BorderSlot.entries.associateWith { it.defaultComplication },
    val imperial: Boolean = true,
    val magneticNorth: Boolean = true,
    val pressureUnit: PressureUnit = PressureUnit.HPA,
    val coordinateFormat: CoordinateFormat = CoordinateFormat.DD,
) {
    val usesBorderCoordinates: Boolean
        get() = hasComplication(DialComplication.LATITUDE) || hasComplication(DialComplication.LONGITUDE)
    val usesDeclination: Boolean
        get() = !magneticNorth || showDeclination || hasComplication(DialComplication.DECLINATION)
    val usesInclinometer: Boolean
        get() = showInclinometer || hasComplication(DialComplication.INCLINOMETER)
    val usesPressure: Boolean
        get() = showBarometer || showAltimeter || hasComplication(DialComplication.PRESSURE) ||
            hasComplication(DialComplication.BAROMETRIC_ALTITUDE) ||
            hasComplication(DialComplication.COMBINED_ALTITUDE)
    /**
     * Whether to offer the location permission UI.
     *
     * Every location consumer is now an explicit user choice, so this is exactly the set that would
     * use a fix if one were available. Defining it as that set rather than restating the terms is
     * deliberate: listing them twice is how `COMBINED_ALTITUDE` ended up usable but never
     * promptable, leaving the slot stuck on its barometric fallback with no way to grant location.
     */
    val needsLocationPrompt: Boolean get() = usesLocationWhenGranted
    val usesLocationWhenGranted: Boolean get() = usesDeclination || needsContinuousLocation
    val needsContinuousLocation: Boolean
        get() = showCoordinates || usesBorderCoordinates || showAltimeter ||
            hasComplication(DialComplication.GPS_ALTITUDE) ||
            hasComplication(DialComplication.COMBINED_ALTITUDE)

    fun complicationAt(slot: BorderSlot): DialComplication =
        borderComplications[slot] ?: slot.defaultComplication

    fun hasComplication(complication: DialComplication): Boolean =
        BorderSlot.entries.any { complicationAt(it) == complication }

    fun save(storage: SharedPreferences) {
        storage.edit {
            putBoolean("show_barometer", showBarometer)
            putBoolean("show_coordinates_v2", showCoordinates)
            putBoolean("show_time", showTime)
            putBoolean("show_altimeter", showAltimeter)
            putBoolean("show_inclinometer", showInclinometer)
            putBoolean("show_declination", showDeclination)
            for (slot in BorderSlot.entries) {
                putString(slot.storageKey, complicationAt(slot).name)
            }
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
            showAltimeter = storage.getBoolean("show_altimeter", storage.getBoolean("show_barometer", true)),
            showInclinometer = storage.getBoolean("show_inclinometer", true),
            showDeclination = storage.getBoolean("show_declination", true),
            borderComplications = BorderSlot.entries.associateWith { slot ->
                val savedName = storage.getString(slot.storageKey, null)
                DialComplication.entries.firstOrNull { it.name == savedName }
                    ?: legacyComplication(storage, slot)
            },
            imperial = storage.getBoolean("imperial_v2", true),
            magneticNorth = storage.getBoolean("magnetic_north", true),
            pressureUnit = PressureUnit.entries.firstOrNull {
                it.name == storage.getString("pressure_unit_v2", null)
            } ?: PressureUnit.INHG,
            coordinateFormat = CoordinateFormat.entries.firstOrNull {
                it.name == storage.getString("coordinate_format", null)
            } ?: CoordinateFormat.DD,
        )

        private fun legacyComplication(storage: SharedPreferences, slot: BorderSlot): DialComplication {
            val enabled = storage.getBoolean("show_dial_readings", true) && when (slot) {
                BorderSlot.UPPER_LEFT, BorderSlot.UPPER_RIGHT ->
                    storage.getBoolean("show_coordinates_v2", true)
                BorderSlot.LOWER_LEFT, BorderSlot.LOWER_RIGHT ->
                    storage.getBoolean("show_barometer", true)
            }
            return if (enabled) slot.defaultComplication else DialComplication.NONE
        }
    }
}
