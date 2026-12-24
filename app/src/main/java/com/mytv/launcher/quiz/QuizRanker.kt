package com.mytv.launcher.quiz

import com.mytv.launcher.ang.AngItem
import com.mytv.launcher.ang.WhereToWatch
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.ln
import kotlin.random.Random

/** Whose taste counts, and what they've seen. */
data class Household(
    val providers: List<WhereToWatch.Provider>,
    val seen: Seen,
    /** Saved with "Watch later". */
    val later: List<AngItem> = emptyList(),
    /** "More like what you liked": titles, and how strongly each is recommended / warned off. */
    val recs: List<AngItem> = emptyList(),
    val liked: Map<String, Int> = emptyMap(),
    val disliked: Map<String, Int> = emptyMap(),
    /** Title key → where and when it landed on streaming (TVmaze, Watchmode). */
    val landed: Map<String, Landing> = emptyMap(),
    /** Title key → what IMDb, Rotten Tomatoes and Metacritic say. */
    val critics: Map<String, Critics> = emptyMap(),
) {
    val laterKeys: Set<String> = later.map { it.key }.toSet()
}

/** One suggestion: the title (labelled with your app) and why it's here. */
data class Pick(val item: AngItem, val facts: String, val why: List<String>, val scores: String = "")

/** Decides what fits the answers. No network: everything here is unit-tested. */
class QuizRanker(private val a: Answers, private val home: Household, private val today: LocalDate, private val seed: Int = 0) {
    val wantsMovies: Boolean get() = a.movies
    val wantsShows: Boolean get() = a.shows

    private val abroad = a.one(Q.LANGUAGE) == "foreign"

    private class Mood(val plus: Set<Int>, val minus: Set<Int>, val words: List<String>, val why: String)

    private val mood: Mood? = when (a.one(Q.MOOD)) {
        "laugh" -> Mood(setOf(35, 10764), setOf(18, 27, 10752, 10768), listOf("sitcom", "parody", "satire", "buddy", "stand-up", "absurd"), "Good for a laugh")
        "feelgood" -> Mood(setOf(35, 10749, 10751, 10402), setOf(27, 53, 80, 10752, 10768), listOf("feel-good", "friendship", "inspir", "hopeful", "underdog"), "Feel-good")
        "cozy" -> Mood(setOf(35, 10751, 10749), setOf(27, 53, 10752, 10768, 28), listOf("small town", "cozy", "cooking", "christmas", "holiday", "comforting"), "Cozy")
        "edge" -> Mood(setOf(53, 80, 28, 27, 9648, 10759), setOf(35, 10751), listOf("suspense", "survival", "heist", "conspiracy", "serial killer", "tense"), "Edge of your seat")
        "mind" -> Mood(setOf(878, 9648, 10765, 99), setOf(10764), listOf("twist", "time travel", "time loop", "dystopia", "psychological", "philosoph", "artificial intelligence"), "A brain-bender")
        "cry" -> Mood(setOf(18, 10749), setOf(35, 28, 10764), listOf("grief", "loss of", "tearjerker", "terminal", "dying", "tragic", "tragedy"), "Bring tissues")
        else -> null
    }

    private fun touches(i: AngItem, ids: Set<Int>) = i.genres.count { it in ids }

    /** Fits as far as a list entry can tell. */
    fun mayFit(i: AngItem): Boolean =
        i !in home.seen && QuizTmdb.ANIMATION !in i.genres && (if (i.isMovie) a.movies else a.shows) &&
            a.all(Q.NOPE).none { n -> touches(i, Quiz.nopes[n].orEmpty()) > 0 } &&
            genreFits(i, null)

    private fun genreFits(i: AngItem, keywords: Set<String>?): Boolean = a.wants.isEmpty() || a.wants.any { (g, _) -> inGenre(g, i, keywords) }

    private fun inGenre(g: Genre, i: AngItem, keywords: Set<String>?) =
        touches(i, g.ids(i.isMovie).toSet()) > 0 || g.keywords(i.isMovie).any { w -> keywords == null || w in keywords }

    /** The exact kind asked for ("dating show"), or a genre where any kind goes. */
    fun exact(d: Details): Boolean = a.wants.isEmpty() || a.wants.any { (g, subs) ->
        inGenre(g, d.item, d.keywords) && (subs.isEmpty() || subs.any { it.matches(d.item, d.keywords) })
    }

    /** Fits for real, from its own page: kind, genre, age, language, length (films), and on one of your apps now. */
    fun fits(d: Details): Boolean {
        val i = d.item
        if (!mayFit(i) || !genreFits(i, d.keywords)) return false
        if (!i.isMovie && a.mini != d.miniseries && a.one(Q.KIND) != "mix") return false
        if (a.one(Q.LANGUAGE) == "en" && d.language != "en" || a.one(Q.LANGUAGE) == "foreign" && d.language == "en") return false
        if (!QuizTmdb.worthReading(i.isMovie, d.language, i.popularity, d.votes)) return false
        if (d.keywords.any { it in cartoons }) return false
        if (service(d) == null) return false
        val range = Quiz.dates(a, today)
        // Just landed on an app, and not some old film that came back.
        val arrived = a.one(Q.AGE) == "new" && home.landed[i.key]?.let { it.date in range } == true && i.date?.isAfter(today.minusYears(1)) == true
        val dateFits = arrived || i.date != null && i.date in range ||
            i.isMovie && a.one(Q.AGE) == "new" && (d.digital?.let { it in range } == true ||
                i.date != null && i.date in today.minusDays(Quiz.CINEMA_DAYS)..today)
        if (!dateFits) return false
        val minutes = Quiz.minutes(a, true)
        return !(i.isMovie && minutes != null && d.minutes != null && d.minutes !in minutes)
    }

    /** The app it's on, or for something this new, the app whose network made it (listings can lag a day or so). */
    fun service(d: Details): String? =
        home.providers.firstOrNull { p -> p.tmdbIds.any { it in d.providerIds } }?.name
            ?: home.providers.firstOrNull { p -> p.tmdbNetworks.any { it in d.networkIds } }?.name
                ?.takeIf { d.providerIds.isEmpty() && d.item.date?.let { ChronoUnit.DAYS.between(it, today) in 0..14 } == true }
            ?: home.landed[d.item.key]?.service?.takeIf { s -> home.providers.any { it.name == s } }

    /** How well a title fits. [d] adds length, seasons and keywords once its page has loaded. */
    fun score(c: Candidate, d: Details? = null, duels: List<Duel> = emptyList()): Double {
        val i = c.item
        val buzz = ln(1.0 + i.popularity)
        // A 9.0 from five people isn't a 9.0.
        val quality = (i.voteAverage - 6.5) * c.votes / (c.votes + 60.0)
        var s = 0.4 * buzz + 0.8 * quality
        when (a.one(Q.BUZZ)) {
            "hot" -> s += 0.6 * buzz
            "gem" -> s += quality - 0.5 * buzz
            "best" -> s += 1.2 * quality
        }
        if (c.language != "en" && !abroad) s -= 1.5
        mood?.let { m ->
            s += 1.3 * touches(i, m.plus).coerceAtMost(2) - 1.4 * touches(i, m.minus)
            if (d != null) s += 0.8 * m.words.count { w -> d.keywords.any { it.contains(w) } }.coerceAtMost(2)
        }
        when (a.one(Q.FOCUS)) {
            "phone" -> s += 0.8 * touches(i, setOf(35, 10764)) - 0.9 * touches(i, setOf(9648, 10765, 878)) - if (c.language != "en") 3.0 else 0.0
            "locked" -> s += 0.6 * touches(i, setOf(18, 9648, 878, 53)) - 1.5 * touches(i, setOf(10764))
        }
        when (a.one(Q.DARK)) {
            "light" -> s += 0.6 * touches(i, setOf(35, 10751)) - 1.6 * touches(i, setOf(27, 53, 80, 10752, 10768))
            "dark" -> s += 0.9 * touches(i, setOf(27, 53, 80, 9648, 10752, 10768)).coerceAtMost(2) - 1.4 * touches(i, setOf(35, 10751))
        }
        val taste = ln(1.0 + (home.liked[i.key] ?: 0)) - 1.2 * ln(1.0 + (home.disliked[i.key] ?: 0))
        s += when (a.one(Q.FAMILIAR)) { "more" -> 2.0 * taste; "fresh" -> -0.6 * taste.coerceAtLeast(0.0); else -> 0.9 * taste }
        if (i.key in home.laterKeys) s += 1.5
        if (a.one(Q.AGE) == "new") i.date?.let { s += 1.5 * (1 - ChronoUnit.DAYS.between(it, today).coerceIn(0, Quiz.NEW_DAYS) / Quiz.NEW_DAYS.toDouble()) }
        if (d != null) {
            val want = Quiz.minutes(a, i.isMovie)
            if (want != null && d.minutes != null) s += if (d.minutes in want) 1.5 else -3.0
            if (!i.isMovie) s += when (a.one(Q.COMMIT)) {
                "one" -> if (d.seasons == 1) 1.5 else -3.0
                "few" -> if (d.seasons in 2..4) 1.5 else -3.0
                "many" -> if (d.seasons >= 5) 1.5 else -3.0
                "done" -> if (d.ended) 1.5 else -4.0
                else -> 0.0
            }
        }
        // The exact kind of show beats a slightly better one of another kind.
        if (a.wants.any { it.second.isNotEmpty() } && (if (d != null) exact(d) else c.exact)) s += 4.0
        home.critics[i.key]?.average?.let { s += 0.7 * (it - 6.5) }
        duels.forEach { s += it.pull(i) }
        // A little luck, so the same answers don't always give the same night.
        return s + 0.9 * Random(seed * 31 + i.key.hashCode()).nextDouble()
    }

    /** Two titles to choose between: a front runner and the strongest one that's quite different from it. */
    fun faceOff(ranked: List<AngItem>, used: Set<String>): List<AngItem> {
        val left = ranked.filter { it.key !in used }.take(14)
        val first = left.firstOrNull() ?: return emptyList()
        val second = left.drop(1).minByOrNull { likeness(first, it) + 0.02 * left.indexOf(it) } ?: return emptyList()
        return listOf(first, second)
    }

    /** Best first, but not five of the same thing; a mix always has films and shows if both fit. */
    fun choose(scored: List<Pair<Details, Double>>, n: Int = 5): List<Pick> {
        // Enough of exactly what you asked for? Then nothing else.
        val spotOn = scored.filter { exact(it.first) }
        val left = (if (spotOn.size >= 3) spotOn else scored).sortedByDescending { it.second }.toMutableList()
        val out = mutableListOf<Details>()
        while (out.size < n && left.isNotEmpty()) {
            val lonely = a.one(Q.KIND) == "mix" && out.size >= n - 2 && out.map { it.item.isMovie }.distinct().size == 1
            // Mainly English: one foreign hit at most, unless that's what you asked for.
            val enough = !abroad && out.any { it.language != "en" }
            val open = left.filter { !enough || it.first.language == "en" }.ifEmpty { left }
            val pool = open.filter { !lonely || it.first.item.isMovie != out[0].item.isMovie }.ifEmpty { open }
            val best = pool.maxBy { (d, s) -> s - 0.9 * out.sumOf { likeness(it.item, d.item) } }
            out += best.first
            left -= best
        }
        return out.map(::pick)
    }

    fun pick(d: Details): Pick {
        val app = service(d)
        val i = d.item
        val landed = home.landed[i.key]
        val since = (landed?.date ?: if (i.isMovie) d.digital ?: i.date else i.date)?.let { ChronoUnit.DAYS.between(it, today) }
        val out = if (landed != null) "Landed" else "Out"
        val length = d.minutes?.let { if (it >= 60) "${it / 60}h" + (if (it % 60 > 0) " ${it % 60}m" else "") else "${it}m" }
        val facts = listOfNotNull(
            i.date?.year?.toString(), app,
            when { i.isMovie -> "Movie"; d.miniseries -> "Mini-series"; d.seasons > 0 -> "${d.seasons} season" + if (d.seasons == 1) "" else "s"; else -> "Show" },
            length?.let { if (i.isMovie) it else "$it episodes" },
        ).joinToString(" · ")
        val why = listOfNotNull(
            when (since) { 0L -> "$out today"; 1L -> "$out yesterday"; in 2L..7L -> "$out this week"; else -> null },
            a.wants.flatMap { (g, subs) -> if (inGenre(g, i, d.keywords)) subs else emptyList() }.firstOrNull { it.matches(i, d.keywords) }?.option?.label,
            "On the Watch Later list".takeIf { i.key in home.laterKeys },
            "Like your favourites".takeIf { (home.liked[i.key] ?: 0) >= 3 },
            mood?.why?.takeIf { touches(i, mood.plus) > 0 && touches(i, mood.minus) == 0 },
            "Hidden gem".takeIf { a.one(Q.BUZZ) == "gem" && d.votes < 1500 && i.voteAverage >= 7 },
            "Highly rated".takeIf { i.voteAverage >= 8 && d.votes >= 200 },
            "Finished, no cliffhangers".takeIf { a.one(Q.COMMIT) == "done" && d.ended },
        )
        return Pick(
            i.copy(service = app, detail = listOfNotNull(i.date?.year?.toString(), app).joinToString(" · "), badge = if (since != null && since in 0..Quiz.NEW_DAYS && i.date?.isAfter(today.minusYears(1)) == true) "New" else null),
            facts, why.take(2), home.critics[i.key]?.text.orEmpty(),
        )
    }

    companion object {
        /** Tags of animation TMDB didn't file under that genre. */
        private val cartoons = setOf("anime", "adult animation", "animation")

        /** 0 (nothing in common) to 1 (same genres). */
        fun likeness(x: AngItem, y: AngItem): Double {
            val both = (x.genres + y.genres).toSet()
            return if (both.isEmpty()) 0.0 else x.genres.count { it in y.genres }.toDouble() / both.size + if (x.isMovie == y.isMovie) 0.1 else 0.0
        }
    }
}

/** A face-off you answered; [winner] null = neither. Pulls similar titles up and unlike ones down. */
data class Duel(val shown: List<AngItem>, val winner: String?) {
    fun pull(i: AngItem): Double = shown.sumOf { s ->
        val like = QuizRanker.likeness(s, i)
        val same = if (s.key == i.key) 1.5 else 0.0
        when (winner) { s.key -> 1.6 * like + same; null -> -1.0 * like - same; else -> -0.8 * like - same / 2 }
    }.let { if (abs(it) < 1e-9) 0.0 else it }
}
