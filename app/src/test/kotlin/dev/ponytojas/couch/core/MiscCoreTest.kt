package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MiscCoreTest {
    private fun item(id: Long, pkg: String, engaged: Long, title: String = "Title $id") =
        WatchNextItem(id, pkg, title, null, null, null, 1000, 250, engaged)

    @Test
    fun watchNextIsNewestFirstPerAppAndCapped() {
        val items = (1L..15L).map { item(it, "a.app", engaged = it) } + item(99, "b.app", 5)
        val g = WatchNextFilter.group(items, perApp = 10)
        assertEquals(10, g.getValue("a.app").size)
        assertEquals(15L, g.getValue("a.app").first().id)
        assertEquals(listOf(99L), g.getValue("b.app").map { it.id })
    }

    @Test
    fun watchNextDropsBlankTitlesAndDuplicates() {
        val g =
            WatchNextFilter.group(
                listOf(item(1, "a", 1), item(1, "a", 2), item(2, "a", 3, title = " "))
            )
        assertEquals(listOf(1L), g.getValue("a").map { it.id })
    }

    @Test
    fun progressIsFractionOrNull() {
        assertEquals(0.25f, item(1, "a", 1).progress)
        assertNull(WatchNextItem(1, "a", "t", null, null, null, 0, 5, 1).progress)
        assertEquals(1f, WatchNextItem(1, "a", "t", null, null, null, 10, 50, 1).progress)
    }

    @Test
    fun crashCounterResetsAfterLateCrash() {
        var c = CrashTracker.afterCrash(0, 5_000)
        c = CrashTracker.afterCrash(c, 4_000)
        assertFalse(CrashTracker.safeMode(c))
        c = CrashTracker.afterCrash(c, 59_000)
        assertTrue(CrashTracker.safeMode(c))
        assertEquals(0, CrashTracker.afterCrash(c, 61_000))
    }

    @Test
    fun diskTrimDeletesOldestUntilUnderCap() {
        val files = listOf(CacheFile("a", 10, 3), CacheFile("b", 10, 1), CacheFile("c", 10, 2))
        assertEquals(listOf("b", "c"), DiskTrim.plan(files, 10))
        assertEquals(emptyList<String>(), DiskTrim.plan(files, 30))
    }
}

class ContinueWatchingTest {
    private fun item(id: Long, pkg: String, at: Long, pos: Long = 0, code: String? = null) =
        WatchNextItem(id, pkg, "t$id", null, null, null, 100, pos, at, code = code)

    @Test
    fun mergesAppsNewestFirstAndSkipsRejected() {
        val m =
            mapOf(
                "a" to listOf(item(1, "a", 10), item(2, "a", 5)),
                "b" to listOf(item(3, "b", 20), item(4, "b", 10)),
                "hidden" to listOf(item(5, "hidden", 99)),
            )
        val out = ContinueWatching.merge(m, { it != "hidden" })
        assertEquals(listOf(3L, 4L, 1L, 2L), out.map { it.id })
        assertEquals(2, ContinueWatching.merge(m, { true }, limit = 2).size)
    }

    @Test
    fun progressLineAndKind() {
        assertEquals("T5 E2 · 56 %", item(1, "a", 0, pos = 56, code = "T5 E2").progressLine)
        assertEquals("56 %", item(1, "a", 0, pos = 56).progressLine)
        assertEquals(null, item(1, "a", 0).progressLine)
        assertEquals(true, item(1, "a", 0, code = "E1").isSeries)
        assertEquals(false, item(1, "a", 0).isSeries)
        assertEquals(true, item(1, "a", 0).copy(mediaType = 2).isSeries)
        assertEquals(false, item(1, "a", 0).copy(mediaType = 0).isSeries)
    }
}
