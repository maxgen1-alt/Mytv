package com.mytv.launcher.quiz

import java.time.LocalDate

/** Every question the quiz can ask, in order. [Quiz.plan] picks the 10-15 that make sense for your answers. */
enum class Q {
    WHO, KIND, GENRE,
    /** One follow-up per genre you picked: "Reality" → dating, competition, cooking... */
    SUB1, SUB2, SUB3,
    AGE, LENGTH, COMMIT, APPS, BUZZ, LANGUAGE,
    MOOD, FOCUS, DARK, FAMILIAR, NOPE,
    /** "Which one's closer?": two real titles still in the running. */
    DUEL1, DUEL2,
    ;

    val isDuel: Boolean get() = this == DUEL1 || this == DUEL2
}

/** One answer. [exclusive]: in a pick-several question, choosing it answers on its own ("Anything"). */
data class Option(val id: String, val emoji: String, val label: String, val hint: String = "", val exclusive: Boolean = false)

data class Question(val q: Q, val title: String, val hint: String, val options: List<Option>, val max: Int = 1)

data class Answers(val picked: Map<Q, List<String>> = emptyMap()) {
    fun one(q: Q): String? = picked[q]?.firstOrNull()
    /** The picks, with "anything" counting as no picks. */
    fun all(q: Q): List<String> = picked[q].orEmpty().filter { it != ANY }
    fun has(q: Q) = q in picked
    fun with(q: Q, ids: List<String>) = Answers(picked + (q to ids))
    fun without(qs: Collection<Q>) = Answers(picked - qs.toSet())

    val movies: Boolean get() = one(Q.KIND).let { it == null || it == "movie" || it == "mix" }
    val shows: Boolean get() = one(Q.KIND) != "movie"
    val mini: Boolean get() = one(Q.KIND) == "mini"
    /** The genre a follow-up question is about. */
    fun genreFor(q: Q): String? = Quiz.subQuestions.indexOf(q).takeIf { it >= 0 }?.let { all(Q.GENRE).getOrNull(it) }

    /** Each genre you picked, with the kinds of it you want (none = any kind). */
    val wants: List<Pair<Genre, List<SubGenre>>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Quiz.subQuestions.mapNotNull { q ->
            val id = genreFor(q) ?: return@mapNotNull null
            val genre = Quiz.genres.firstOrNull { it.option.id == id } ?: return@mapNotNull null
            genre to all(q).mapNotNull { s -> SubGenres.of(id).firstOrNull { it.option.id == s } }
        }
    }

    /** Ang is watching (alone or together): her "never" rules apply. */
    val withAng: Boolean get() = one(Q.WHO) == "ang" || one(Q.WHO) == "both"

    companion object { const val ANY = "any" }
}

/** A genre as TMDB files it: different ids for films and shows, and a keyword where shows have no such genre. */
class Genre(
    val option: Option,
    val movie: List<Int> = emptyList(),
    val tv: List<Int> = emptyList(),
    val movieKeywords: List<String> = emptyList(),
    val tvKeywords: List<String> = emptyList(),
) {
    fun ids(isMovie: Boolean) = if (isMovie) movie else tv
    fun keywords(isMovie: Boolean) = if (isMovie) movieKeywords else tvKeywords
    fun exists(isMovie: Boolean) = ids(isMovie).isNotEmpty() || keywords(isMovie).isNotEmpty()
}

object Quiz {
    const val MAX_QUESTIONS = 15
    val subQuestions = listOf(Q.SUB1, Q.SUB2, Q.SUB3)
    const val NEITHER = "neither"
    private const val ANY = Answers.ANY

    val genres = listOf(
        Genre(Option("comedy", "😂", "Comedy"), listOf(35), listOf(35)),
        Genre(Option("drama", "🎭", "Drama"), listOf(18), listOf(18)),
        Genre(Option("thriller", "🔪", "Thriller"), listOf(53), listOf(9648)),
        Genre(Option("crime", "🕵️", "Crime & mystery"), listOf(80, 9648), listOf(80, 9648)),
        Genre(Option("action", "💥", "Action & adventure"), listOf(28, 12), listOf(10759)),
        Genre(Option("scifi", "🛸", "Sci-fi & fantasy"), listOf(878, 14), listOf(10765)),
        Genre(Option("horror", "👻", "Horror"), listOf(27), tvKeywords = listOf("horror")),
        Genre(Option("romance", "💘", "Romance"), listOf(10749), tvKeywords = listOf("romance", "romantic comedy")),
        Genre(Option("doc", "🎥", "Documentary"), listOf(99), listOf(99)),
        Genre(Option("reality", "🌹", "Reality"), tv = listOf(10764)),
        Genre(Option("sports", "🏀", "Sports"), movieKeywords = listOf("sports"), tvKeywords = listOf("sports")),
        Genre(Option("history", "⚔️", "History & war"), listOf(36, 10752), listOf(10768)),
        Genre(Option("animation", "🎨", "Animation"), listOf(16), listOf(16)),
        Genre(Option("family", "🧸", "Family"), listOf(10751), listOf(10751)),
    )

    /** "Hard no's": the TMDB genres each one rules out. */
    val nopes = mapOf(
        "horror" to setOf(27), "animation" to setOf(16), "reality" to setOf(10764), "doc" to setOf(99),
        "war" to setOf(10752, 10768), "romance" to setOf(10749), "music" to setOf(10402),
    )

    /**
     * The questions for these answers, 10 to 15 of them: a follow-up for each genre, seasons only for shows, "how dark?" not when
     * you asked for a laugh, hard no's only when any genre goes, and face-offs to fill up.
     */
    fun plan(a: Answers, apps: List<String>, hasTaste: Boolean): List<Q> {
        val base = buildList {
            add(Q.WHO); add(Q.KIND); add(Q.GENRE)
            addAll(subQuestions.take(a.all(Q.GENRE).size))
            add(Q.AGE); add(Q.LENGTH)
            if (a.one(Q.KIND) == "show") add(Q.COMMIT)
            if (apps.size > 1) add(Q.APPS)
            add(Q.BUZZ); add(Q.LANGUAGE); add(Q.MOOD); add(Q.FOCUS)
            if (a.one(Q.MOOD) !in setOf("laugh", "cozy", "feelgood")) add(Q.DARK)
            if (hasTaste) add(Q.FAMILIAR)
            if (a.has(Q.GENRE) && a.all(Q.GENRE).isEmpty()) add(Q.NOPE)
        }.toMutableList()
        // Three genres mean three follow-ups: those say more than these, which make room.
        for (q in listOf(Q.DARK, Q.FOCUS, Q.FAMILIAR)) if (base.size >= MAX_QUESTIONS) base -= q
        return base + listOf(Q.DUEL1, Q.DUEL2).take(MAX_QUESTIONS - base.size)
    }

    /** The questions that decide which titles are fetched; the rest only change their order. */
    val poolQuestions = listOf(Q.WHO, Q.KIND, Q.GENRE, Q.SUB1, Q.SUB2, Q.SUB3, Q.AGE, Q.LENGTH, Q.APPS, Q.BUZZ, Q.LANGUAGE)

    fun question(q: Q, a: Answers, apps: List<String>): Question {
        val you = when (a.one(Q.WHO)) { "both" -> "you two"; else -> "you" }
        val kind = a.one(Q.KIND)
        return when (q) {
            Q.WHO -> Question(q, "Who's on the couch?", "I'll skip what you've already seen", listOf(
                Option("me", "🛋️", "Just me", "My taste, my rules"),
                Option("both", "👫", "Me & Ang", "Something we both like"),
                Option("ang", "💅", "Just Ang", "Her pick, her night"),
            ))
            Q.KIND -> Question(q, "What are we putting on?", "", listOf(
                Option("movie", "🍿", "A movie", "One and done"),
                Option("show", "📺", "A show", "Something to get into"),
                Option("mini", "🎯", "A mini-series", "One story, a few episodes"),
                Option("mix", "🎲", "A mix", "Show me some of each"),
            ))
            Q.GENRE -> Question(q, "What are $you in the mood for?", "Pick up to 3, then Next",
                genres.filter { (a.movies && it.exists(true)) || (a.shows && it.exists(false)) }
                    .filter { !(a.mini && it.option.id == "reality") }.map { it.option } +
                    Option(ANY, "🎰", "Anything goes", exclusive = true),
                max = 3)
            Q.SUB1, Q.SUB2, Q.SUB3 -> {
                val id = a.genreFor(q)
                Question(q, SubGenres.byGenre[id]?.title ?: "What kind?", "Pick up to 3, then Next",
                    SubGenres.of(id).map { it.option } + Option(ANY, "🎰", "Any kind", exclusive = true), max = 3)
            }
            Q.AGE -> Question(q, "How new?", "Checked live, so today's drops count", listOf(
                Option("new", "🔥", "Brand new", "Just landed, today included"),
                Option("year", "🗓️", "This past year", "Recent, not yesterday"),
                Option("recent", "📆", "Last 5 years", "Still fresh"),
                Option("throwback", "📼", "Throwback", "2000 to about 10 years ago"),
                Option("classic", "🎞️", "Proper old", "Before 2000"),
                Option(ANY, "🤷", "Don't care", "Good is good"),
            ))
            Q.LENGTH -> if (kind == "movie") Question(q, "How long have $you got?", "", listOf(
                Option("short", "⏱️", "Quick one", "Under 1h 40m"),
                Option("mid", "🕰️", "Normal movie", "Around 2 hours"),
                Option("long", "🌙", "Make it epic", "2h 15m and up"),
                Option(ANY, "♾️", "No rush", "Any length"),
            )) else Question(q, if (kind == "mix") "How much time tonight?" else "How long should an episode be?", "", listOf(
                Option("short", "⏱️", "Short", if (kind == "mix") "Half-hour show or a quick movie" else "Half an hour-ish"),
                Option("mid", "🕰️", "Medium", if (kind == "mix") "An hour, or a 2 hour movie" else "45 minutes to an hour"),
                Option("long", "🌙", "Long", if (kind == "mix") "Settle in, it's a big one" else "An hour plus, like a movie"),
                Option(ANY, "♾️", "Whatever", "Any length"),
            ))
            Q.COMMIT -> Question(q, "How big a commitment?", "", listOf(
                Option("one", "🌱", "Just one season", "Easy to catch up"),
                Option("few", "🪴", "2 to 4 seasons", "A solid run"),
                Option("many", "🌳", "5 or more", "Our new personality"),
                Option("done", "🏁", "Finished shows only", "No waiting on a cliffhanger"),
                Option(ANY, "🤷", "Doesn't matter"),
            ))
            Q.APPS -> Question(q, "Which apps are fair game?", "Pick any, then Next",
                listOf(Option(ANY, "📱", "All of them", exclusive = true)) + apps.map { Option(it, "▶", it) }, max = apps.size)
            Q.BUZZ -> Question(q, "Famous or under the radar?", "", listOf(
                Option("hot", "📈", "What everyone's watching", "No more spoilers at work"),
                Option("gem", "💎", "Hidden gem", "Great, and barely anyone's seen it"),
                Option("best", "🏆", "Highest rated", "Only the good stuff"),
                Option(ANY, "🎲", "Mix it up"),
            ))
            Q.LANGUAGE -> Question(q, "Subtitles?", "", listOf(
                Option("en", "🗣️", "English only", "No reading tonight"),
                Option(ANY, "👍", "Fine by me", "English or not"),
                Option("foreign", "🌍", "Yes, take me abroad", "Korean, Spanish, French..."),
            ))
            Q.MOOD -> Question(q, "How do you want to feel after?", "", listOf(
                Option("laugh", "🤣", "Like I laughed a lot"),
                Option("feelgood", "☀️", "Good about people"),
                Option("cozy", "🧣", "Cozy and calm"),
                Option("edge", "😬", "Like I need a minute"),
                Option("mind", "🤯", "Mind blown"),
                Option("cry", "😭", "Wrecked, in a good way"),
                Option(ANY, "🎁", "Surprise me"),
            ))
            Q.FOCUS -> Question(q, "Be honest: phones?", "", listOf(
                Option("phone", "🤳", "I'll be scrolling", "Easy to follow"),
                Option(ANY, "😌", "Half and half", "Normal couch behaviour"),
                Option("locked", "🧠", "Phones away", "Give me something to chew on"),
            ))
            Q.DARK -> Question(q, "How dark can it get?", "", listOf(
                Option("light", "🌤️", "Keep it light", "No nightmares"),
                Option(ANY, "⛅", "Some shadows are fine"),
                Option("dark", "🌑", "Go dark", "The bleaker the better"),
            ))
            Q.FAMILIAR -> Question(q, "Safe bet or wild card?", "", listOf(
                Option("more", "🎯", "Like my favourites", "Based on what you've rated"),
                Option(ANY, "⚖️", "Bit of both"),
                Option("fresh", "🃏", "Wild card", "Away from the usual"),
            ))
            Q.NOPE -> Question(q, "Any hard no's?", "Pick up to 4, then Next", listOf(
                Option(ANY, "😇", "Nope, all good", exclusive = true),
                Option("horror", "👻", "Horror"), Option("animation", "🎨", "Animation"),
                Option("reality", "🌹", "Reality"), Option("doc", "🎥", "Documentaries"),
                Option("war", "⚔️", "War"), Option("romance", "💘", "Romance"), Option("music", "🎤", "Musicals"),
            ).filter { it.id != "reality" || a.shows }, max = 4)
            Q.DUEL1 -> Question(q, "Quick: which one's closer?", "Hold select on one you've seen", emptyList())
            Q.DUEL2 -> Question(q, "Last one. Which would you press play on?", "Hold select on one you've seen", emptyList())
        }
    }

    /** Release dates that fit the "how new" answer. "Brand new" goes back 45 days. */
    fun dates(a: Answers, today: LocalDate): ClosedRange<LocalDate> = when (a.one(Q.AGE)) {
        "new" -> today.minusDays(NEW_DAYS)..today
        "year" -> today.minusYears(1)..today
        "recent" -> today.minusYears(5)..today
        "throwback" -> LocalDate.of(2000, 1, 1)..today.minusYears(10)
        "classic" -> LocalDate.of(1900, 1, 1)..LocalDate.of(1999, 12, 31)
        else -> LocalDate.of(1900, 1, 1)..today
    }

    const val NEW_DAYS = 45L
    /** A film in cinemas this recently that's already on a subscription app has only just got there. */
    const val CINEMA_DAYS = 180L

    /** Minutes that fit the "how long" answer (per episode for shows), or null for any. */
    fun minutes(a: Answers, isMovie: Boolean): IntRange? = when (a.one(Q.LENGTH)) {
        "short" -> if (isMovie) 60..100 else 5..36
        "mid" -> if (isMovie) 95..135 else 37..65
        "long" -> if (isMovie) 135..600 else 58..240
        else -> null
    }
}
