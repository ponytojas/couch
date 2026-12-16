package dev.ponytojas.couch.data

import dev.ponytojas.couch.core.Dir
import dev.ponytojas.couch.core.SheetNav
import dev.ponytojas.couch.tmdb.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarksTest {
    private val id = TitleId(MediaType.MOVIE, 7)
    private val saved = Mark("Dune", MarkKind.SAVED, 10)

    @Test
    fun theSameMarkTwiceIsUndoneAndAnotherKindReplacesIt() {
        val one = MarkBook.toggle(emptyMap(), id, saved)
        assertTrue(MarkBook.toggle(one, id, saved.copy(at = 99)).isEmpty())
        val seen = MarkBook.toggle(one, id, Mark("Dune", MarkKind.SEEN, 20))
        assertEquals(MarkKind.SEEN, seen.getValue(id).kind)
        assertTrue(MarkBook.rejected(seen, id))
        assertFalse(MarkBook.rejected(one, id))
    }

    @Test
    fun aRejectedTitleComesBackToContinueWatchingWhenWatchedAgain() {
        val seen = mapOf(id to Mark("Dune", MarkKind.SEEN, 20))
        assertTrue(MarkBook.hidesWatching(seen, id, engagedAt = 15))
        assertFalse(MarkBook.hidesWatching(seen, id, engagedAt = 25))
        assertFalse(MarkBook.hidesWatching(emptyMap(), id, engagedAt = 15))
    }

    @Test
    fun onlyATitleThatWasNowhereIsNews() {
        val marks = mapOf(id to saved)
        val now = 1_000L
        val here = MarkBook.settle(marks, mapOf(id to true), now, news = true)
        assertTrue(here.getValue(id).isNews(now))
        assertFalse(here.getValue(id).isNews(now + Mark.NEWS_MS))
        assertEquals(here, MarkBook.settle(here, mapOf(id to true), 2_000, news = true))
        assertFalse(MarkBook.read(here, id).getValue(id).isNews(now))
        assertEquals(marks, MarkBook.settle(marks, emptyMap(), now, news = true)) // not checked
        val quiet = MarkBook.settle(marks, mapOf(id to true), now, news = false)
        assertFalse(quiet.getValue(id).isNews(now))
        assertFalse(MarkBook.settle(here, mapOf(id to false), now, true).getValue(id).available)
    }

    @Test
    fun survivesStorageAndSkipsBadLines() {
        val marks =
            mapOf(
                id to saved.copy(title = "a\nb", available = true, newAt = 5),
                TitleId(MediaType.TV, 7) to Mark("", MarkKind.DISMISSED, 1),
            )
        val back = MarkBook.decode(MarkBook.encode(marks) + "\ngarbage")
        assertEquals(marks.keys, back.keys)
        assertEquals("a b", back.getValue(id).title)
        assertEquals(5L, back.getValue(id).newAt)
        assertTrue(MarkBook.decode("").isEmpty())
    }

    @Test
    fun sheetButtonsMoveAcrossUnevenRows() {
        val rows = listOf(listOf("open"), listOf("seen", "no", "close"))
        assertEquals("seen", SheetNav.move(rows, "open", Dir.DOWN))
        assertEquals("open", SheetNav.move(rows, "close", Dir.UP))
        assertEquals("close", SheetNav.move(rows, "no", Dir.RIGHT))
        assertEquals("close", SheetNav.move(rows, "close", Dir.RIGHT))
        assertEquals("open", SheetNav.move(rows, "open", Dir.UP))
        assertEquals("open", SheetNav.move(rows, "gone", Dir.LEFT))
    }
}
