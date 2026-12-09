package com.zainb.compassplus.data

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompassPreferencesTest {
    @Test
    fun saveAndLoadRoundTripAllSettings() {
        val storage = FakeSharedPreferences()
        val expected = CompassPreferences(
            showBarometer = false,
            showCoordinates = false,
            showTime = false,
            showAltimeter = false,
            showInclinometer = false,
            showDeclination = false,
            borderComplications = mapOf(
                BorderSlot.UPPER_LEFT to DialComplication.DECLINATION,
                BorderSlot.UPPER_RIGHT to DialComplication.NONE,
                BorderSlot.LOWER_LEFT to DialComplication.INCLINOMETER,
                BorderSlot.LOWER_RIGHT to DialComplication.BAROMETRIC_ALTITUDE,
            ),
            imperial = false,
            magneticNorth = false,
            pressureUnit = PressureUnit.HPA,
            coordinateFormat = CoordinateFormat.UTM,
        )

        expected.save(storage)
        val loaded = CompassPreferences.load(storage)

        assertEquals(expected, loaded)
        assertTrue(loaded.needsLocationPrompt)
        assertTrue(loaded.usesLocationWhenGranted)
        assertFalse(loaded.needsContinuousLocation)
    }

    @Test
    fun legacyVisibilityMigratesWithoutCouplingFutureCardChangesToSlots() {
        val storage = FakeSharedPreferences()
        storage.edit().putBoolean("show_coordinates_v2", false).apply()

        val migrated = CompassPreferences.load(storage)
        assertEquals(DialComplication.NONE, migrated.complicationAt(BorderSlot.UPPER_LEFT))
        assertEquals(DialComplication.NONE, migrated.complicationAt(BorderSlot.UPPER_RIGHT))
        assertEquals(DialComplication.PRESSURE, migrated.complicationAt(BorderSlot.LOWER_LEFT))
        assertEquals(DialComplication.COMBINED_ALTITUDE, migrated.complicationAt(BorderSlot.LOWER_RIGHT))

        migrated.copy(showBarometer = false, showAltimeter = false, showCoordinates = true).save(storage)
        val updated = CompassPreferences.load(storage)
        assertEquals(migrated.borderComplications, updated.borderComplications)
        assertTrue(updated.usesPressure)
    }

    @Test
    fun sourcesStayIndependentWhenAllCardsAreOff() {
        val noReadings = CompassPreferences(
            showBarometer = false,
            showCoordinates = false,
            showAltimeter = false,
            showInclinometer = false,
            showDeclination = false,
            borderComplications = BorderSlot.entries.associateWith { DialComplication.NONE },
        )
        val slot = BorderSlot.UPPER_RIGHT
        fun withComplication(type: DialComplication) =
            noReadings.copy(borderComplications = noReadings.borderComplications + (slot to type))

        assertFalse(noReadings.usesPressure)
        assertFalse(noReadings.usesLocationWhenGranted)
        assertFalse(noReadings.usesInclinometer)
        assertTrue(withComplication(DialComplication.INCLINOMETER).usesInclinometer)

        val declination = withComplication(DialComplication.DECLINATION)
        assertTrue(declination.magneticNorth)
        assertTrue(declination.needsLocationPrompt)
        assertTrue(declination.usesLocationWhenGranted)
        assertFalse(declination.needsContinuousLocation)

        val gps = withComplication(DialComplication.GPS_ALTITUDE)
        assertTrue(gps.needsContinuousLocation)
        assertFalse(gps.usesPressure)
        val barometric = withComplication(DialComplication.BAROMETRIC_ALTITUDE)
        assertTrue(barometric.usesPressure)
        assertFalse(barometric.usesLocationWhenGranted)
        val combined = withComplication(DialComplication.COMBINED_ALTITUDE)
        assertTrue(combined.usesPressure)
        assertTrue(combined.needsContinuousLocation)
        assertTrue(withComplication(DialComplication.LONGITUDE).needsContinuousLocation)
    }

    @Test
    fun everyComplicationThatUsesLocationAlsoPromptsForIt() {
        val allOff = CompassPreferences(
            showBarometer = false,
            showCoordinates = false,
            showAltimeter = false,
            showInclinometer = false,
            showDeclination = false,
            borderComplications = BorderSlot.entries.associateWith { DialComplication.NONE },
        )
        // Covers every complication rather than a chosen few: a source that consumes a fix but
        // never offers the permission UI is stranded, with no way to grant location in the app.
        for (complication in DialComplication.entries) {
            val preferences = allOff.copy(
                borderComplications =
                    allOff.borderComplications + (BorderSlot.UPPER_LEFT to complication),
            )
            assertEquals(
                "$complication disagrees on whether location is used versus promptable",
                preferences.usesLocationWhenGranted,
                preferences.needsLocationPrompt,
            )
        }
    }
}

private class FakeSharedPreferences : SharedPreferences {
    private val map = mutableMapOf<String, Any?>()

    override fun getAll(): MutableMap<String, *> = map.toMutableMap()
    override fun getString(key: String?, defValue: String?): String? = map[key] as? String ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        map[key] as? MutableSet<String> ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = map[key] as? Int ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = map[key] as? Long ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = map[key] as? Float ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = map[key] as? Boolean ?: defValue
    override fun contains(key: String?): Boolean = map.containsKey(key)
    override fun edit(): SharedPreferences.Editor = EditorImpl()
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    private inner class EditorImpl : SharedPreferences.Editor {
        private val staged = mutableMapOf<String, Any?>()
        private var clearAll = false

        override fun putString(key: String, value: String?): SharedPreferences.Editor = apply { staged[key] = value }
        override fun putStringSet(key: String, values: MutableSet<String>?): SharedPreferences.Editor = apply { staged[key] = values }
        override fun putInt(key: String, value: Int): SharedPreferences.Editor = apply { staged[key] = value }
        override fun putLong(key: String, value: Long): SharedPreferences.Editor = apply { staged[key] = value }
        override fun putFloat(key: String, value: Float): SharedPreferences.Editor = apply { staged[key] = value }
        override fun putBoolean(key: String, value: Boolean): SharedPreferences.Editor = apply { staged[key] = value }
        override fun remove(key: String): SharedPreferences.Editor = apply { staged[key] = null }
        override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
        override fun commit(): Boolean {
            apply()
            return true
        }
        override fun apply() {
            if (clearAll) map.clear()
            for ((k, v) in staged) {
                if (v == null) map.remove(k) else map[k] = v
            }
        }
    }
}
