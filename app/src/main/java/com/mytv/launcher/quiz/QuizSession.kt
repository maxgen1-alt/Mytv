package com.mytv.launcher.quiz

import com.mytv.launcher.ang.AngItem
import com.mytv.launcher.ang.Rating
import com.mytv.launcher.ang.WhereToWatch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

data class QuizState(
    val phase: Phase = Phase.ASKING,
    val question: Question? = null,
    val number: Int = 1,
    val total: Int = 12,
    val answers: Answers = Answers(),
    /** What you picked here before pressing Back. */
    val before: List<String> = emptyList(),
    /** Titles still in the running, roughly. */
    val left: Int? = null,
    /** The two titles of a face-off. */
    val duel: List<AngItem> = emptyList(),
    val picks: List<Pick> = emptyList(),
    /** More good ones behind these: "Show me others" works. */
    val hasMore: Boolean = false,
    /** What had to give to find enough, if anything. */
    val note: String = "",
    /** Just marked as seen (Undo brings it back). */
    val justSeen: AngItem? = null,
    val message: String = "",
    /** Opened from Ang's TV: her look, and "seen it" goes on her list. */
    val hers: Boolean = false,
) {
    enum class Phase { ASKING, THINKING, RESULTS, FAILED }
    /** Her look when it's her night. */
    val angLook: Boolean get() = when (answers.one(Q.WHO)) { null -> hers; "ang" -> true; "both" -> hers; else -> false }
}

/** One run of "What to watch": asks, fetches ahead while you answer, then picks. */
class QuizSession(
    private val scope: CoroutineScope,
    private val repo: QuizRepository,
    private val providers: suspend () -> List<WhereToWatch.Provider>,
    /** Who's watching ("me", "ang", "both") → their lists and taste. */
    private val household: suspend (String) -> Household,
    /** Saves a rating on your list, or hers; returns what it was before. */
    private val rate: (AngItem, hers: Boolean, Rating?) -> Rating?,
) {
    private val _state = MutableStateFlow(QuizState())
    val state = _state.asStateFlow()

    private var apps: List<WhereToWatch.Provider> = emptyList()
    private var hasTaste = true
    private var asked = listOf<Q>()
    private var seed = 0
    private var home: Deferred<Household>? = null
    private var pool: Pair<Answers, Deferred<List<Candidate>?>>? = null
    private var duels = listOf<Duel>()
    /** Marked as seen during this quiz. */
    private var gone = setOf<String>()
    private var bench = listOf<Pair<Details, Double>>()
    private var ranker: QuizRanker? = null
    private var undo: Triple<Int, Pick, Rating?>? = null
    private var stepJob: Job? = null
    private var countJob: Job? = null
    private var finishedAt = 0L

    /** Opens the quiz. Your last picks are still there for a few hours, so you can come back to the others. */
    fun open(hers: Boolean) {
        val s = _state.value
        if (s.phase == QuizState.Phase.RESULTS && s.hers == hers && System.currentTimeMillis() - finishedAt < 3 * 3600_000L) return
        restart(hers)
    }

    fun restart(hers: Boolean = _state.value.hers) {
        listOf(stepJob, countJob, home, pool?.second).forEach { it?.cancel() }
        asked = emptyList(); duels = emptyList(); gone = emptySet(); bench = emptyList()
        home = null; pool = null; undo = null; ranker = null; hasTaste = true
        seed = (System.nanoTime() / 1000).toInt()
        _state.value = QuizState(hers = hers)
        if (!repo.isConfigured) {
            _state.update { it.copy(phase = QuizState.Phase.FAILED, message = "The quiz needs the TMDB key. See README → Top 10.") }
            return
        }
        show(Q.WHO, Answers())
        stepJob = scope.launch {
            apps = providers()
            // Get a head start on what landed today.
            launch { repo.landed(apps) }
        }
    }

    private fun plan(a: Answers) = Quiz.plan(a, apps.map { it.name }, hasTaste)

    private fun show(q: Q, a: Answers, before: List<String> = emptyList(), duel: List<AngItem> = emptyList()) = _state.update {
        val question = Quiz.question(q, a, apps.map { p -> p.name })
        it.copy(phase = QuizState.Phase.ASKING, question = question, number = asked.size + 1, total = plan(a).size.coerceAtLeast(asked.size + 1), answers = a, before = before, duel = duel, picks = emptyList())
    }

    fun answer(ids: List<String>) {
        val s = _state.value
        val q = s.question?.q ?: return
        if (s.phase != QuizState.Phase.ASKING || ids.isEmpty()) return
        val a = s.answers.with(q, ids)
        asked = asked + q
        if (q == Q.WHO) {
            home?.cancel()
            home = scope.async { household(ids.first()).also { hasTaste = it.liked.isNotEmpty() }.let { it.copy(landed = repo.landed(it.providers)) } }
        }
        if (q.isDuel) duels = duels + Duel(s.duel, ids.first().takeIf { it != Quiz.NEITHER })
        advance(a)
    }

    private fun advance(a: Answers) {
        val next = plan(a).firstOrNull { it !in asked }
        if (next == null || next !in Quiz.poolQuestions) prefetch(a)
        when {
            next == null -> finish(a)
            next.isDuel -> faceOff(next, a)
            else -> show(next, a)
        }
        if (asked.lastOrNull() in Quiz.poolQuestions) countLeft(a)
    }

    /** Back: the previous question, with what you'd picked. False when there's nothing to go back to. */
    fun back(): Boolean {
        val s = _state.value
        if (s.phase == QuizState.Phase.RESULTS || s.phase == QuizState.Phase.FAILED) return false
        val q = asked.lastOrNull() ?: return false
        stepJob?.cancel()
        asked = asked.dropLast(1)
        val before = s.answers.picked[q].orEmpty()
        val a = s.answers.without(listOf(q))
        var shown = emptyList<AngItem>()
        if (q.isDuel) { shown = duels.lastOrNull()?.shown.orEmpty(); duels = duels.dropLast(1) }
        show(q, a, before, shown)
        if (q in Quiz.poolQuestions) countLeft(a)
        return true
    }

    private fun countLeft(a: Answers) {
        countJob?.cancel()
        countJob = scope.launch {
            delay(150)
            repo.count(a, apps.ifEmpty { providers() })?.let { n -> _state.update { it.copy(left = n) } }
        }
    }

    private suspend fun homeNow(): Household = (home ?: scope.async { household("me") }.also { home = it }).await()

    /** Fetches the titles in the background once the answers that decide them are in. */
    private fun prefetch(a: Answers): Deferred<List<Candidate>?> {
        val sig = Answers(a.picked.filterKeys { it in Quiz.poolQuestions })
        pool?.takeIf { it.first == sig && !it.second.isCancelled }?.let { return it.second }
        pool?.second?.cancel()
        val job = scope.async {
            val h = homeNow()
            repo.pool(sig, h, seed)?.also { list ->
                // Pages of the front runners, ready for the face-offs and the final pick.
                val r = QuizRanker(sig, h, LocalDate.now(), seed)
                launch { repo.details(withContext(Dispatchers.Default) { rank(r, h, list) }.take(20).map { it.item.key }) }
            }
        }
        pool = sig to job
        return job
    }

    /** Your Watch Later and "more like this" titles join in: their own pages decide whether they fit. */
    private fun rank(r: QuizRanker, h: Household, list: List<Candidate>): List<Candidate> =
        (list + h.recs.map { Candidate(it, 200, "en") }).distinctBy { it.item.key }
            .filter { it.item.key !in gone && r.mayFit(it.item) }
            .sortedByDescending { r.score(it, null, duels) }

    private suspend fun scored(r: QuizRanker, h: Household, list: List<Candidate>, n: Int): List<Pair<Details, Double>> = withContext(Dispatchers.Default) {
        val later = h.later.filter { it.key !in gone && (if (it.isMovie) r.wantsMovies else r.wantsShows) }.take(25).map { it.key }
        val known = list.associateBy { it.item.key }
        repo.details((rank(r, h, list).take(n).map { it.item.key } + later).distinct())
            .filter { it.item.key !in gone && r.fits(it) }
            .map { d -> d to r.score(known[d.item.key] ?: Candidate(d.item, d.votes, d.language), d, duels) }
    }

    private fun faceOff(q: Q, a: Answers) {
        _state.update { it.copy(phase = QuizState.Phase.THINKING, answers = a, message = "Lining up a face-off…") }
        stepJob?.cancel()
        stepJob = scope.launch {
            val h = homeNow()
            val list = prefetch(a).await()
            if (list == null) { failed(); return@launch }
            val r = QuizRanker(a, h, LocalDate.now(), seed)
            val ranked = scored(r, h, list, 20).sortedByDescending { it.second }.map { r.pick(it.first).item }
            val two = r.faceOff(ranked, duels.flatMap { it.shown }.map { it.key }.toSet())
            // Too few left to choose between: straight to the answer.
            if (two.size < 2) finish(a) else show(q, a, duel = two)
        }
    }

    private fun failed() = _state.update {
        it.copy(phase = QuizState.Phase.FAILED, message = "Couldn't reach the movie database. Check the internet connection and try again.")
    }

    private fun finish(a: Answers) {
        _state.update { it.copy(phase = QuizState.Phase.THINKING, answers = a, message = "Picking tonight's shortlist…") }
        val self = scope.launch {
            var h = homeNow()
            val loosened = mutableListOf<String>()
            var answers = a
            var list = prefetch(a).await()
            if (list == null) { failed(); return@launch }
            var r = QuizRanker(answers, h, LocalDate.now(), seed)
            var found = scored(r, h, list, 45)
            // Fewer than three? Give a little, least important first, and say so.
            for ((q, name) in listOf(Q.LENGTH to "the length", Q.BUZZ to "how well known it is", Q.AGE to "how new it is")) {
                if (found.size >= 3) break
                if (answers.one(q) == null || answers.one(q) == Answers.ANY) continue
                answers = answers.with(q, listOf(Answers.ANY))
                loosened += name
                list = (list.orEmpty() + repo.pool(answers, h, seed).orEmpty()).distinctBy { it.item.key }
                r = QuizRanker(answers, h, LocalDate.now(), seed)
                found = scored(r, h, list, 45)
            }
            // The critics have the last word on the front runners.
            h = h.copy(critics = repo.critics(found.sortedByDescending { it.second }.take(16).map { it.first }))
            r = QuizRanker(answers, h, LocalDate.now(), seed)
            val known = list.orEmpty().associateBy { it.item.key }
            found = found.map { (d, _) -> d to r.score(known[d.item.key] ?: Candidate(d.item, d.votes, d.language), d, duels) }
            ranker = r
            val picks = r.choose(found)
            bench = found.without(picks)
            finishedAt = System.currentTimeMillis()
            val inexact = a.wants.any { it.second.isNotEmpty() } && found.count { r.exact(it.first) } < 3
            val note = when {
                picks.isEmpty() -> "Nothing on your apps fits all of that. Go again with fewer rules?"
                loosened.isNotEmpty() -> "Slim pickings, so I bent the rules on ${loosened.joinToString(" and ")}."
                inexact -> "Not many of exactly that kind, so a few close cousins too."
                else -> ""
            }
            _state.update { it.copy(phase = QuizState.Phase.RESULTS, picks = picks, note = note, hasMore = bench.isNotEmpty(), justSeen = null) }
        }
        stepJob = self
    }

    private fun List<Pair<Details, Double>>.without(picks: List<Pick>): List<Pair<Details, Double>> {
        val keys = picks.map { it.item.key }.toSet()
        return filter { it.first.item.key !in keys }
    }

    /** "Show me others": the next best five. */
    fun more() {
        val r = ranker ?: return
        val next = r.choose(bench)
        if (next.isEmpty()) return
        bench = bench.without(next)
        undo = null
        _state.update { it.copy(picks = next, hasMore = bench.isNotEmpty(), justSeen = null) }
    }

    /** Hold select: seen it. It goes on the Watched list and the next best title takes its place. */
    fun seen(item: AngItem) {
        val s = _state.value
        val hers = s.angLook
        if (s.phase == QuizState.Phase.ASKING && s.question?.q?.isDuel == true) {
            rate(item, hers, Rating.WATCHED)
            gone = gone + item.key
            faceOff(s.question.q, s.answers)
            return
        }
        val at = s.picks.indexOfFirst { it.item.key == item.key }.takeIf { it >= 0 } ?: return
        val before = rate(item, hers, Rating.WATCHED)
        gone = gone + item.key
        undo = Triple(at, s.picks[at], before)
        val next = ranker?.choose(bench, 1)?.firstOrNull()
        bench = bench.without(listOfNotNull(next))
        val picks = s.picks.toMutableList().apply { if (next != null) set(at, next) else removeAt(at) }
        _state.update { it.copy(picks = picks, hasMore = bench.isNotEmpty(), justSeen = item) }
    }

    /** Held by accident: off the list again, back in its place. */
    fun undoSeen() {
        val (at, pick, before) = undo ?: return
        undo = null
        rate(pick.item, _state.value.angLook, before)
        gone = gone - pick.item.key
        _state.update { s ->
            s.copy(justSeen = null, picks = s.picks.toMutableList().apply { if (size == 5 && at in indices) set(at, pick) else add(at.coerceAtMost(size), pick) })
        }
    }
}
