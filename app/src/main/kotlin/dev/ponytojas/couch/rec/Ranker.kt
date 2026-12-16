package dev.ponytojas.couch.rec

import dev.ponytojas.couch.core.DailyMix
import dev.ponytojas.couch.data.TitleId
import dev.ponytojas.couch.tmdb.Enrichment

/** A title that could be recommended today. */
class Candidate(
    val e: Enrichment,
    /** The app it plays in. */
    val pkg: String,
    /** Watched titles TMDB recommends it for. */
    val seeds: List<TitleId> = emptyList(),
    /** 1 = the most popular of its list, towards 0 = the last; 0 when in none. */
    val popularity: Float = 0f,
    val trending: Boolean = false,
) {
    val id = TitleId(e.type, e.id)
}

/** Why a title is there: always what weighed most, never decoration. */
sealed interface Reason {
    /** TMDB recommends it for [title], which is being watched. */
    data class Because(val title: String) : Reason

    /** It is like [title], which the user liked. */
    data class Like(val title: String) : Reason

    /** By the same director or creator as [title]. */
    data class Maker(val name: String, val title: String) : Reason

    data class Genre(val id: Int) : Reason

    data object Trending : Reason

    data object Acclaimed : Reason

    /** On purpose not like the rest. */
    data object Change : Reason

    /** Popular in its app: nothing worth saying. */
    data object None : Reason
}

class Ranked(val candidate: Candidate, val score: Float, val reason: Reason)

/** Scores the day's candidates against the taste and puts them in a varied order. */
object Ranker {
    const val SHOWN = 40

    /** Best first. [appShare]: how much of the watching happens in each app, 0..1. */
    fun score(
        candidates: List<Candidate>,
        taste: Taste,
        history: Titles = emptyMap(),
        appShare: Map<String, Float> = emptyMap(),
    ): List<Ranked> {
        val weights = taste.evidence.associate { it.id to it }
        return candidates
            .distinctBy { it.id }
            .map { c -> one(c, taste, weights, history[c.id]?.ignored ?: 0, appShare[c.pkg] ?: 0f) }
            .sortedByDescending { it.score }
    }

    private fun one(
        c: Candidate,
        taste: Taste,
        weights: Map<TitleId, Evidence>,
        ignored: Int,
        share: Float,
    ): Ranked {
        val t = c.e.traits
        val fit = 0.40f * taste.fit(t)
        val near = taste.nearest(t, c.id)
        val like = 0.30f * (near?.second ?: 0f)
        val seed =
            c.seeds.mapNotNull { weights[it] }.filter { it.weight > 0f }.maxByOrNull { it.weight }
        val link = 0.30f * (seed?.weight ?: 0f).coerceAtMost(1f)
        val quality = quality(c.e)
        val k = taste.confidence
        val own = 0.25f + 0.45f * k
        val general = 0.75f - 0.45f * k
        val score =
            own * (fit + like + link) +
                general * (0.55f * quality + 0.45f * c.popularity) +
                0.05f * share - minOf(0.30f, 0.06f * ignored)
        val parts =
            listOf(
                own * link to { Reason.Because(seed!!.title) },
                own * like to { nearReason(c, near!!.first) },
                own * fit to { genreReason(c, taste) },
                general * 0.45f * c.popularity to
                    {
                        if (c.trending) Reason.Trending else Reason.None
                    },
                general * 0.55f * quality to
                    {
                        if (acclaimed(c.e)) Reason.Acclaimed else Reason.None
                    },
            )
        val best = parts.filter { it.first > 0f }.maxByOrNull { it.first }
        return Ranked(c, score, best?.second?.invoke() ?: Reason.None)
    }

    private fun nearReason(c: Candidate, near: Evidence): Reason {
        val maker = c.e.traits.maker
        return if (maker != null && c.e.traits.makerId == near.traits.makerId)
            Reason.Maker(maker, near.title)
        else Reason.Like(near.title)
    }

    private fun genreReason(c: Candidate, taste: Taste): Reason =
        taste.topGenres
            .take(TOP_GENRES)
            .firstOrNull { it in c.e.traits.genres }
            ?.let { Reason.Genre(it) } ?: Reason.None

    /** 0..1: the rating, drawn towards the average while few have voted. */
    fun quality(e: Enrichment): Float {
        val votes = e.traits.votes.toFloat()
        val rating = (e.rating ?: PRIOR_RATING).toFloat()
        val sure = (votes * rating + PRIOR_VOTES * PRIOR_RATING.toFloat()) / (votes + PRIOR_VOTES)
        return ((sure - 5f) / 3.5f).coerceIn(0f, 1f)
    }

    private fun acclaimed(e: Enrichment) =
        (e.rating ?: 0.0) >= ACCLAIMED && e.traits.votes >= ACCLAIMED_VOTES

    /**
     * [day]'s order of [ranked] (best first): another third of the best every day, no run of one
     * app, seed or kind of title, and now and then something different.
     */
    fun arrange(ranked: List<Ranked>, taste: Taste, day: Long, count: Int = SHOWN): List<Ranked> {
        val mix = DailyMix.order(ranked.take(POOL), day, PER_DAY)
        // Today's share first; the others only when it runs out or would repeat an app too much.
        val today = mix.take(PER_DAY).mapTo(HashSet()) { it.candidate.id }
        val pool = (mix + ranked.drop(POOL)).toMutableList()
        val out = ArrayList<Ranked>()
        val usual = taste.topGenres.take(TOP_GENRES).toSet()
        while (pool.isNotEmpty() && out.size < count) {
            val own = pool.filter { it.candidate.id in today }
            val window =
                own.filter { allowed(it, out) }
                    .ifEmpty { pool.filter { allowed(it, out) }.take(PER_DAY) }
                    .ifEmpty { pool.take(PER_DAY) }
            val change =
                if (usual.isNotEmpty() && out.size % CHANGE_EVERY == CHANGE_EVERY - 1)
                    pool
                        .filter { r ->
                            val g = r.candidate.e.traits.genres
                            g.isNotEmpty() && g.none { it in usual } && allowed(r, out)
                        }
                        .maxByOrNull { quality(it.candidate.e) }
                else null
            val next =
                change
                    ?: window.maxBy { r ->
                        r.score - REPEAT * likeRecent(r, out, taste)
                    }
            pool.remove(next)
            out += if (change == null) next else Ranked(next.candidate, next.score, Reason.Change)
        }
        return out
    }

    private fun allowed(r: Ranked, out: List<Ranked>): Boolean {
        val apps = out.takeLast(APP_RUN)
        if (apps.size == APP_RUN && apps.all { it.candidate.pkg == r.candidate.pkg }) return false
        val because = (r.reason as? Reason.Because) ?: return true
        return out.takeLast(SEED_SPAN - 1).count { it.reason == because } < SEED_MAX
    }

    private fun likeRecent(r: Ranked, out: List<Ranked>, taste: Taste): Float =
        out.takeLast(RECENT).maxOfOrNull {
            taste.similarity(r.candidate.e.traits, it.candidate.e.traits)
        } ?: 0f

    private const val PRIOR_VOTES = 200f
    private const val PRIOR_RATING = 6.5
    private const val ACCLAIMED = 7.8
    private const val ACCLAIMED_VOTES = 500
    private const val TOP_GENRES = 3
    private const val PER_DAY = 16
    private const val POOL = PER_DAY * 3

    private const val RECENT = 5
    private const val REPEAT = 0.25f
    private const val CHANGE_EVERY = 7
    private const val APP_RUN = 2
    private const val SEED_SPAN = 8
    private const val SEED_MAX = 2
}
