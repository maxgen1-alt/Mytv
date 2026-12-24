package com.mytv.launcher.quiz

import com.mytv.launcher.ang.AngDiscovery
import com.mytv.launcher.ang.AngGuideBuilder
import com.mytv.launcher.ang.AngItem
import com.mytv.launcher.ang.Rated
import com.mytv.launcher.ang.Rating
import com.mytv.launcher.ang.WhereToWatch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** A title in the running, from a TMDB list. */
data class Candidate(
    val item: AngItem,
    val votes: Int,
    val language: String,
    /** Came from a list for the exact kind asked for ("dating shows"). */
    val exact: Boolean = false,
)

/** What a title's own TMDB page adds: how long, how many seasons, and where it streams right now. */
data class Details(
    val item: AngItem,
    val votes: Int,
    val language: String,
    /** Film length, or a typical episode. */
    val minutes: Int?,
    val seasons: Int,
    val miniseries: Boolean,
    val ended: Boolean,
    val keywords: Set<String>,
    val providerIds: Set<Int>,
    val networkIds: Set<Int>,
    /** US digital release (films): when it could first be streamed at home. */
    val digital: LocalDate?,
    val imdbId: String?,
)

/** Everything you (or you and Ang) have already seen: never suggested. */
class Seen(ratings: List<Rated>, inProgress: Collection<String> = emptyList()) {
    // "Watch later" isn't seen; everything else you've said something about is.
    private val seen = ratings.filter { it.rating != Rating.WANT }
    private val keys = seen.map { it.key }.toSet()
    // Imported and older ratings may have another id, so match by name too, films and shows apart.
    private val titles = seen.filter { it.title.isNotBlank() }.map { name(it.title, it.isMovie) }.toSet() +
        inProgress.filter { it.isNotBlank() }.flatMap { listOf(name(it, true), name(it, false)) }

    operator fun contains(i: AngItem) = i.key in keys || name(i.title, i.isMovie) in titles

    private fun name(title: String, isMovie: Boolean) = (if (isMovie) "m:" else "t:") + AngGuideBuilder.normalize(title)
}

/** TMDB queries and parsers for the quiz. */
object QuizTmdb {
    const val ANIMATION = 16
    /** Animation, kids, news, soaps, talk shows: never a pick. */
    private val noShows = listOf(ANIMATION, 10762, 10763, 10766, 10767)
    private val abroad = listOf("ko", "es", "fr", "he", "de", "it", "da", "ja")

    /**
     * Not in English? Then only a hit the size of Money Heist, Fauda or Campus Drivers. Those three
     * were at 26-27 on TMDB's popularity in December 2026 (its top 2,000 shows); films score lower.
     * Votes keep the classics in once the buzz fades.
     */
    fun worthReading(isMovie: Boolean, language: String, popularity: Double, votes: Int): Boolean =
        language == "en" || popularity >= (if (isMovie) 10.0 else 20.0) || votes >= (if (isMovie) 3000 else 1000)

    private const val ENGLISH = "&with_original_language=en"

    data class Query(
        val isMovie: Boolean,
        val params: String,
        /** For the exact kind asked for; false = the whole genre, as a backup. */
        val exact: Boolean = false,
        /** Any language, next to the English lists: only there for the foreign hits. */
        val hits: Boolean = false,
    )

    /** The lists matching the answers. [keyword]: TMDB keyword name → id. [blocked]: keyword ids never shown. */
    fun queries(
        a: Answers,
        today: LocalDate,
        providers: List<WhereToWatch.Provider>,
        keyword: (String) -> Int?,
        blocked: List<Int> = emptyList(),
    ): List<Query> = listOfNotNull(true.takeIf { a.movies }, false.takeIf { a.shows }).flatMap { isMovie ->
        fun genres(ids: List<Int>) = "&with_genres=${ids.joinToString("|")}".takeIf { ids.isNotEmpty() }
        fun words(names: List<String>) = names.mapNotNull(keyword).distinct().takeIf { it.isNotEmpty() }?.let { "&with_keywords=${it.joinToString("|")}" }
        // TMDB requires genres AND keywords together, so each gets its own list.
        val kinds = a.wants.filter { it.second.isNotEmpty() && it.first.exists(isMovie) }.mapNotNull { (g, subs) ->
            words(subs.flatMap { it.keywords })?.let { genres(g.ids(isMovie)).orEmpty() + it }
        }
        // Kinds TMDB also files as a genre of their own (rom-com = comedy + romance): "," is AND.
        val crossed = a.wants.filter { it.first.exists(isMovie) }.flatMap { (g, subs) ->
            subs.flatMap { it.genres }.distinct().flatMap { x -> g.ids(isMovie).filter { it != x }.map { "&with_genres=$it,$x" } }.take(4)
        }
        val whole = listOfNotNull(
            genres(a.wants.flatMap { it.first.ids(isMovie) }.distinct()),
            words(a.wants.flatMap { it.first.keywords(isMovie) }),
        )
        val groups: List<Pair<String, Boolean>> = when {
            a.wants.isEmpty() -> listOf("" to false)
            else -> (kinds + crossed).map { it to true } + whole.map { it to false }
        }
        val languages = when (a.one(Q.LANGUAGE)) {
            "en" -> listOf(ENGLISH)
            "foreign" -> abroad.map { "&with_original_language=$it" }
            else -> listOf(ENGLISH, "")
        }
        val common = "include_adult=false&language=en-US&without_genres=${(if (isMovie) listOf(ANIMATION) else noShows).joinToString("|")}" +
            (if (blocked.isNotEmpty()) "&without_keywords=${blocked.joinToString("|")}" else "") +
            (if (!isMovie) (if (a.mini) "&with_type=2" else if (a.one(Q.KIND) == "show") "&with_type=0|3|4" else "") else "") +
            (if (isMovie) Quiz.minutes(a, true)?.let { "&with_runtime.gte=${it.first}&with_runtime.lte=${it.last}" }.orEmpty() else "")
        val onApps = "&watch_region=US&with_watch_monetization_types=flatrate" +
            "&with_watch_providers=${providers.flatMap { it.tmdbIds }.distinct().joinToString("|")}"
        val r = Quiz.dates(a, today)
        val sources = when {
            // Brand-new films: out digitally in the last weeks, or in cinemas lately and already on your apps.
            isMovie && a.one(Q.AGE) == "new" -> listOf(
                "$onApps&region=US&with_release_type=4&release_date.gte=${r.start}&release_date.lte=${r.endInclusive}",
                "$onApps&primary_release_date.gte=${today.minusDays(Quiz.CINEMA_DAYS)}&primary_release_date.lte=$today",
            )
            isMovie -> listOf("$onApps&primary_release_date.gte=${r.start}&primary_release_date.lte=${r.endInclusive}")
            // Brand-new shows also by network: on release day TMDB may not list the app yet, but it knows who made it.
            a.one(Q.AGE) == "new" -> listOf(
                "$onApps&first_air_date.gte=${r.start}&first_air_date.lte=${r.endInclusive}",
                "&with_networks=${providers.flatMap { it.tmdbNetworks }.distinct().joinToString("|")}" +
                    "&first_air_date.gte=${r.start}&first_air_date.lte=${r.endInclusive}",
            )
            else -> listOf("$onApps&first_air_date.gte=${r.start}&first_air_date.lte=${r.endInclusive}")
        }
        sources.flatMap { s -> groups.flatMap { (g, exact) -> languages.map { l -> Query(isMovie, common + s + g + l, exact, hits = l.isEmpty()) } } }
    }

    private fun path(q: Query, sort: String, page: Int) = "/discover/${if (q.isMovie) "movie" else "tv"}?${q.params}$sort&page=$page"

    /** The pages to fetch for a list: by buzz, rating or both. [seed] varies the deeper page between quizzes. */
    fun pages(q: Query, a: Answers, seed: Int): List<String> {
        val popular = "&sort_by=popularity.desc"
        if (q.hits) return listOf(path(q, popular, 1), path(q, popular, 2))
        if (a.one(Q.AGE) == "new") {
            // No minimum number of votes: something that came out today has none.
            val newest = "&sort_by=" + (if (q.isMovie) "primary_release_date.desc" else "first_air_date.desc")
            return listOf(path(q, popular, 1), path(q, popular, 2), path(q, newest, 1))
        }
        // A backup list next to the exact ones: a page is plenty.
        if (!q.exact && a.wants.any { it.second.isNotEmpty() }) return listOf(path(q, popular, 1))
        if (a.one(Q.LANGUAGE) == "foreign") return listOf(path(q, popular, 1), path(q, "&sort_by=vote_count.desc", 1))
        return when (a.one(Q.BUZZ)) {
            "hot" -> (1..3).map { path(q, popular, it) }
            "gem" -> (1..4).map { path(q, "&sort_by=vote_average.desc&vote_count.gte=40&vote_count.lte=1200", it) }
            "best" -> (1..3).map { path(q, "&sort_by=vote_average.desc&vote_count.gte=400", it) }
            else -> listOf(path(q, popular, 1), path(q, popular, 2), path(q, popular, 3 + Math.floorMod(seed, 4)), path(q, "&sort_by=vote_average.desc&vote_count.gte=300", 1))
        }
    }

    fun countPath(q: Query) = path(q, "", 1)
    fun parseCount(json: String): Int = JSONObject(json).optInt("total_results")

    fun parseList(json: String, isMovie: Boolean): List<Candidate> =
        (JSONObject(json).optJSONArray("results") ?: JSONArray()).objects().mapNotNull { o ->
            if (o.optBoolean("adult")) return@mapNotNull null
            val genres = o.optJSONArray("genre_ids")?.let { a -> (0 until a.length()).map { a.optInt(it) } }.orEmpty()
            if (ANIMATION in genres || !isMovie && genres.any { it in noShows }) return@mapNotNull null
            // No poster is almost always an empty page somebody just added.
            if (o.text("poster_path") == null) return@mapNotNull null
            val c = Candidate(item(o, isMovie, genres) ?: return@mapNotNull null, o.optInt("vote_count"), o.optString("original_language"))
            c.takeIf { worthReading(isMovie, c.language, c.item.popularity, c.votes) }
        }

    fun detailsPath(id: Long, isMovie: Boolean) =
        "/${if (isMovie) "movie" else "tv"}/$id?language=en-US&append_to_response=keywords,watch/providers,external_ids" + if (isMovie) ",release_dates" else ""

    fun parseDetails(json: String, isMovie: Boolean): Details? {
        val o = JSONObject(json)
        val genres = (o.optJSONArray("genres") ?: JSONArray()).objects().map { it.optInt("id") }
        val words = o.optJSONObject("keywords")?.let { it.optJSONArray("keywords") ?: it.optJSONArray("results") } ?: JSONArray()
        val flatrate = o.optJSONObject("watch/providers")?.optJSONObject("results")?.optJSONObject("US")?.optJSONArray("flatrate") ?: JSONArray()
        val minutes = if (isMovie) o.optInt("runtime") else
            o.optJSONArray("episode_run_time")?.optInt(0)?.takeIf { it > 0 } ?: o.optJSONObject("last_episode_to_air")?.optInt("runtime") ?: 0
        val digital = (o.optJSONObject("release_dates")?.optJSONArray("results") ?: JSONArray()).objects()
            .firstOrNull { it.optString("iso_3166_1") == "US" }?.optJSONArray("release_dates")?.objects().orEmpty()
            .filter { it.optInt("type") == 4 }
            .mapNotNull { r -> runCatching { LocalDate.parse(r.optString("release_date").take(10)) }.getOrNull() }.minOrNull()
        return Details(
            item = item(o, isMovie, genres) ?: return null,
            votes = o.optInt("vote_count"),
            language = o.optString("original_language"),
            minutes = minutes.takeIf { it > 0 },
            seasons = o.optInt("number_of_seasons"),
            miniseries = o.optString("type") == "Miniseries",
            ended = o.optString("status").let { it == "Ended" || it == "Canceled" },
            keywords = words.objects().map { it.optString("name").lowercase() }.toSet(),
            providerIds = flatrate.objects().map { it.optInt("provider_id") }.toSet(),
            networkIds = (o.optJSONArray("networks") ?: JSONArray()).objects().map { it.optInt("id") }.toSet(),
            digital = digital,
            imdbId = o.optJSONObject("external_ids")?.text("imdb_id")?.takeIf { it.startsWith("tt") },
        )
    }

    private fun item(o: JSONObject, isMovie: Boolean, genres: List<Int>): AngItem? {
        val id = o.optLong("id").takeIf { it > 0 } ?: return null
        val title = o.text(if (isMovie) "title" else "name") ?: return null
        val date = o.text(if (isMovie) "release_date" else "first_air_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return AngItem(
            key = AngDiscovery.key(id, isMovie),
            title = title,
            detail = date?.year?.toString().orEmpty(),
            imageUrl = o.text("poster_path")?.let { "https://image.tmdb.org/t/p/w342$it" },
            service = null,
            date = date,
            badge = null,
            popularity = o.optDouble("popularity", 0.0),
            tmdbId = id,
            isMovie = isMovie,
            voteAverage = o.optDouble("vote_average", 0.0),
            genres = genres,
            overview = o.optString("overview"),
            backdropUrl = o.text("backdrop_path")?.let { "https://image.tmdb.org/t/p/w780$it" },
        )
    }

    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
    private fun JSONObject.text(key: String): String? = if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }
}
