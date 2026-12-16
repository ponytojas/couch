package dev.ponytojas.couch.core

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EpisodesTest {
    private val today = LocalDate.of(2026, 12, 16)

    private fun ep(season: Int, number: Int, daysAgo: Long) =
        Episode(season, number, today.minusDays(daysAgo))

    private fun item(percent: Long, season: Int? = null, episode: Int? = null) =
        WatchNextItem(
            1,
            "a",
            "t",
            null,
            null,
            null,
            100,
            percent,
            1,
            code = episode?.let { "T$season E$it" },
            season = season,
            episode = episode,
        )

    @Test
    fun theLatestEpisodeIsTheLastOneAlreadyAired() {
        // A cached "next" episode has aired by now; one dated today has not reached Spain yet.
        assertEquals(ep(3, 9, 1), Episodes.latestAired(listOf(ep(3, 8, 8), ep(3, 9, 1)), today))
        assertEquals(ep(3, 8, 7), Episodes.latestAired(listOf(ep(3, 8, 7), ep(3, 9, 0)), today))
        assertNull(Episodes.latestAired(listOf(ep(0, 1, 5)), today))
    }

    @Test
    fun theNextEpisodeIsTheFirstStillToCome() {
        assertEquals(ep(3, 9, 0), Episodes.next(listOf(ep(3, 8, 7), ep(3, 9, 0)), today))
        assertEquals(ep(4, 1, -9), Episodes.next(listOf(ep(0, 2, -1), ep(4, 1, -9)), today))
        assertNull(Episodes.next(listOf(ep(3, 8, 7)), today))
    }

    @Test
    fun itsDayIsSaidShort() {
        assertEquals("hoy", Episodes.day(today, today))
        assertEquals("mañana", Episodes.day(today.plusDays(1), today))
        assertEquals("21 dic", Episodes.day(LocalDate.of(2026, 12, 21), today))
        assertEquals("3 ene 2027", Episodes.day(LocalDate.of(2027, 1, 3), today))
    }

    @Test
    fun upToDateMeansAtTheLatestAiredEpisode() {
        assertTrue(Episodes.upToDate(item(10, 3, 8), ep(3, 8, 2)))
        assertFalse(Episodes.upToDate(item(99, 3, 7), ep(3, 8, 2)))
        assertFalse(Episodes.upToDate(item(99), ep(3, 8, 2)))
        assertFalse(Episodes.upToDate(item(99, 3, 8), null))
    }

    @Test
    fun onlyARecentLaterEpisodeIsNew() {
        assertEquals(ep(3, 9, 1), Episodes.newSince(item(10, 3, 8), ep(3, 9, 1), today))
        assertEquals(ep(4, 1, 1), Episodes.newSince(item(10, 3, 8), ep(4, 1, 1), today))
        assertNull(Episodes.newSince(item(10, 3, 9), ep(3, 9, 1), today))
        assertNull(Episodes.newSince(item(10, 3, 8), ep(3, 9, 40), today))
        assertNull(Episodes.newSince(item(10), ep(3, 9, 1), today))
    }

    @Test
    fun finishedFilmsLeaveAndSeriesOnlyWhenCaughtUp() {
        assertTrue(Episodes.finished(item(96), null))
        assertFalse(Episodes.finished(item(90), null))
        assertTrue(Episodes.finished(item(97, 3, 8), ep(3, 8, 7)))
        assertFalse(Episodes.finished(item(50, 3, 8), ep(3, 8, 7)))
        assertFalse(Episodes.finished(item(97, 3, 8), ep(3, 9, 1)))
        assertFalse(Episodes.finished(item(97, 3, 8), null)) // unknown to TMDB: kept
    }
}
