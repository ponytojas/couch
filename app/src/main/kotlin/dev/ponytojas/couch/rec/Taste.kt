package dev.ponytojas.couch.rec

import dev.ponytojas.couch.data.Mark
import dev.ponytojas.couch.data.MarkKind
import dev.ponytojas.couch.data.Marks
import dev.ponytojas.couch.data.TitleId
import dev.ponytojas.couch.tmdb.MediaType
import dev.ponytojas.couch.tmdb.Traits
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/** One title that says something about the taste: [weight] > 0 liked, < 0 not. */
class Evidence(val id: TitleId, val title: String, val traits: Traits, val weight: Float)

/**
 * The taste behind the history and the marks, as it stands now. The nearest liked title counts as
 * well as the average: several people share this TV, and an average of two tastes is nobody's.
 */
class Taste(val evidence: List<Evidence>, private val idf: (Int) -> Float) {
    private val liked = evidence.filter { it.weight > 0f }

    /** How much is known, 0 (nothing: go by what is good and popular) to 1. */
    val confidence: Float =
        (liked.sumOf { it.weight.toDouble() } / FULL_CONFIDENCE).toFloat().coerceAtMost(1f)

    private val genres = profile { it.genres.associateWith { 1f } }
    private val keywords = profile { t -> t.keywords.associateWith { idf(it) } }
    private val people = profile { it.people.associateWith { 1f } }

    /** The genres that weigh most, best first. */
    val topGenres: List<Int> =
        genres.entries.filter { it.value > 0f }.sortedByDescending { it.value }.map { it.key }

    /** -1..1: how [t] fits the whole profile. */
    fun fit(t: Traits): Float =
        blend(
            cosine(t.genres.associateWith { 1f }, genres),
            cosine(t.keywords.associateWith { idf(it) }, keywords),
            cosine(t.people.associateWith { 1f }, people),
        )

    /**
     * The liked title (other than [self]) closest to [t] and how close, 0..1, weighed by how liked
     * it is.
     */
    fun nearest(t: Traits, self: TitleId? = null): Pair<Evidence, Float>? =
        liked
            .filter { it.id != self }
            .map { it to it.weight.coerceAtMost(1f) * similarity(t, it.traits) }
            .maxByOrNull { it.second }
            ?.takeIf { it.second > 0f }

    /** 0..1: how alike two titles are. */
    fun similarity(a: Traits, b: Traits): Float =
        blend(
            cosine(a.genres.associateWith { 1f }, b.genres.associateWith { 1f }),
            cosine(a.keywords.associateWith { idf(it) }, b.keywords.associateWith { idf(it) }),
            cosine(a.people.associateWith { 1f }, b.people.associateWith { 1f }),
        )

    private fun profile(of: (Traits) -> Map<Int, Float>): Map<Int, Float> {
        val out = HashMap<Int, Float>()
        for (e in evidence) {
            val v = of(e.traits)
            val n = norm(v)
            if (n == 0f) continue
            for ((k, x) in v) out[k] = (out[k] ?: 0f) + e.weight * x / n
        }
        return out
    }

    /** Unknown fields (null) leave their share to the others. */
    private fun blend(genre: Float?, keyword: Float?, person: Float?): Float {
        var sum = 0f
        var share = 0f
        for ((v, w) in listOf(genre to GENRE, keyword to KEYWORD, person to PEOPLE)) {
            if (v == null) continue
            sum += v * w
            share += w
        }
        return if (share == 0f) 0f else sum / share
    }

    private fun cosine(a: Map<Int, Float>, b: Map<Int, Float>): Float? {
        val n = norm(a) * norm(b)
        if (n == 0f) return null
        return a.entries.sumOf { (k, x) -> (x * (b[k] ?: 0f)).toDouble() }.toFloat() / n
    }

    private fun norm(v: Map<Int, Float>) = sqrt(v.values.sumOf { (it * it).toDouble() }).toFloat()

    companion object {
        private const val GENRE = 0.50f
        private const val KEYWORD = 0.35f
        private const val PEOPLE = 0.15f

        /** This much liked evidence (three films watched to the end) makes the taste sure. */
        private const val FULL_CONFIDENCE = 3f
        private const val WATCH_HALF_LIFE = 60f
        private const val MARK_HALF_LIFE = 180f
        private const val GIVEN_UP_DAYS = 21f
        private const val FINISHED = 0.9f
        private const val STARTED = 0.25f

        /** [others]: more titles to tell rare keywords from common ones (today's candidates). */
        fun of(
            history: Titles,
            marks: Marks,
            now: Long,
            others: List<Traits> = emptyList(),
        ): Taste {
            val evidence =
                history.values.mapNotNull { s ->
                    val w = weight(s, marks[s.id], now)
                    if (w == 0f || s.traits.genres.isEmpty()) null
                    else Evidence(s.id, s.title, s.traits, w)
                }
            val docs = evidence.map { it.traits } + others
            val seen = HashMap<Int, Int>()
            docs.forEach { t -> t.keywords.forEach { seen[it] = (seen[it] ?: 0) + 1 } }
            val n = docs.size
            return Taste(evidence) { k -> 1f + ln((n + 1f) / ((seen[k] ?: 0) + 1f)) }
        }

        /** What one title says about the taste: -1..1, fading with time. */
        fun weight(s: Seen, mark: Mark?, now: Long): Float {
            if (mark?.kind == MarkKind.DISMISSED) return -0.8f * fade(now - mark.at, MARK_HALF_LIFE)
            val watching = if (s.last == 0L) 0f else watching(s, now)
            val marked =
                when (mark?.kind) {
                    MarkKind.SAVED -> 0.5f * fade(now - mark.at, MARK_HALF_LIFE)
                    MarkKind.SEEN -> 0.3f * fade(now - mark.at, MARK_HALF_LIFE)
                    else -> 0f
                }
            // A mark is the user's own word: it is not undone by having stopped halfway.
            return if (marked > 0f) maxOf(marked, watching)
            else if (watching != 0f) watching else if (s.opened > 0) OPENED else 0f
        }

        private fun watching(s: Seen, now: Long): Float {
            val idle = (now - s.last) / History.DAY_MS.toFloat()
            val w =
                if (s.id.type == MediaType.TV) {
                    if (s.days <= 1 && idle >= GIVEN_UP_DAYS) -0.3f
                    else minOf(1f, 0.4f + 0.15f * s.days)
                } else
                    when {
                        s.progress >= FINISHED -> 1f
                        s.progress >= STARTED -> 0.6f
                        idle >= GIVEN_UP_DAYS -> -0.3f
                        else -> 0.3f
                    }
            return w * fade(now - s.last, WATCH_HALF_LIFE)
        }

        private const val OPENED = 0.2f

        private fun fade(ms: Long, halfLifeDays: Float): Float =
            0.5f.pow(ms.coerceAtLeast(0L) / History.DAY_MS.toFloat() / halfLifeDays)
    }
}
