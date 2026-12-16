package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RefreshPolicyTest {
    @Test
    fun nothingIsPlannedBeforeTheFirstLoadOrWithoutAKey() {
        val p = RefreshPolicy()
        assertNull(p.dueIn(0))
        p.resumed(10)
        assertNull(p.dueIn(10))
        p.loaded(complete = true, now = 10)
        p.stop()
        assertNull(p.dueIn(10))
    }

    @Test
    fun aCompleteLoadIsCheckedAgainLater() {
        val p = RefreshPolicy()
        p.loaded(complete = true, now = 1_000)
        assertEquals(RefreshPolicy.CHECK_MS, p.dueIn(1_000))
        p.resumed(2_000) // coming back from an app does not bring it forward
        assertEquals(RefreshPolicy.CHECK_MS - 1_000, p.dueIn(2_000))
        assertEquals(0L, p.dueIn(1_000 + RefreshPolicy.CHECK_MS * 10)) // a night in standby
    }

    @Test
    fun anIncompleteLoadIsRetriedSoonThenLessOften() {
        val p = RefreshPolicy()
        val waits =
            (1..5).map {
                p.loaded(complete = false, now = 0)
                p.dueIn(0)
            }
        assertEquals(RefreshPolicy.RETRY_MS + RefreshPolicy.RETRY_MS.last(), waits)
        p.resumed(50)
        assertEquals(0L, p.dueIn(50))
        p.loaded(complete = false, now = 50)
        assertEquals(RefreshPolicy.RETRY_MS.first(), p.dueIn(50))
        p.loaded(complete = true, now = 60)
        assertEquals(RefreshPolicy.CHECK_MS, p.dueIn(60))
    }
}

class DailyMixTest {
    private val ranked = (0 until 24).toList()

    @Test
    fun threeDaysWithoutARepeatThenAroundAgain() {
        val days = (0L..2L).map { DailyMix.order(ranked, it, 8).take(8) }
        assertEquals(ranked, days.flatten().sorted())
        assertEquals(listOf(0, 1, 2), days.map { it.first() })
        assertEquals(days[0], DailyMix.order(ranked, 3, 8).take(8))
    }

    @Test
    fun keepsEveryTitleOnce() {
        for (size in 0..30) {
            val list = (0 until size).toList()
            for (day in -2L..5L) assertEquals(list, DailyMix.order(list, day, 8).sorted())
        }
    }

    @Test
    fun aShortListStartsWithAnotherTitleEachDay() {
        assertEquals(listOf(1, 2, 0), DailyMix.order(listOf(0, 1, 2), 1, 8))
        assertEquals(listOf(0, 1, 2), DailyMix.order(listOf(0, 1, 2), 3, 8))
    }

    @Test
    fun interleaveTakesTurns() {
        assertEquals(
            listOf("a1", "b1", "a2", "a3"),
            DailyMix.interleave(listOf(listOf("a1", "a2", "a3"), listOf("b1"))),
        )
        assertTrue(DailyMix.interleave(emptyList<List<String>>()).isEmpty())
    }
}
