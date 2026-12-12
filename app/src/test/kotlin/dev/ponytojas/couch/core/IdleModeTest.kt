package dev.ponytojas.couch.core

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private const val MIN = 60_000L
private const val OK = 23
private const val LEFT = 21
private const val BACK = 4

class IdleModeSettingTest {
    @Test
    fun cyclesOneTwoFiveOff() {
        assertEquals(listOf(2, 5, 0, 1), listOf(1, 2, 5, 0).map { IdleMode.next(it) })
    }

    @Test
    fun unknownValueFallsBackToDefault() {
        assertEquals(IdleMode.DEFAULT_MINUTES, IdleMode.sanitize(7))
        assertEquals(2, IdleMode.DEFAULT_MINUTES)
        assertEquals(2 * MIN, IdleMode.thresholdMs(2))
    }
}

class IdleGateTest {
    @Test
    fun goesIdleAfterTheInterval() {
        val g = IdleGate()
        g.tick(0, 2, true)
        assertFalse(g.tick(2 * MIN - 1, 2, true))
        assertTrue(g.tick(2 * MIN, 2, true))
    }

    @Test
    fun aKeyResetsTheClock() {
        val g = IdleGate()
        g.tick(0, 2, true)
        g.onKey(LEFT, true, 90_000)
        g.onKey(LEFT, false, 90_010)
        assertFalse(g.tick(2 * MIN, 2, true))
        assertTrue(g.tick(90_000 + 2 * MIN, 2, true))
    }

    @Test
    fun wakingKeyIsConsumedPressRepeatsAndRelease() {
        val g = IdleGate()
        g.tick(0, 1, true)
        assertTrue(g.tick(MIN, 1, true))
        assertTrue(g.onKey(OK, true, MIN + 1))
        assertFalse(g.idle)
        assertTrue(g.onKey(OK, true, MIN + 2)) // repeat of the same press
        assertTrue(g.onKey(OK, false, MIN + 3)) // its release
        // The next press is the user's again.
        assertFalse(g.onKey(OK, true, MIN + 4))
        assertFalse(g.onKey(OK, false, MIN + 5))
    }

    @Test
    fun backWakesToo() {
        val g = IdleGate()
        g.tick(0, 1, true)
        g.tick(MIN, 1, true)
        assertTrue(g.onKey(BACK, true, MIN + 1))
        assertTrue(g.onKey(BACK, false, MIN + 2))
        assertFalse(g.idle)
    }

    @Test
    fun keysWhileAwakeAreNotConsumed() {
        val g = IdleGate()
        assertFalse(g.onKey(OK, true, 10))
        assertFalse(g.onKey(OK, false, 20))
    }

    @Test
    fun disabledNeverGoesIdle() {
        val g = IdleGate()
        g.tick(0, 0, true)
        assertFalse(g.tick(100 * MIN, 0, true))
    }

    @Test
    fun notEligibleKeepsAwakeAndCountsFromTheMomentItIsEligible() {
        val g = IdleGate()
        g.tick(0, 2, true)
        assertFalse(g.tick(10 * MIN, 2, false)) // a panel was open the whole time
        assertFalse(g.tick(10 * MIN + MIN, 2, true))
        assertTrue(g.tick(10 * MIN + 2 * MIN, 2, true))
    }

    @Test
    fun losingEligibilityWhileIdleWakesWithoutConsuming() {
        val g = IdleGate()
        g.tick(0, 1, true)
        assertTrue(g.tick(MIN, 1, true))
        assertFalse(g.tick(MIN + 1, 1, false))
        assertFalse(g.onKey(OK, true, MIN + 2))
    }

    @Test
    fun wakeByHomeReportsWhetherItWasIdle() {
        val g = IdleGate()
        assertFalse(g.wake(5))
        g.tick(5, 1, true)
        g.tick(5 + MIN, 1, true)
        assertTrue(g.wake(6 + MIN))
        assertFalse(g.idle)
    }

    @Test
    fun volumeAndPowerKeysPassThrough() {
        assertTrue(IdleMode.passesThrough(KeyEvent.KEYCODE_VOLUME_UP))
        assertTrue(IdleMode.passesThrough(KeyEvent.KEYCODE_POWER))
        assertFalse(IdleMode.passesThrough(KeyEvent.KEYCODE_BACK))
        assertFalse(IdleMode.passesThrough(KeyEvent.KEYCODE_DPAD_CENTER))
    }
}

class OkPressTest {
    private val r = OkPress.Result.entries

    @Test
    fun shortPressFiresOnRelease() {
        val p = OkPress()
        assertEquals(OkPress.Result.NONE, p.onKey(true, 0))
        assertEquals(OkPress.Result.SHORT, p.onKey(false, 0))
    }

    @Test
    fun longPressFiresOnceAndNeverShort() {
        val p = OkPress()
        assertEquals(OkPress.Result.NONE, p.onKey(true, 0))
        assertEquals(OkPress.Result.LONG, p.onKey(true, 1))
        assertEquals(OkPress.Result.NONE, p.onKey(true, 2))
        assertEquals(OkPress.Result.NONE, p.onKey(true, 3))
        assertEquals(OkPress.Result.NONE, p.onKey(false, 0))
    }

    @Test
    fun nextShortPressWorksAfterALongOne() {
        val p = OkPress()
        p.onKey(true, 0)
        p.onKey(true, 1)
        p.onKey(false, 0)
        assertEquals(OkPress.Result.NONE, p.onKey(true, 0))
        assertEquals(OkPress.Result.SHORT, p.onKey(false, 0))
    }

    @Test
    fun releaseWithoutPressDoesNothing() {
        val p = OkPress()
        assertEquals(OkPress.Result.NONE, p.onKey(false, 0))
        assertEquals(3, r.size)
    }
}
