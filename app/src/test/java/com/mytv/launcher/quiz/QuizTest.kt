package com.mytv.launcher.quiz

import com.mytv.launcher.ang.AngDiscovery
import com.mytv.launcher.ang.AngItem
import com.mytv.launcher.ang.Rated
import com.mytv.launcher.ang.Rating
import com.mytv.launcher.ang.WhereToWatch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class QuizTest {
    private val today = LocalDate.of(2026, 12, 23)
    private val providers = WhereToWatch.providers

    private fun answers(vararg a: Pair<Q, String>) = Answers(a.associate { (q, ids) -> q to ids.split(",") })
    private fun home(ratings: List<Rated> = emptyList(), landed: Map<String, Landing> = emptyMap()) = Household(providers, Seen(ratings), landed = landed)

    private fun details(
        id: Long, title: String, movie: Boolean = false, genres: List<Int> = listOf(18), date: LocalDate? = LocalDate.of(2024, 5, 1),
        tags: Set<String> = emptySet(), minutes: Int? = 50, seasons: Int = 2, mini: Boolean = false, app: Set<Int> = setOf(8),
        networks: Set<Int> = emptySet(), language: String = "en", vote: Double = 7.5, overview: String = "",
        popularity: Double = 20.0, votes: Int = 500,
    ) = Details(
        AngItem(AngDiscovery.key(id, movie), title, "", null, null, date, null, popularity, id, movie, vote, genres = genres, overview = overview),
        votes, language, minutes, seasons, mini, false, tags, app, networks, null, "tt$id",
    )

    // ---- The questions ----

    /** Walks through every combination of the answers that change the plan. */
    @Test
    fun alwaysTenToFifteenQuestions() {
        for (kind in listOf("movie", "show", "mini", "mix")) for (genre in listOf("any", "reality", "comedy,drama", "comedy,crime,scifi"))
            for (mood in listOf("laugh", "any")) for (taste in listOf(true, false)) {
                val a = answers(Q.KIND to kind, Q.GENRE to genre, Q.MOOD to mood)
                val plan = Quiz.plan(a, taste)
                assertTrue("$kind $genre: ${plan.size}", plan.size in 10..15)
                assertEquals(plan, plan.distinct())
                assertTrue(plan.any { it.isDuel })
            }
    }

    @Test
    fun everyGenreHasItsOwnFollowUp() {
        for (g in Quiz.genres) {
            val a = answers(Q.KIND to "show", Q.GENRE to g.option.id)
            assertEquals(Q.SUB1, Quiz.plan(a, true)[3])
            val q = Quiz.question(Q.SUB1, a)
            assertTrue(g.option.id, q.options.size >= 6 && q.title != "What kind?")
            assertEquals(q.options.size, q.options.map { it.id }.distinct().size)
        }
        val reality = Quiz.question(Q.SUB1, answers(Q.GENRE to "reality")).options.map { it.label }
        assertTrue(reality.containsAll(listOf("Dating show", "Competition", "Cooking & baking")))
    }

    @Test
    fun onlyAsksWhatMakesSense() {
        val movie = Quiz.plan(answers(Q.KIND to "movie", Q.GENRE to "any"), true)
        assertFalse(Q.COMMIT in movie)
        assertFalse(Q.SUB1 in movie)
        assertTrue(Q.NOPE in movie)
        val two = Quiz.plan(answers(Q.KIND to "show", Q.GENRE to "comedy,reality", Q.MOOD to "laugh"), true)
        assertTrue(Q.SUB2 in two && Q.SUB3 !in two && Q.DARK !in two && Q.NOPE !in two && Q.COMMIT in two)
        // No reality movies.
        assertFalse(Quiz.question(Q.GENRE, answers(Q.KIND to "movie")).options.any { it.id == "reality" })
    }

    // ---- What's fetched ----

    @Test
    fun askingForDatingShowsFetchesDatingShows() {
        val a = answers(Q.KIND to "show", Q.GENRE to "reality", Q.SUB1 to "dating", Q.AGE to "any")
        val q = QuizTmdb.queries(a, today, providers, { mapOf("dating show" to 11, "dating" to 12)[it] })
        assertTrue(q.first().exact && "with_genres=10764&with_keywords=11|12" in q.first().params)
        assertTrue(q.any { !it.exact }) // the whole genre as a backup
        assertTrue(q.all { !it.isMovie && "with_type=0|3|4" in it.params })
    }

    @Test
    fun brandNewIncludesTodayAndNeedsNoVotes() {
        val a = answers(Q.KIND to "mix", Q.GENRE to "any", Q.AGE to "new")
        val q = QuizTmdb.queries(a, today, providers, { null })
        assertTrue(q.any { it.isMovie && "release_date.lte=2026-12-23" in it.params && "with_release_type=4" in it.params })
        assertTrue(q.any { !it.isMovie && "with_networks" in it.params && "with_watch_providers" !in it.params })
        assertTrue(q.flatMap { QuizTmdb.pages(it, a, 1) }.none { "vote_count.gte" in it })
    }

    // ---- What's suggested ----

    @Test
    fun neverSomethingAlreadySeen() {
        val ratings = listOf(
            Rated("tmdb:tv:1", "Rated Here", Rating.LIKE, today),
            Rated("imdb:old", "The Bear!", Rating.WATCHED, today),
            Rated("tmdb:tv:3", "Saved", Rating.WANT, today),
        )
        val r = QuizRanker(answers(Q.KIND to "mix"), home(ratings), today)
        assertFalse(r.fits(details(1, "Rated Here")))
        assertFalse(r.fits(details(2, "The Bear"))) // another id, same show
        assertTrue(r.fits(details(3, "Saved"))) // watch later isn't seen
        assertTrue(r.fits(details(4, "The Bear", movie = true, minutes = 100))) // a film by that name
    }

    @Test
    fun neverAnimation() {
        val r = QuizRanker(answers(Q.KIND to "mix"), home(), today)
        assertFalse(r.fits(details(1, "Cartoon", genres = listOf(16, 35))))
        assertFalse(r.fits(details(2, "Animated Film", movie = true, genres = listOf(16, 10751), minutes = 100)))
        assertFalse(r.fits(details(3, "Untagged Anime", tags = setOf("anime"))))
        assertFalse(Quiz.genres.any { it.option.id == "animation" })
        assertTrue(QuizTmdb.queries(answers(Q.KIND to "mix"), today, providers, { null }).all { Regex("without_genres=16\\b") in it.params })
    }

    @Test
    fun foreignOnlyWhenItsHuge() {
        val r = QuizRanker(answers(Q.KIND to "show"), home(), today)
        assertTrue(r.fits(details(1, "Like Fauda", language = "he", popularity = 27.2, votes = 400)))
        assertTrue(r.fits(details(2, "Like Campus Drivers", language = "fr", popularity = 25.9, votes = 60)))
        assertTrue(r.fits(details(3, "Old Hit", language = "es", popularity = 8.0, votes = 18000)))
        assertFalse(r.fits(details(4, "Obscure", language = "fr", popularity = 6.0, votes = 90)))
        assertTrue(r.fits(details(5, "Obscure But English", popularity = 1.0, votes = 0)))
        // Even when the hits score best, one is plenty; ask for foreign and they all come.
        val hits = (1L..5L).map { details(it, "Hit $it", language = "es", votes = 5000) to 9.0 }
        val english = (6L..10L).map { details(it, "English $it") to 5.0 }
        fun foreign(r: QuizRanker) = r.choose(hits + english).count { it.item.title.startsWith("Hit") }
        assertEquals(1, foreign(r))
        assertEquals(5, foreign(QuizRanker(answers(Q.KIND to "show", Q.LANGUAGE to "foreign"), home(), today)))
    }

    @Test
    fun checksEachTitleForReal() {
        val r = QuizRanker(answers(Q.KIND to "mini", Q.GENRE to "drama", Q.SUB1 to "any", Q.LANGUAGE to "en"), home(), today)
        assertTrue(r.fits(details(1, "A", mini = true)))
        assertFalse(r.fits(details(2, "Not a mini-series")))
        assertFalse(r.fits(details(3, "Not on your apps", mini = true, app = setOf(99999))))
        assertFalse(r.fits(details(4, "Not English", mini = true, language = "ko")))
        assertFalse(r.fits(details(5, "Not a drama", mini = true, genres = listOf(35))))
        assertFalse(r.fits(details(6, "Not out yet", mini = true, date = today.plusDays(3))))
    }

    @Test
    fun outTodayCountsEvenBeforeTheAppIsListed() {
        val r = QuizRanker(answers(Q.KIND to "show", Q.AGE to "new"), home(), today)
        val fresh = details(1, "Out Today", date = today, app = emptySet(), networks = setOf(213))
        assertTrue(r.fits(fresh))
        assertEquals("Netflix", r.pick(fresh).item.service)
        assertTrue("Out today" in r.pick(fresh).why)
        assertFalse(r.fits(details(2, "Last Year", date = today.minusYears(1))))
        // Landed on an app today: a recent film counts, an old one coming back doesn't.
        val landing = Landing("Hulu", today)
        val films = QuizRanker(answers(Q.KIND to "movie", Q.AGE to "new"), home(landed = mapOf("tmdb:movie:5" to landing, "tmdb:movie:6" to landing)), today)
        assertTrue(films.fits(details(5, "Cinema Hit", movie = true, date = today.minusMonths(8), app = setOf(15))))
        assertFalse(films.fits(details(6, "Old Film", movie = true, date = LocalDate.of(1994, 1, 1), app = setOf(15))))
    }

    @Test
    fun exactKindWinsWhenThereIsEnough() {
        val a = answers(Q.KIND to "show", Q.GENRE to "reality", Q.SUB1 to "dating")
        val r = QuizRanker(a, home(), today)
        val dating = (1L..3L).map { details(it, "Dating $it", genres = listOf(10764), tags = setOf("dating show"), vote = 6.0) }
        val byText = details(4, "New One", genres = listOf(10764), overview = "Ten singles head to an island.")
        val cooking = details(5, "Bake", genres = listOf(10764), tags = setOf("baking"), vote = 9.0)
        val all = (dating + byText + cooking).map { it to r.score(Candidate(it.item, it.votes, "en"), it) }
        val picks = r.choose(all)
        assertEquals(setOf("Dating 1", "Dating 2", "Dating 3", "New One"), picks.map { it.item.title }.toSet())
        assertEquals("Dating show", picks[0].why[0])
        // Too few dating shows: the rest of the genre fills up.
        assertEquals(3, r.choose(all.takeLast(3)).size)
    }

    @Test
    fun aMixHasBothAndAtMostFive() {
        val r = QuizRanker(answers(Q.KIND to "mix"), home(), today)
        val list = (1L..8L).map { details(it, "Show $it", vote = 9.0) to 9.0 } + (details(20, "Film", movie = true, minutes = 100) to 1.0)
        val picks = r.choose(list)
        assertEquals(5, picks.size)
        assertTrue(picks.any { it.item.isMovie })
    }

    @Test
    fun faceOffWinnerPullsSimilarTitlesUp() {
        val r = QuizRanker(answers(Q.KIND to "show"), home(), today)
        val comedy = details(1, "C", genres = listOf(35)).item
        val crime = details(2, "K", genres = listOf(80)).item
        val duel = Duel(listOf(comedy, crime), comedy.key)
        val another = details(3, "C2", genres = listOf(35))
        val c = Candidate(another.item, 500, "en")
        assertTrue(r.score(c, another, listOf(duel)) > r.score(c, another))
        assertEquals(listOf("C", "K"), r.faceOff(listOf(comedy, another.item, crime), emptySet()).map { it.title })
    }

    // ---- Parsers ----

    @Test
    fun readsATitlePage() {
        val d = QuizTmdb.parseDetails(
            """{"id":9,"name":"Show","first_air_date":"2026-12-23","poster_path":"/p.jpg","type":"Miniseries","status":"Ended","number_of_seasons":1,
            "episode_run_time":[],"last_episode_to_air":{"runtime":48},"genres":[{"id":18,"name":"Drama"}],"original_language":"en","vote_count":3,
            "keywords":{"results":[{"id":1,"name":"Courtroom"}]},"networks":[{"id":213}],"external_ids":{"imdb_id":"tt9"},
            "watch/providers":{"results":{"US":{"flatrate":[{"provider_id":8}]}}}}""", false,
        )!!
        assertTrue(d.miniseries && d.ended)
        assertEquals(48, d.minutes)
        assertEquals(setOf("courtroom"), d.keywords)
        assertEquals(setOf(8), d.providerIds)
        assertEquals("tt9", d.imdbId)
    }

    @Test
    fun readsSameDayPremieres() {
        fun ep(name: String, s: Int, n: Int, channel: String, country: String = "null") =
            """{"season":$s,"number":$n,"airdate":"2026-12-23","_embedded":{"show":{"name":"$name","externals":{"imdb":"tt1"},"webChannel":{"name":"$channel","country":$country}}}}"""
        val list = MoreSources.parseTvMazeDay(
            "[" + listOf(ep("New", 1, 1, "Netflix"), ep("Old", 4, 1, "Netflix"), ep("Abroad", 1, 1, "Netflix", """{"code":"DE"}"""), ep("Unknown", 1, 1, "Someflix")).joinToString() + "]", providers,
        )
        assertEquals(listOf("New"), list.map { it.title })
        assertEquals(Landing("Netflix", today), list[0].landing)
    }

    @Test
    fun readsLandingDatesAndCritics() {
        val list = MoreSources.parseWatchmode(
            """{"releases":[{"title":"Film","type":"movie","tmdb_id":7,"tmdb_type":"movie","season_number":null,"source_name":"Paramount+","source_release_date":"2026-12-23"},
            {"title":"S5","type":"tv_series","tmdb_id":8,"tmdb_type":"tv","season_number":5,"source_name":"Netflix","source_release_date":"2026-12-23"}]}""", providers,
        )
        assertEquals(1, list.size)
        assertTrue(list[0].isMovie && list[0].tmdbId == 7L && list[0].landing.service == "Paramount+")
        val c = MoreSources.parseCritics("""{"imdbRating":"8.0","Metascore":"N/A","Ratings":[{"Source":"Rotten Tomatoes","Value":"90%"}]}""")
        assertEquals("IMDb 8.0 · RT 90%", c.text)
        assertEquals(8.5, c.average!!, 0.001)
        assertNull(MoreSources.parseCritics("""{"imdbRating":"N/A"}""").average)
    }
}
