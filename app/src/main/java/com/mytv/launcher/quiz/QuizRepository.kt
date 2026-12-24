package com.mytv.launcher.quiz

import android.content.Context
import com.mytv.launcher.BuildConfig
import com.mytv.launcher.ang.AngDiscovery
import com.mytv.launcher.ang.WhereToWatch
import com.mytv.launcher.topten.Tmdb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.time.LocalDate
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Everything the quiz looks up, live:
 * - TMDB: what's on your apps, with each title's length, seasons and tags;
 * - TVmaze: shows that premiered on streaming in the last days, today included (no key);
 * - Watchmode (optional WATCHMODE_API_KEY): the day each title landed on each app;
 * - OMDb (optional OMDB_API_KEY): IMDb, Rotten Tomatoes and Metacritic scores.
 * If one is down or has no key, the quiz carries on with the others.
 */
class QuizRepository(context: Context) {
    private val prefs = context.getSharedPreferences("tmdb_cache", Context.MODE_PRIVATE)
    private val scores = context.getSharedPreferences("quiz_scores", Context.MODE_PRIVATE)
    private val http = OkHttpClient.Builder().connectTimeout(6, TimeUnit.SECONDS).readTimeout(12, TimeUnit.SECONDS).build()

    val isConfigured: Boolean get() = Tmdb.isConfigured

    /** TMDB keyword ids, looked up once by name (0 = TMDB has no such keyword). */
    private suspend fun keywords(a: Answers): Map<String, Int> = coroutineScope {
        val names = a.wants.flatMap { (g, subs) -> g.movieKeywords + g.tvKeywords + subs.flatMap { it.keywords } }.distinct()
        names.map { n -> async { n to keywordId(n) } }.awaitAll().mapNotNull { (n, id) -> id?.let { n to it } }.toMap()
    }

    private suspend fun keywordId(name: String): Int? {
        val none = "nokw:$name"
        prefs.getInt("kw:$name", 0).takeIf { it > 0 }?.let { return it }
        if (LocalDate.now().toEpochDay() - prefs.getLong(none, 0) < 30) return null
        val id = Tmdb.get("/search/keyword?query=" + java.net.URLEncoder.encode(name, "UTF-8")) { AngDiscovery.parseKeywordId(it, name) ?: 0 } ?: return null
        prefs.edit().apply { if (id > 0) putInt("kw:$name", id) else putLong(none, LocalDate.now().toEpochDay()) }.apply()
        return id.takeIf { it > 0 }
    }

    private suspend fun queries(a: Answers, providers: List<WhereToWatch.Provider>): List<QuizTmdb.Query> {
        val names = a.all(Q.APPS)
        val chosen = providers.filter { names.isEmpty() || it.name in names }
        val words = keywords(a)
        val blocked = if (a.withAng) AngDiscovery.blockedKeywords.mapNotNull { keywordId(it) } else emptyList()
        return QuizTmdb.queries(a, LocalDate.now(), chosen, words::get, blocked)
    }

    /** Roughly how many titles are still in the running (the counter in the corner); null if unknown. */
    suspend fun count(a: Answers, providers: List<WhereToWatch.Provider>): Int? = coroutineScope {
        val all = queries(a, providers)
        val exact = all.filter { it.exact }.ifEmpty { all }
        exact.map { async { Tmdb.get(QuizTmdb.countPath(it), QuizTmdb::parseCount) } }.awaitAll()
            .filterNotNull().takeIf { it.isNotEmpty() }?.sum()
    }

    /** The titles in the running; null if TMDB couldn't be reached. */
    suspend fun pool(a: Answers, home: Household, seed: Int): List<Candidate>? = coroutineScope {
        val lists = queries(a, home.providers).flatMap { q ->
            QuizTmdb.pages(q, a, seed).map { path ->
                async { Tmdb.get(path) { json -> QuizTmdb.parseList(json, q.isMovie).map { it.copy(exact = q.exact) } } }
            }
        }.awaitAll()
        // "Just landed" from the other sources, which TMDB's lists can miss on the day itself.
        val fresh = if (a.one(Q.AGE) != "new") emptyList() else home.landed.entries.sortedByDescending { it.value.date }
            .filter { (key, _) -> if (key.startsWith("tmdb:movie:")) a.movies else a.shows }.take(40)
            .map { (key, _) -> async { details(key) } }.awaitAll().filterNotNull()
            .map { Candidate(it.item, it.votes, it.language) }
        if (lists.all { it == null } && fresh.isEmpty()) null
        // The same title from an exact list and a backup one counts as exact.
        else (lists.filterNotNull().flatten() + fresh).sortedByDescending { it.exact }.distinctBy { it.item.key }
    }

    // ---- One title's page ----

    private val detailsMem = ConcurrentHashMap<String, Pair<Long, Details>>()

    /** [key]: "tmdb:movie:123" / "tmdb:tv:456". Remembered for 6 hours. */
    suspend fun details(key: String): Details? {
        detailsMem[key]?.takeIf { System.currentTimeMillis() - it.first < 6 * 3600_000L }?.let { return it.second }
        val parts = key.split(":")
        val id = parts.getOrNull(2)?.toLongOrNull()?.takeIf { parts[0] == "tmdb" } ?: return null
        val isMovie = parts[1] == "movie"
        return Tmdb.get(QuizTmdb.detailsPath(id, isMovie)) { QuizTmdb.parseDetails(it, isMovie) }
            ?.also { detailsMem[key] = System.currentTimeMillis() to it }
    }

    suspend fun details(keys: List<String>): List<Details> = coroutineScope { keys.map { async { details(it) } }.awaitAll().filterNotNull() }

    /** IMDb / Rotten Tomatoes / Metacritic, remembered for a week (the free OMDb key allows 1,000 a day). */
    suspend fun critics(list: List<Details>): Map<String, Critics> = coroutineScope {
        if (BuildConfig.OMDB_API_KEY.isBlank()) return@coroutineScope emptyMap()
        list.map { d -> async { critics(d)?.let { d.item.key to it } } }.awaitAll().filterNotNull().toMap()
    }

    private suspend fun critics(d: Details): Critics? {
        val imdb = d.imdbId ?: return null
        val now = System.currentTimeMillis()
        scores.getString(imdb, null)?.split("|", limit = 2)?.let { (at, json) ->
            if (now - (at.toLongOrNull() ?: 0) < 7 * 24 * 3600_000L) return runCatching { MoreSources.parseCritics(json) }.getOrNull()
        }
        val json = get("https://www.omdbapi.com/?i=$imdb&apikey=${BuildConfig.OMDB_API_KEY}") ?: return null
        val o = runCatching { JSONObject(json) }.getOrNull()?.takeIf { it.optString("Response") == "True" } ?: return null
        val small = JSONObject().put("imdbRating", o.optString("imdbRating")).put("Metascore", o.optString("Metascore")).put("Ratings", o.optJSONArray("Ratings"))
        scores.edit().putString(imdb, "$now|$small").apply()
        return MoreSources.parseCritics(small.toString())
    }

    // ---- What just landed ----

    private val landedLock = Mutex()
    private var landedMem: Triple<LocalDate, Set<String>, Map<String, Landing>>? = null
    private var landedAt = 0L

    /** TMDB key → the app and day it landed, for the last weeks up to today. Refreshed every 3 hours. */
    suspend fun landed(providers: List<WhereToWatch.Provider>): Map<String, Landing> = landedLock.withLock {
        val today = LocalDate.now()
        val names = providers.map { it.name }.toSet()
        landedMem?.takeIf { it.first == today && it.second == names && System.currentTimeMillis() - landedAt < 3 * 3600_000L }?.let { return@withLock it.third }
        val (arrivals, complete) = coroutineScope {
            val shows = (0L..9L).map { d ->
                async { get("https://api.tvmaze.com/schedule/web?date=${today.minusDays(d)}")?.let { j ->
                    withContext(Dispatchers.Default) { runCatching { MoreSources.parseTvMazeDay(j, providers) }.getOrNull() }
                } }
            }
            val releases = async { watchmode(today, providers) }
            val days = shows.awaitAll()
            (releases.await().orEmpty() + days.filterNotNull().flatten()) to days.any { it != null }
        }
        val found = coroutineScope {
            arrivals.sortedByDescending { it.landing.date }.take(120).map { a -> async { tmdbKey(a)?.let { it to a.landing } } }.awaitAll()
        }.filterNotNull()
        // Newest first, so on two dates for one title the latest arrival wins.
        val map = found.reversed().toMap()
        if (complete) { landedMem = Triple(today, names, map); landedAt = System.currentTimeMillis() }
        map
    }

    private suspend fun watchmode(today: LocalDate, providers: List<WhereToWatch.Provider>): List<Arrival>? = withContext(Dispatchers.IO) {
        val key = BuildConfig.WATCHMODE_API_KEY.ifBlank { return@withContext null }
        // Kept for 6 hours (even across restarts): the free key has a monthly limit.
        scores.getString("watchmode", null)?.split("|", limit = 2)?.let { (at, json) ->
            if (System.currentTimeMillis() - (at.toLongOrNull() ?: 0) < 6 * 3600_000L) return@withContext runCatching { MoreSources.parseWatchmode(json, providers) }.getOrNull()
        }
        // At most 250 per request, in no promised order: the newest days go alone so none get cut off.
        val parts = coroutineScope {
            listOf(0L to 4L, 5L to 14L, 15L to 29L, 30L to Quiz.NEW_DAYS).map { (from, to) ->
                async { get("https://api.watchmode.com/v1/releases/?apiKey=$key&start_date=${today.minusDays(to)}&end_date=${today.minusDays(from)}&limit=250") }
            }.awaitAll()
        }.map { part -> part?.let { runCatching { JSONObject(it).getJSONArray("releases") }.getOrNull() } ?: return@withContext null }
        val all = org.json.JSONArray()
        parts.forEach { p -> for (i in 0 until p.length()) all.put(p.get(i)) }
        val json = JSONObject().put("releases", all).toString()
        val list = MoreSources.parseWatchmode(json, providers)
        scores.edit().putString("watchmode", "${System.currentTimeMillis()}|$json").apply()
        list
    }

    private suspend fun tmdbKey(a: Arrival): String? {
        a.tmdbId?.let { return AngDiscovery.key(it, a.isMovie) }
        val cache = "arrival:${a.imdbId ?: a.title}"
        prefs.getString(cache, null)?.let { return it }
        val id = a.imdbId?.let { imdb ->
            Tmdb.get("/find/$imdb?external_source=imdb_id") {
                JSONObject(it).optJSONArray(if (a.isMovie) "movie_results" else "tv_results")?.optJSONObject(0)?.optLong("id")
            }
        } ?: Tmdb.get(AngDiscovery.searchPath(a.title, a.isMovie) + (if (a.isMovie) "&year=" else "&first_air_date_year=") + a.landing.date.year) {
            AngDiscovery.parseSearchId(it, a.title, a.isMovie)
        } ?: return null
        return AngDiscovery.key(id, a.isMovie).also { prefs.edit().putString(cache, it).apply() }
    }

    private suspend fun get(url: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            http.newCall(Request.Builder().url(url).header("User-Agent", "MyTV/1.0 (Android TV)").build()).execute()
                .use { if (it.isSuccessful) it.body?.string() else null }
        }.getOrNull()
    }
}
