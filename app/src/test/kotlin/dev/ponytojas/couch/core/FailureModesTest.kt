package dev.ponytojas.couch.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FailureModesTest {
    private fun item(id: Long, pkg: String, title: String = "t$id", at: Long = id) =
        WatchNextItem(id, pkg, title, null, null, null, 0, 0, at)

    @Test
    fun emptyWatchNextGivesNoItemsAndNoRotation() {
        assertTrue(WatchNextFilter.group(emptyList()).isEmpty())
        assertTrue(ContinueWatching.merge(emptyMap(), { true }).isEmpty())
        assertTrue(!HeroRotation.rotates(0, 45))
        assertEquals(
            emptyList<String>(),
            HeroRotation.candidates(emptyList(), emptyList(), emptyList<String>()) { it },
        )
    }

    @Test
    fun itemsOfAnUninstalledAppDisappearFromContinueWatching() {
        val all = mapOf("a" to listOf(item(1, "a")), "b" to listOf(item(2, "b")))
        assertEquals(listOf(2L, 1L), ContinueWatching.merge(all, { true }).map { it.id })
        assertEquals(listOf(2L), ContinueWatching.merge(all, { it != "a" }).map { it.id })
    }

    @Test
    fun rowsWithoutTitleOrDurationAreHarmless() {
        val rows = listOf(item(1, "a", title = ""), item(2, "a"), item(2, "a"))
        assertEquals(listOf(2L), WatchNextFilter.group(rows)["a"].orEmpty().map { it.id })
        assertEquals(null, item(3, "a").progress)
    }

    @Test
    fun crashCounterEntersSafeModeOnlyAfterRepeatedEarlyCrashes() {
        var n = 0
        repeat(CrashTracker.LIMIT - 1) { n = CrashTracker.afterCrash(n, 1_000) }
        assertTrue(!CrashTracker.safeMode(n))
        n = CrashTracker.afterCrash(n, 1_000)
        assertTrue(CrashTracker.safeMode(n))
        // a crash after a long healthy run starts counting again
        assertEquals(0, CrashTracker.afterCrash(n, CrashTracker.WINDOW_MS + 1))
    }
}
