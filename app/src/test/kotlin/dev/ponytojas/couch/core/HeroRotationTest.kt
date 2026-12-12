package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HeroRotationTest {
    private val id = { s: String -> s }

    @Test
    fun candidatesAreFirstThenContinueWatchingThenTops_withoutDuplicates() {
        val out =
            HeroRotation.candidates(listOf("a"), listOf("a", "b", "c"), listOf("c", "d", "e"), id)
        assertEquals(listOf("a", "b", "c", "d", "e"), out)
    }

    @Test
    fun candidatesAreCapped() {
        val tops = (1..30).map { "t$it" }
        assertEquals(
            HeroRotation.MAX_ITEMS,
            HeroRotation.candidates(emptyList(), emptyList(), tops, id).size,
        )
    }

    @Test
    fun singleCandidateOrOffDoesNotRotate() {
        assertFalse(HeroRotation.rotates(1, 45))
        assertFalse(HeroRotation.rotates(0, 45))
        assertFalse(HeroRotation.rotates(5, 0))
        assertTrue(HeroRotation.rotates(2, 30))
    }

    @Test
    fun settingCyclesThroughTheOptions() {
        assertEquals(60, HeroRotation.next(45))
        assertEquals(0, HeroRotation.next(60))
        assertEquals(30, HeroRotation.next(0))
        assertEquals(45, HeroRotation.next(30))
        assertEquals(45, HeroRotation.sanitize(7))
        assertEquals(0, HeroRotation.sanitize(0))
    }

    @Test
    fun timerFiresAfterTheIntervalOnlyWhileActive() {
        val t = RotationTimer()
        t.setIntervalSeconds(45, 0)
        assertFalse(t.due(100_000))
        t.setActive(true, 0)
        assertFalse(t.due(44_999))
        assertTrue(t.due(45_000))
        // the next interval starts at the switch
        assertFalse(t.due(89_999))
        assertTrue(t.due(90_000))
    }

    @Test
    fun keyPressResetsTheInterval() {
        val t = RotationTimer()
        t.setIntervalSeconds(30, 0)
        t.setActive(true, 0)
        t.reset(20_000)
        assertFalse(t.due(30_000))
        assertTrue(t.due(50_000))
    }

    @Test
    fun pausingStopsTimeAndResumingRestartsTheInterval() {
        val t = RotationTimer()
        t.setIntervalSeconds(30, 0)
        t.setActive(true, 0)
        t.setActive(false, 10_000)
        assertFalse(t.due(500_000))
        t.setActive(true, 500_000)
        assertFalse(t.due(529_999))
        assertTrue(t.due(530_000))
    }

    @Test
    fun offNeverFiresAndPrefetchComesOncePerIntervalBeforeTheSwitch() {
        val t = RotationTimer(leadMs = 5_000)
        t.setActive(true, 0)
        t.setIntervalSeconds(0, 0)
        assertFalse(t.due(1_000_000))
        t.setIntervalSeconds(30, 0)
        assertFalse(t.prefetchDue(24_999))
        assertTrue(t.prefetchDue(25_000))
        assertFalse(t.prefetchDue(26_000))
        assertTrue(t.due(30_000))
        assertTrue(t.prefetchDue(55_000))
    }

    @Test
    fun okOnDockOrGridLaunchesTheAppNeverTheHeroItem() {
        assertEquals(OkAction.LAUNCH_APP, OkRoute.route(false, false, false, Zone.GRID))
        assertEquals(OkAction.OPEN_CARD, OkRoute.route(false, false, false, Zone.SHELF))
        assertEquals(OkAction.OPEN_PANEL, OkRoute.route(false, false, false, Zone.PILL))
        assertEquals(OkAction.CONFIRM_EDIT, OkRoute.route(false, false, true, Zone.GRID))
        assertEquals(OkAction.PANEL_ITEM, OkRoute.route(true, false, false, Zone.GRID))
        assertEquals(OkAction.SHEET_BUTTON, OkRoute.route(false, false, false, Zone.SHELF, true))
        assertEquals(OkAction.SETTINGS_ROW, OkRoute.route(false, true, false, Zone.GRID))
    }
}

class RotationMemoryTest {
    @org.junit.Test
    fun resumesWhereTheAppWasLeft() {
        val m = RotationMemory()
        val keys = listOf("a", "b", "c", "d", "e")
        org.junit.Assert.assertEquals(0, m.resolve("hbo", keys))
        m.remember("hbo", 3, "d")
        m.remember("netflix", 1, "b")
        org.junit.Assert.assertEquals(3, m.resolve("hbo", keys))
        org.junit.Assert.assertEquals(1, m.resolve("netflix", keys))
    }

    @org.junit.Test
    fun findsTheSameItemWhenTheListChanged() {
        val m = RotationMemory()
        m.remember("hbo", 3, "d")
        org.junit.Assert.assertEquals(1, m.resolve("hbo", listOf("x", "d", "y")))
    }

    @org.junit.Test
    fun clampsWhenTheItemIsGone() {
        val m = RotationMemory()
        m.remember("hbo", 3, "d")
        org.junit.Assert.assertEquals(1, m.resolve("hbo", listOf("x", "y")))
        org.junit.Assert.assertEquals(0, m.resolve("hbo", emptyList()))
        m.clear()
        org.junit.Assert.assertEquals(0, m.resolve("hbo", listOf("x", "d")))
    }
}

class AppLaunchFlagsTest {
    @org.junit.Test
    fun appTilesResetTheTask() {
        val f = LaunchPolicy.APP_FLAGS
        org.junit.Assert.assertTrue(f and android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
        org.junit.Assert.assertTrue(f and android.content.Intent.FLAG_ACTIVITY_NEW_TASK != 0)
    }
}
