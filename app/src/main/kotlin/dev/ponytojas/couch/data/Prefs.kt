package dev.ponytojas.couch.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import dev.ponytojas.couch.core.DockOrder
import dev.ponytojas.couch.core.HeroRotation
import dev.ponytojas.couch.core.IdleMode
import dev.ponytojas.couch.core.InputOverride
import dev.ponytojas.couch.core.InputOverrides

/** User order, hidden apps and the early-crash counter. Plain SharedPreferences, no secrets. */
class Prefs(private val sp: SharedPreferences) {
    constructor(
        context: Context
    ) : this(context.getSharedPreferences("couch", Context.MODE_PRIVATE))

    /** Seconds between rest-hero rotations (30, 45, 60) or 0 = off; see [HeroRotation]. */
    var rotationSeconds: Int
        get() = HeroRotation.sanitize(sp.getInt(KEY_ROTATION, HeroRotation.DEFAULT_SECONDS))
        set(v) = sp.edit { putInt(KEY_ROTATION, HeroRotation.sanitize(v)) }

    /** Minutes without a key before idle mode (1, 2, 5) or 0 = off; see [IdleMode]. */
    var idleMinutes: Int
        get() = IdleMode.sanitize(sp.getInt(KEY_IDLE, IdleMode.DEFAULT_MINUTES))
        set(v) = sp.edit { putInt(KEY_IDLE, IdleMode.sanitize(v)) }

    var order: List<String>
        get() = sp.getString(KEY_ORDER, "")!!.split('\n').filter { it.isNotEmpty() }
        set(v) = sp.edit { putString(KEY_ORDER, v.joinToString("\n")) }

    var hidden: Set<String>
        get() = sp.getStringSet(KEY_HIDDEN, emptySet())!!.toSet()
        set(v) = sp.edit { putStringSet(KEY_HIDDEN, v) }

    /** Apps the user does not want recommendations from (no subscription). */
    var mutedApps: Set<String>
        get() = sp.getStringSet(KEY_MUTED, emptySet())!!.toSet()
        set(v) = sp.edit { putStringSet(KEY_MUTED, v) }

    /** Saved, seen and dismissed titles. */
    var marks: Marks
        get() = MarkBook.decode(sp.getString(KEY_MARKS, "")!!)
        set(v) = sp.edit { putString(KEY_MARKS, MarkBook.encode(v)) }

    var permissionAsked: Boolean
        get() = sp.getBoolean(KEY_ASKED, false)
        set(v) = sp.edit { putBoolean(KEY_ASKED, v) }

    var crashCount: Int
        get() = sp.getInt(KEY_CRASHES, 0)
        // commit = true: the process may be about to die.
        set(v) = sp.edit(commit = true) { putInt(KEY_CRASHES, v) }

    /** The user's names and hidden flags for TV inputs, keyed by input id. */
    var inputOverrides: Map<String, InputOverride>
        get() = InputOverrides.decode(sp.getString(KEY_INPUTS, "")!!)
        set(v) = sp.edit { putString(KEY_INPUTS, InputOverrides.encode(v)) }

    /** The app list as last scanned, or null (never scanned, or unreadable). */
    var apps: List<AppEntry>?
        get() = sp.getString(KEY_APPS, null)?.let { AppSource.decode(it) }
        set(v) = sp.edit {
            if (v == null) remove(KEY_APPS) else putString(KEY_APPS, AppSource.encode(v))
        }

    fun mergedOrder(installed: List<String>): List<String> {
        val merged = DockOrder.merge(order, installed)
        if (merged != order) order = merged
        return merged
    }

    private companion object {
        const val KEY_ORDER = "order"
        const val KEY_HIDDEN = "hidden"
        const val KEY_MUTED = "rec_muted"
        const val KEY_MARKS = "title_marks"
        const val KEY_ASKED = "permission_asked"
        const val KEY_INPUTS = "tv_inputs"
        const val KEY_IDLE = "idle_minutes"
        const val KEY_ROTATION = "hero_rotation_seconds"
        const val KEY_CRASHES = "early_crashes"
        const val KEY_APPS = "apps"
    }
}
