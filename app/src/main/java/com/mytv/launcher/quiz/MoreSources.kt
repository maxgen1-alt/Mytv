package com.mytv.launcher.quiz

import com.mytv.launcher.ang.WhereToWatch
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import kotlin.math.roundToInt

/** When a title landed on one of your apps, and which. */
data class Landing(val service: String, val date: LocalDate)

/** What the critics and crowds say, from OMDb: any of them can be missing. */
data class Critics(val imdb: Double?, val tomatoes: Int?, val metacritic: Int?) {
    /** All of them averaged, 0-10. */
    val average: Double? get() = listOfNotNull(imdb, tomatoes?.div(10.0), metacritic?.div(10.0)).takeIf { it.isNotEmpty() }?.average()
    val text: String get() = listOfNotNull(
        imdb?.let { "IMDb ${(it * 10).roundToInt() / 10.0}" }, tomatoes?.let { "RT $it%" }, metacritic?.let { "MC $it" },
    ).joinToString(" · ")
}

/** A title another source says just landed, still to be matched to TMDB. */
data class Arrival(val title: String, val isMovie: Boolean, val landing: Landing, val imdbId: String?, val tmdbId: Long?)

/** Parsers for what TMDB doesn't know: same-day premieres, landing dates and critics' scores. */
object MoreSources {
    private fun yourApp(name: String?, providers: List<WhereToWatch.Provider>): String? {
        val services = WhereToWatch.servicesFor(name)
        // By name first: Paramount+ also plays in Prime Video, but it isn't Prime Video.
        return providers.firstOrNull { name?.contains(it.name, ignoreCase = true) == true }?.name
            ?: providers.firstOrNull { it.service in services }?.name
    }

    /** TVmaze's streaming schedule for a day: shows whose very first episode came out. No key needed. */
    fun parseTvMazeDay(json: String, providers: List<WhereToWatch.Provider>): List<Arrival> = JSONArray(json).objects().mapNotNull { ep ->
        if (ep.optInt("season") != 1 || ep.optInt("number") != 1) return@mapNotNull null
        val show = ep.optJSONObject("_embedded")?.optJSONObject("show") ?: ep.optJSONObject("show") ?: return@mapNotNull null
        val channel = show.optJSONObject("webChannel") ?: return@mapNotNull null
        // Worldwide services have no country; skip other countries' own.
        channel.optJSONObject("country")?.optString("code")?.let { if (it != "US") return@mapNotNull null }
        val app = yourApp(channel.optString("name"), providers) ?: return@mapNotNull null
        val date = day(ep.optString("airdate")) ?: return@mapNotNull null
        Arrival(show.optString("name"), false, Landing(app, date), imdb(show.optJSONObject("externals")?.optString("imdb")), null)
    }.distinctBy { it.title }

    /** Watchmode's releases: every film and first season that landed on a streaming app, by day. */
    fun parseWatchmode(json: String, providers: List<WhereToWatch.Provider>): List<Arrival> =
        (JSONObject(json).optJSONArray("releases") ?: JSONArray()).objects().mapNotNull { r ->
            if (!r.isNull("season_number") && r.optInt("season_number") > 1) return@mapNotNull null
            val app = yourApp(r.optString("source_name"), providers) ?: return@mapNotNull null
            val date = day(r.optString("source_release_date")) ?: return@mapNotNull null
            val isMovie = r.optString("tmdb_type") == "movie" || r.optString("type").contains("movie")
            Arrival(r.optString("title"), isMovie, Landing(app, date), imdb(r.optString("imdb_id")), r.optLong("tmdb_id").takeIf { it > 0 })
        }

    /** OMDb's page for a title: IMDb, Rotten Tomatoes and Metacritic. */
    fun parseCritics(json: String): Critics {
        val o = JSONObject(json)
        val tomatoes = (o.optJSONArray("Ratings") ?: JSONArray()).objects().firstOrNull { it.optString("Source") == "Rotten Tomatoes" }
            ?.optString("Value")?.removeSuffix("%")?.toIntOrNull()
        return Critics(o.optString("imdbRating").toDoubleOrNull(), tomatoes, o.optString("Metascore").toIntOrNull())
    }

    private fun imdb(id: String?) = id?.takeIf { it.startsWith("tt") }
    private fun day(s: String) = runCatching { LocalDate.parse(s.take(10)) }.getOrNull()
    private fun JSONArray.objects(): List<JSONObject> = (0 until length()).mapNotNull { optJSONObject(it) }
}
