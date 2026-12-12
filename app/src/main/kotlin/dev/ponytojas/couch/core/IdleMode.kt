package dev.ponytojas.couch.core

import android.view.KeyEvent

/** Idle mode settings and the Ken Burns drift of the art (see the style's principle 11). */
object IdleMode {
    /** Minutes without a key before the screen rests; 0 = off. OK in settings cycles this list. */
    val OPTIONS = listOf(1, 2, 5, 0)
    const val DEFAULT_MINUTES = 2
    private const val MS_PER_MINUTE = 60_000L

    /**
     * Zoom added at the end of one drift leg (1.0 -> 1.08) and the pan, as a share of the screen.
     */
    const val ZOOM = 0.08f
    const val PAN_X = 0.02f
    const val PAN_Y = 0.01f

    fun sanitize(minutes: Int) = if (minutes in OPTIONS) minutes else DEFAULT_MINUTES

    fun next(minutes: Int): Int = OPTIONS[(OPTIONS.indexOf(sanitize(minutes)) + 1) % OPTIONS.size]

    fun thresholdMs(minutes: Int): Long = sanitize(minutes) * MS_PER_MINUTE

    /** Keys that neither wake the screen nor are swallowed: the system owns them. */
    fun passesThrough(keyCode: Int): Boolean =
        when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP,
            KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE,
            KeyEvent.KEYCODE_POWER,
            KeyEvent.KEYCODE_SLEEP,
            KeyEvent.KEYCODE_WAKEUP,
            KeyEvent.KEYCODE_TV_POWER,
            KeyEvent.KEYCODE_TV_INPUT -> true
            else -> false
        }
}

/**
 * The idle clock. [tick] decides when the screen goes idle; [onKey] resets the clock and, while
 * idle, wakes the screen and consumes the key (the press and its release, so nothing acts on it).
 * Pure apart from the times passed in.
 */
class IdleGate {
    var idle = false
        private set

    private var lastInput = 0L
    private val swallowed = HashSet<Int>()

    /** True when the gate consumed the key: the caller must not act on it. */
    fun onKey(keyCode: Int, down: Boolean, now: Long): Boolean {
        if (down) {
            lastInput = now
            if (idle) {
                idle = false
                swallowed += keyCode
                return true
            }
            // A held key that woke the screen repeats: still not ours.
            return keyCode in swallowed
        }
        return swallowed.remove(keyCode)
    }

    /**
     * One clock step. Returns [idle]. Not [eligible] (a panel is open, couch is not on top...)
     * means the screen is awake and the count starts again from now.
     */
    fun tick(now: Long, minutes: Int, eligible: Boolean): Boolean {
        if (!eligible || minutes == 0) {
            idle = false
            lastInput = now
        } else if (!idle && now - lastInput >= IdleMode.thresholdMs(minutes)) {
            idle = true
        }
        return idle
    }

    /** Wakes the screen without consuming anything (HOME arrives as an intent, not a key). */
    fun wake(now: Long): Boolean {
        val was = idle
        idle = false
        lastInput = now
        return was
    }
}

/**
 * The OK key's two outcomes: LONG when the key is still down at its first repeat, SHORT when it is
 * released without that. A long press never also fires SHORT, and a release without a press seen
 * (it began before couch had the keys) does nothing.
 */
class OkPress {
    enum class Result {
        NONE,
        SHORT,
        LONG,
    }

    private var pressed = false
    private var long = false

    fun onKey(down: Boolean, repeatCount: Int): Result {
        if (down) {
            if (repeatCount == 0) {
                pressed = true
                long = false
            }
            if (pressed && repeatCount == 1 && !long) {
                long = true
                return Result.LONG
            }
            return Result.NONE
        }
        val short = pressed && !long
        pressed = false
        long = false
        return if (short) Result.SHORT else Result.NONE
    }
}
