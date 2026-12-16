package dev.ponytojas.couch.rec

import dev.ponytojas.couch.data.Mark
import dev.ponytojas.couch.data.MarkKind
import dev.ponytojas.couch.data.Marks
import dev.ponytojas.couch.data.TitleId
import dev.ponytojas.couch.tmdb.Enrichment
import dev.ponytojas.couch.tmdb.MediaType
import dev.ponytojas.couch.tmdb.Traits
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private const val DAY = History.DAY_MS
private const val NOW = 1000 * DAY
private const val DRAMA = 18
private const val COMEDY = 35
private const val SCIFI = 878
private const val HORROR = 27

private fun id(n: Int, type: MediaType = MediaType.MOVIE) = TitleId(type, n)

private fun seen(
    n: Int,
    traits: Traits,
    daysAgo: Long = 1,
    progress: Float = 1f,
    type: MediaType = MediaType.MOVIE,
    days: Int = 1,
) =
    Seen(
        id(n, type),
        "t$n",
        first = NOW - daysAgo * DAY,
        last = NOW - daysAgo * DAY,
        progress = progress,
        days = days,
        traits = traits,
    )

private fun history(vararg s: Seen): Titles = s.associateBy { it.id }

private fun candidate(
    n: Int,
    traits: Traits,
    pkg: String = "app",
    popularity: Float = 0f,
    rating: Double? = 7.0,
    seeds: List<TitleId> = emptyList(),
    trending: Boolean = false,
    type: MediaType = MediaType.MOVIE,
) =
    Candidate(
        Enrichment(n, type, "c$n", "/b", null, 2026, null, rating, emptyList(), traits = traits),
        pkg,
        seeds,
        popularity,
        trending,
    )

private fun traits(genre: Int, vararg keywords: Int, votes: Int = 1000, runtime: Int? = 100) =
    Traits(listOf(genre), keywords.toList(), votes = votes, runtime = runtime)

class HistoryTest {
    private fun watch(all: Titles, at: Long, progress: Float = 0.5f, hour: Int = 21) =
        History.watched(
            all,
            id(1),
            "Uno",
            traits(DRAMA),
            at,
            at / DAY,
            hour,
            progress,
        ) {
            it / DAY
        }

    @Test
    fun readingTheSameMomentAgainCountsOnce() {
        val once = watch(emptyMap(), NOW)
        assertEquals(once, watch(once, NOW))
        assertEquals(1, once.getValue(id(1)).days)
        val sameDay = watch(once, NOW + 1000)
        assertEquals(1, sameDay.getValue(id(1)).days)
        val next = watch(sameDay, NOW + DAY, hour = 10).getValue(id(1))
        assertEquals(2, next.days)
        assertEquals(listOf(0, 1, 0, 1), next.slots)
        assertEquals(NOW, next.first)
    }

    @Test
    fun aFilmKeepsItsFurthestPoint() {
        val all = watch(watch(emptyMap(), NOW, 0.95f), NOW + DAY, 0.1f)
        assertEquals(0.95f, all.getValue(id(1)).progress)
    }

    @Test
    fun ignoringCountsOnceADayAndOpeningForgivesIt() {
        var all = History.ignored(emptyMap(), id(1), "Uno", traits(DRAMA), 5)
        all = History.ignored(all, id(1), "Uno", traits(DRAMA), 5)
        all = History.ignored(all, id(1), "Uno", traits(DRAMA), 6)
        assertEquals(2, all.getValue(id(1)).ignored)
        val opened = History.opened(all, id(1), "Uno", traits(DRAMA)).getValue(id(1))
        assertEquals(0, opened.ignored)
        assertEquals(1, opened.opened)
    }

    @Test
    fun itSurvivesTheDiskAndABadLineCostsOnlyItself() {
        val one =
            Seen(
                id(1, MediaType.TV),
                "Uno\ndos",
                1,
                2,
                0.5f,
                3,
                4,
                5,
                6,
                listOf(1, 2, 3, 4),
                Traits(listOf(1), listOf(2, 3), listOf(4), "Ana", 47, 9),
            )
        val two = seen(2, Traits())
        val text = History.encode(history(one, two))
        assertEquals(history(one.copy(title = "Uno dos"), two), History.decode(text))
        assertEquals(history(two), History.decode("rubbish\n" + text.substringAfter('\n')))
        assertEquals(emptyMap<TitleId, Seen>(), History.decode(""))
    }

    @Test
    fun theOldestLeaveFirst() {
        val many = (1..450).map { seen(it, Traits(), daysAgo = it.toLong()) }
        val kept = History.trim(many.associateBy { it.id }, NOW)
        assertEquals(History.MAX_TITLES, kept.size)
        assertTrue(id(1) in kept && id(450) !in kept)
        assertTrue(History.trim(history(seen(1, Traits(), daysAgo = 600)), NOW).isEmpty())
    }
}

class TasteTest {
    private val none: Marks = emptyMap()

    private fun mark(kind: MarkKind, daysAgo: Long = 0) = Mark("t", kind, NOW - daysAgo * DAY)

    private fun weight(s: Seen, m: Mark? = null) = Taste.weight(s, m, NOW)

    @Test
    fun whatWasWatchedToTheEndWeighsMostAndGivingUpCountsAgainst() {
        val t = traits(DRAMA)
        val end = weight(seen(1, t, 0, 1f))
        val half = weight(seen(1, t, 0, 0.5f))
        val begun = weight(seen(1, t, 0, 0.1f))
        val left = weight(seen(1, t, 30, 0.1f))
        assertEquals(1f, end, 0.01f)
        assertTrue(end > half && half > begun && begun > 0f && left < 0f)
        val devoted = weight(seen(1, t, 0, 0.5f, MediaType.TV, days = 4))
        assertEquals(1f, devoted, 0.01f)
        assertTrue(weight(seen(1, t, 30, 0.5f, MediaType.TV, days = 1)) < 0f)
    }

    @Test
    fun itFadesByHalfEverySixtyDays() {
        val t = traits(DRAMA)
        assertEquals(0.5f, weight(seen(1, t, 60)), 0.01f)
        assertEquals(0.25f, weight(seen(1, t, 120)), 0.01f)
    }

    @Test
    fun aDismissalOverridesWatchingAndASavedTitleCounts() {
        val s = seen(1, traits(DRAMA), 0)
        assertEquals(-0.8f, weight(s, mark(MarkKind.DISMISSED)), 0.01f)
        val only = Seen(id(1), "t", traits = traits(DRAMA))
        assertEquals(0.5f, weight(only, mark(MarkKind.SAVED)), 0.01f)
        assertEquals(0.25f, weight(only, mark(MarkKind.SAVED, 180)), 0.01f)
        assertEquals(0.3f, weight(only, mark(MarkKind.SEEN)), 0.01f)
        assertEquals(0f, weight(only), 0f)
    }

    @Test
    fun twoPeoplesTastesBothSurvive() {
        val h = history(seen(1, traits(SCIFI, 1, 2)), seen(2, traits(COMEDY, 8, 9)))
        val taste = Taste.of(h, none, NOW)
        assertEquals("t1", taste.nearest(traits(SCIFI, 1, 2))!!.first.title)
        assertEquals("t2", taste.nearest(traits(COMEDY, 8, 9))!!.first.title)
        assertTrue(taste.nearest(traits(COMEDY, 8, 9))!!.second > 0.9f)
        assertTrue(taste.nearest(traits(HORROR, 50)) == null)
    }

    @Test
    fun missingTraitsLeaveTheirShareToTheRest() {
        val taste = Taste.of(history(seen(1, traits(DRAMA, 1))), none, NOW)
        assertEquals(1f, taste.similarity(traits(DRAMA), traits(DRAMA, 1)), 0.01f)
        assertEquals(0f, taste.fit(Traits()), 0f)
    }
}

class RankerTest {
    private val none: Marks = emptyMap()

    private fun order(list: List<Candidate>, h: Titles = emptyMap(), marks: Marks = none) =
        Ranker.score(list, Taste.of(h, marks, NOW, list.map { it.e.traits }), h)

    @Test
    fun knowingNothingItIsQualityAndPopularity() {
        val r =
            order(
                listOf(
                    candidate(1, traits(DRAMA), rating = 5.0),
                    candidate(2, traits(DRAMA), rating = 8.5),
                    candidate(3, traits(DRAMA), rating = 8.5, popularity = 1f, trending = true),
                )
            )
        assertEquals(listOf(3, 2, 1), r.map { it.candidate.e.id })
        assertEquals(Reason.Acclaimed, r[0].reason)
        assertEquals(Reason.None, r[2].reason)
    }

    @Test
    fun aFewVotesDoNotMakeAMasterpiece() {
        val few = candidate(1, traits(DRAMA, votes = 3), rating = 10.0)
        val many = candidate(2, traits(DRAMA, votes = 9000), rating = 8.2)
        assertTrue(Ranker.quality(many.e) > Ranker.quality(few.e))
    }

    @Test
    fun theTasteBeatsALittlePopularity() {
        val h = history(*(1..4).map { seen(it, traits(SCIFI, 1, 2)) }.toTypedArray())
        val r =
            order(
                listOf(
                    candidate(10, traits(COMEDY, 9), popularity = 0.8f),
                    candidate(11, traits(SCIFI, 1, 2)),
                ),
                h,
            )
        assertEquals(11, r.first().candidate.e.id)
        assertTrue(r.first().reason is Reason.Like || r.first().reason is Reason.Genre)
    }

    @Test
    fun aDismissalLowersWhatIsLikeIt() {
        val h = history(Seen(id(1), "t1", traits = traits(HORROR, 4)))
        val marks = mapOf(id(1) to Mark("t1", MarkKind.DISMISSED, NOW))
        val list = listOf(candidate(10, traits(HORROR, 4)), candidate(11, traits(COMEDY, 9)))
        assertEquals(11, order(list, h, marks).first().candidate.e.id)
    }

    @Test
    fun theReasonIsWhatWeighedMost() {
        val h =
            history(seen(1, traits(SCIFI, 1)), seen(2, traits(SCIFI, 2)), seen(3, traits(SCIFI, 3)))
        val linked = order(listOf(candidate(10, traits(COMEDY, 9), seeds = listOf(id(2)))), h)
        assertEquals(Reason.Because("t2"), linked.single().reason)
        val maker = Traits(listOf(DRAMA), listOf(7), listOf(70), "Ana", 100, 1000)
        val byAna = history(*(1..3).map { seen(it, maker) }.toTypedArray())
        val r = order(listOf(candidate(10, maker)), byAna).single().reason
        assertTrue(r.toString(), r is Reason.Maker || r is Reason.Genre)
    }

    @Test
    fun aSavedTitleIsNotLikeItself() {
        val h = history(Seen(id(10), "c10", traits = traits(DRAMA, 1)))
        val marks = mapOf(id(10) to Mark("c10", MarkKind.SAVED, NOW))
        val r = order(listOf(candidate(10, traits(DRAMA, 1))), h, marks).single().reason
        assertFalse(r.toString(), r is Reason.Like)
    }

    @Test
    fun whatIsIgnoredDayAfterDaySinks() {
        val c = listOf(candidate(1, traits(DRAMA)), candidate(2, traits(DRAMA), rating = 6.9))
        assertEquals(1, order(c).first().candidate.e.id)
        val h = history(Seen(id(1), "c1", ignored = 3, traits = traits(DRAMA)))
        assertEquals(2, order(c, h).first().candidate.e.id)
    }

    private val many =
        (1..60).map {
            candidate(
                it,
                traits(listOf(DRAMA, COMEDY, SCIFI, HORROR)[it % 4], it),
                pkg = if (it % 3 == 0) "b" else "a",
                popularity = 1f - it / 60f,
            )
        }
    private val drama = history(*(101..104).map { seen(it, traits(DRAMA, 500)) }.toTypedArray())
    private val taste = Taste.of(drama, none, NOW, many.map { it.e.traits })

    private fun arranged(day: Long) = Ranker.arrange(Ranker.score(many, taste, drama), taste, day)

    private fun ids(l: List<Ranked>) = l.map { it.candidate.e.id }

    @Test
    fun noAppFillsTheRowAndNothingRepeats() {
        val row = arranged(3)
        assertEquals(Ranker.SHOWN, row.size)
        assertEquals(row.size, ids(row).toSet().size)
        assertTrue(
            row.windowed(3).take(20).none { w -> w.map { it.candidate.pkg }.toSet().size == 1 }
        )
    }

    @Test
    fun everySeventhIsSomethingElse() {
        val change = arranged(3)[6]
        assertEquals(Reason.Change, change.reason)
        assertFalse(DRAMA in change.candidate.e.traits.genres)
    }

    @Test
    fun theSameDayIsTheSameRowAndTheNextOneMostlyNew() {
        assertEquals(ids(arranged(3)), ids(arranged(3)))
        val today = ids(arranged(3)).take(12)
        val tomorrow = ids(arranged(4)).take(12)
        assertNotEquals(today, tomorrow)
        assertTrue("${today.intersect(tomorrow.toSet())}", today.count { it !in tomorrow } >= 8)
    }

    @Test
    fun oneAppOrNoTitlesIsFine() {
        val one = many.map { Candidate(it.e, "a") }
        assertEquals(40, Ranker.arrange(Ranker.score(one, taste), taste, 1).size)
        assertTrue(Ranker.arrange(emptyList(), taste, 1).isEmpty())
    }
}

class PickerTest {
    private fun ranked(
        n: Int,
        runtime: Int?,
        genre: Int = DRAMA,
        type: MediaType = MediaType.MOVIE,
    ) =
        Ranked(
            candidate(n, traits(genre, runtime = runtime), type = type),
            1f - n / 100f,
            Reason.None,
        )

    private val fresh =
        listOf(
            ranked(1, 150),
            ranked(2, 95),
            ranked(3, 90),
            ranked(4, 40, COMEDY, MediaType.TV),
            ranked(5, null),
            ranked(6, 80),
        )
    private val going = listOf(Started(id(90), 70), Started(id(91), 20))

    private fun pick(minutes: Int?, page: Int = 0, h: Titles = emptyMap()) =
        Picker.pick(going, fresh, minutes, page, h, 21).map {
            when (it) {
                is Pick.Continue -> it.started.id.id
                is Pick.New -> it.ranked.candidate.e.id
            }
        }

    @Test
    fun oneToContinueTheBestAndSomethingDifferent() {
        assertEquals(listOf(90, 2, 4), pick(120))
        assertEquals(listOf(90, 1, 4), pick(null))
        assertEquals(listOf(91, 4), pick(45))
    }

    @Test
    fun anotherThreeNeverRepeatAndThenItEnds() {
        assertEquals(listOf(91, 3, 6), pick(120, 1))
        assertEquals(emptyList<Int>(), pick(120, 2))
    }

    @Test
    fun theHabitOfTheHourOnlyTipsTheBalanceOnceItIsKnown() {
        fun evenings(n: Int) =
            history(
                Seen(
                    id(70, MediaType.TV),
                    "s",
                    slots = listOf(0, 0, 0, n),
                )
            )
        assertEquals(listOf(90, 2, 4), pick(120, h = evenings(3)))
        assertEquals(listOf(90, 4, 2), pick(120, h = evenings(12)))
    }
}

class EvaluationTest {
    @Test
    fun aRegularTasteShowsAndFewEventsProveNothing() {
        val scifi = (1..24).map { seen(it, traits(SCIFI, 1, 2), daysAgo = 60L - it) }
        val pool = (100..140).map { candidate(it, traits(COMEDY, it), popularity = 0.3f) }
        val played = scifi.map { candidate(it.id.id, it.traits) }
        val r = Evaluation.run(history(*scifi.toTypedArray()), played, pool)
        assertTrue(r.conclusive)
        assertTrue("${r.taste} ${r.plain}", r.taste > r.plain)
        assertTrue(r.tasteTop > 0.9f)
        assertFalse(Evaluation.run(emptyMap(), played, pool).conclusive)
    }
}
