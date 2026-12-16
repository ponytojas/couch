package dev.ponytojas.couch.data

import android.content.SharedPreferences
import dev.ponytojas.couch.core.InputOverride
import org.junit.Assert.assertEquals
import org.junit.Test

/** Minimal in-memory SharedPreferences (ints only is all the rotation setting needs). */
private class MemPrefs(val map: MutableMap<String, Any> = HashMap()) : SharedPreferences {
    override fun getInt(key: String, defValue: Int) = map[key] as? Int ?: defValue

    override fun edit(): SharedPreferences.Editor =
        object : SharedPreferences.Editor {
            val pending = HashMap<String, Any>()

            override fun putInt(key: String, value: Int) = apply { pending[key] = value }

            override fun apply() {
                map.putAll(pending)
            }

            override fun commit(): Boolean {
                apply()
                return true
            }

            override fun putString(key: String, value: String?) = apply {
                pending[key] = value ?: ""
            }

            override fun putStringSet(key: String, values: MutableSet<String>?) = apply {
                pending[key] = values.orEmpty().toSet()
            }

            override fun putLong(key: String, value: Long) = this

            override fun putFloat(key: String, value: Float) = this

            override fun putBoolean(key: String, value: Boolean) = this

            override fun remove(key: String) = this

            override fun clear() = this
        }

    override fun getAll(): MutableMap<String, *> = map

    override fun getString(key: String, defValue: String?) = map[key] as? String ?: defValue

    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String, defValues: MutableSet<String>?) =
        (map[key] as? Set<String>)?.toMutableSet() ?: defValues

    override fun getLong(key: String, defValue: Long) = defValue

    override fun getFloat(key: String, defValue: Float) = defValue

    override fun getBoolean(key: String, defValue: Boolean) = defValue

    override fun contains(key: String) = map.containsKey(key)

    override fun registerOnSharedPreferenceChangeListener(
        l: SharedPreferences.OnSharedPreferenceChangeListener
    ) = Unit

    override fun unregisterOnSharedPreferenceChangeListener(
        l: SharedPreferences.OnSharedPreferenceChangeListener
    ) = Unit
}

class PrefsTest {
    @Test
    fun rotationDefaultsTo45AndPersists() {
        val store = MemPrefs()
        assertEquals(45, Prefs(store).rotationSeconds)
        Prefs(store).rotationSeconds = 60
        assertEquals(60, Prefs(store).rotationSeconds)
        Prefs(store).rotationSeconds = 0
        assertEquals(0, Prefs(store).rotationSeconds)
    }

    @Test
    fun invalidStoredValueFallsBackToDefault() {
        val store = MemPrefs(hashMapOf("hero_rotation_seconds" to 7))
        assertEquals(45, Prefs(store).rotationSeconds)
        Prefs(store).rotationSeconds = 12
        assertEquals(45, Prefs(store).rotationSeconds)
    }

    @Test
    fun idleMinutesDefaultTwoPersistAndRejectOthers() {
        val store = MemPrefs()
        assertEquals(2, Prefs(store).idleMinutes)
        Prefs(store).idleMinutes = 5
        assertEquals(5, Prefs(store).idleMinutes)
        Prefs(store).idleMinutes = 0
        assertEquals(0, Prefs(store).idleMinutes)
        Prefs(store).idleMinutes = 3
        assertEquals(2, Prefs(store).idleMinutes)
    }

    @Test
    fun inputOverridesPersistByInputId() {
        val store = MemPrefs()
        assertEquals(emptyMap<String, InputOverride>(), Prefs(store).inputOverrides)
        Prefs(store).inputOverrides =
            mapOf("a/.B/HW3" to InputOverride("Xbox", false), "x" to InputOverride(hidden = true))
        val back = Prefs(store).inputOverrides
        assertEquals(InputOverride("Xbox", false), back["a/.B/HW3"])
        assertEquals(true, back["x"]?.hidden)
        Prefs(store).inputOverrides = emptyMap()
        assertEquals(emptyMap<String, InputOverride>(), Prefs(store).inputOverrides)
    }

    @Test
    fun backupBringsBackTheUsersChoicesAndNothingElse() {
        val store = MemPrefs()
        with(Prefs(store)) {
            order = listOf("b", "a")
            hidden = setOf("x", "y")
            mutedApps = setOf("com.netflix.ninja")
            inputOverrides = mapOf("a/.B/HW3" to InputOverride("Sal\\ón\n=1", false))
            idleMinutes = 5
            crashCount = 3
        }
        val fresh = MemPrefs()
        Prefs(fresh).restore(BackupText.decode(BackupText.encode(Prefs(store).export())))
        val back = Prefs(fresh)
        assertEquals(listOf("b", "a"), back.order)
        assertEquals(setOf("x", "y"), back.hidden)
        assertEquals(setOf("com.netflix.ninja"), back.mutedApps)
        assertEquals(Prefs(store).inputOverrides, back.inputOverrides)
        assertEquals(5, back.idleMinutes)
        assertEquals(0, back.crashCount)
    }

    @Test
    fun aDamagedBackupIsSkippedNotFatal() {
        val fresh = MemPrefs()
        Prefs(fresh).restore(BackupText.decode("idle_minutes=many\nearly_crashes=9\nrubbish\n="))
        assertEquals(emptyMap<String, Any>(), fresh.map)
    }
}
