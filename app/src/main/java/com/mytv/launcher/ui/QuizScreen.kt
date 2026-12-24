@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.mytv.launcher.ui

import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.mytv.launcher.ang.AngItem
import com.mytv.launcher.quiz.Answers
import com.mytv.launcher.quiz.Option
import com.mytv.launcher.quiz.Pick
import com.mytv.launcher.quiz.Quiz
import com.mytv.launcher.quiz.QuizState
import kotlinx.coroutines.delay

/** The quiz's colours: your look (classic or Nothing), or Ang's glass when it's her night. */
private class QuizLook(val ang: Boolean, val nothing: Boolean) {
    val ink = if (ang) AngPalette.Ink else Palette.Ink
    val soft = if (ang) AngPalette.InkSoft else if (nothing) NothingLook.Grey else Palette.InkSoft
    val accent = if (ang) AngPalette.Pink else if (nothing) NothingLook.Red else Color(0xFFF5C518)
    val onAccent = if (ang || nothing) Color.White else Color.Black
    val card = if (ang) AngPalette.Glass else Palette.Card
    val cardFocused = if (ang) AngPalette.GlassFocused else null
    val edge = if (ang) AngPalette.Edge else null
    val mono = if (nothing && !ang) NothingLook.Mono else null
    fun label(s: String) = if (nothing && !ang) s.uppercase() else s
}

/** "What to watch": one question at a time, two face-offs between real titles, then tonight's shortlist. */
@Composable
fun QuizScreen(
    state: QuizState,
    onAnswer: (List<String>) -> Unit,
    onOpen: (AngItem) -> Unit,
    onSeen: (AngItem) -> Unit,
    onUndo: () -> Unit,
    onMore: () -> Unit,
    onRestart: () -> Unit,
) {
    val look = QuizLook(state.angLook, LocalNothing.current)
    // A long hold marks ONE title as seen: the rest of that hold is ignored until the button is
    // let go, or it would run on into the title that slides in and mark that one too.
    val holding = remember { booleanArrayOf(false) }
    val guard = Modifier.onPreviewKeyEvent { e ->
        val k = e.nativeKeyEvent
        val select = k.keyCode == KeyEvent.KEYCODE_DPAD_CENTER || k.keyCode == KeyEvent.KEYCODE_ENTER || k.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER
        if (!holding[0] || !select) return@onPreviewKeyEvent false
        val fresh = k.action == KeyEvent.ACTION_DOWN && k.repeatCount == 0
        if (fresh || k.action == KeyEvent.ACTION_UP) holding[0] = false
        !fresh
    }
    val seen: (AngItem) -> Unit = { holding[0] = true; onSeen(it) }
    var focused by remember { mutableStateOf<AngItem?>(null) }

    Box(Modifier.fillMaxSize().background(LocalBackground.current).then(guard)) {
        if (look.ang) Box(Modifier.fillMaxSize().graphicsLayer().angBackdrop())
        else if (look.nothing) Box(Modifier.fillMaxSize().graphicsLayer().dotGrid())
        if (state.phase == QuizState.Phase.RESULTS || state.duel.isNotEmpty()) focused?.backdropUrl?.let {
            AsyncImage(it, null, Modifier.fillMaxSize().alpha(0.28f), contentScale = ContentScale.Crop)
        }
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 26.dp)) {
            when (state.phase) {
                QuizState.Phase.ASKING -> {
                    Progress(state, look)
                    val question = state.question
                    if (question != null) key(question.q, state.duel) {
                        Entrance {
                            Spacer(Modifier.height(16.dp))
                            Text(question.title, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = look.ink)
                            Text(question.hint, fontSize = 14.sp, color = look.soft, fontFamily = look.mono, minLines = 1)
                            Spacer(Modifier.height(18.dp))
                            if (question.q.isDuel) FaceOff(state.duel, look, onAnswer, seen) { focused = it }
                            else Options(state, look, onAnswer)
                        }
                    }
                }
                QuizState.Phase.THINKING -> Thinking(state.message, look)
                QuizState.Phase.RESULTS -> Results(state, look, onOpen, seen, onUndo, onMore, onRestart, focused) { focused = it }
                QuizState.Phase.FAILED -> Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                    Text(state.message, fontSize = 20.sp, color = look.ink, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(20.dp))
                    PillButton("Try again", look, strong = true, autoFocus = true, onClick = onRestart)
                }
            }
        }
    }
}

/** New questions slide in from the right. Drawing only, so it's smooth on a Chromecast. */
@Composable
private fun Entrance(content: @Composable () -> Unit) {
    val t = remember { Animatable(0f) }
    LaunchedEffect(Unit) { t.animateTo(1f, tween(260, easing = FastOutSlowInEasing)) }
    Column(Modifier.graphicsLayer { alpha = t.value; translationX = (1 - t.value) * 90.dp.toPx() }) { content() }
}

@Composable
private fun Progress(state: QuizState, look: QuizLook) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(look.label("Question ${state.number} of ${state.total}"), fontSize = 13.sp, color = look.soft, fontFamily = look.mono)
        Spacer(Modifier.width(18.dp))
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(state.total) { i ->
                Box(Modifier.weight(1f).height(5.dp).background(if (i < state.number) look.accent else look.ink.copy(alpha = 0.15f), RoundedCornerShape(3.dp)))
            }
        }
        // Counts down as you answer.
        state.left?.let { left ->
            val shown by animateIntAsState(left, tween(700), label = "left")
            Spacer(Modifier.width(18.dp))
            Text(
                look.label("~${"%,d".format(shown)} in the running"),
                fontSize = 13.sp, fontWeight = FontWeight.Bold, color = look.accent, fontFamily = look.mono,
            )
        }
    }
}

@Composable
private fun Options(state: QuizState, look: QuizLook, onAnswer: (List<String>) -> Unit) {
    val question = state.question ?: return
    val options = question.options
    val multi = question.max > 1
    var chosen by remember { mutableStateOf(if (multi) state.before.filter { id -> options.any { it.id == id && !it.exclusive } } else emptyList()) }
    val focus = remember { FocusRequester() }
    val startAt = options.indexOfFirst { it.id == state.before.firstOrNull() }.takeIf { it >= 0 }
        // Opened from Ang's TV: start on her.
        ?: options.indexOfFirst { state.hers && it.id == "ang" }.coerceAtLeast(0)
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val columns = when { options.size <= 4 -> options.size; options.size <= 6 -> 3; options.size <= 8 -> 4; else -> 5 }
    val gap = 14.dp
    // 960dp wide TV, 48dp each side.
    val width = ((864 - 14 * (columns - 1)) / columns).coerceAtMost(260).dp
    val rows = (options.size + columns - 1) / columns
    val height = when (rows) { 1 -> 170.dp; 2 -> 130.dp; else -> 86.dp }
    Column(verticalArrangement = Arrangement.spacedBy(gap)) {
        options.chunked(columns).forEachIndexed { r, line ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                line.forEachIndexed { c, o ->
                    val i = r * columns + c
                    OptionCard(
                        o, i, o.id in chosen, compact = rows > 2, look,
                        (if (i == startAt) Modifier.focusRequester(focus) else Modifier).size(width, height),
                    ) {
                        when {
                            !multi || o.exclusive -> onAnswer(listOf(o.id))
                            o.id in chosen -> chosen = chosen - o.id
                            chosen.size < question.max -> chosen = chosen + o.id
                        }
                    }
                }
            }
        }
        if (multi) Row(verticalAlignment = Alignment.CenterVertically) {
            PillButton("Next  ›", look, strong = chosen.isNotEmpty()) { onAnswer(chosen.ifEmpty { listOf(Answers.ANY) }) }
            Spacer(Modifier.width(16.dp))
            Text(if (chosen.isEmpty()) "Nothing picked = anything goes" else "${chosen.size} picked", fontSize = 13.sp, color = look.soft, fontFamily = look.mono)
        }
    }
}

@Composable
private fun OptionCard(o: Option, index: Int, on: Boolean, compact: Boolean, look: QuizLook, modifier: Modifier, onClick: () -> Unit) {
    FocusCard(
        onClick = onClick,
        container = if (on) look.accent.copy(alpha = 0.85f) else look.card,
        focusedContainer = if (on) look.accent else look.cardFocused,
        edge = look.edge,
        corner = 18.dp,
        focusedScale = 1.06f,
        modifier = modifier,
    ) {
        val ink = if (on) look.onAccent else look.ink
        Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            // Nothing look: dot-matrix numbers instead of colour emoji.
            if (look.mono != null) Text("%02d".format(index + 1), fontSize = if (compact) 18.sp else 32.sp, fontFamily = NothingLook.Dot, fontWeight = FontWeight.ExtraBold, color = if (on) ink else look.accent)
            else Text(o.emoji, fontSize = if (compact) 20.sp else 34.sp, color = ink)
            Spacer(Modifier.height(if (compact) 2.dp else 8.dp))
            Text(o.label, fontSize = if (compact) 13.sp else 17.sp, fontWeight = FontWeight.SemiBold, color = ink, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (o.hint.isNotBlank() && !compact) Text(o.hint, fontSize = 12.sp, color = if (on) ink else look.soft, textAlign = TextAlign.Center, maxLines = 2)
        }
        if (on) Text("✓", fontSize = 16.sp, fontWeight = FontWeight.Black, color = ink, modifier = Modifier.align(Alignment.TopEnd).padding(horizontal = 10.dp, vertical = 6.dp))
    }
}

/** Two titles still in the running, side by side. */
@Composable
private fun FaceOff(two: List<AngItem>, look: QuizLook, onAnswer: (List<String>) -> Unit, onSeen: (AngItem) -> Unit, onFocus: (AngItem) -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Row(verticalAlignment = Alignment.CenterVertically) {
        two.forEachIndexed { i, item ->
            if (i == 1) Text(
                "VS", fontSize = 28.sp, fontWeight = FontWeight.Black, color = look.accent,
                fontFamily = if (look.mono != null) NothingLook.Dot else null, modifier = Modifier.padding(horizontal = 20.dp),
            )
            FocusCard(
                onClick = { onAnswer(listOf(item.key)) },
                onLongClick = { onSeen(item) },
                container = look.card, focusedContainer = look.cardFocused, edge = look.edge, corner = 18.dp, focusedScale = 1.04f,
                modifier = (if (i == 0) Modifier.focusRequester(focus) else Modifier).size(388.dp, 240.dp).onFocusChanged { if (it.hasFocus) onFocus(item) },
            ) {
                Row(Modifier.fillMaxSize()) {
                    AsyncImage(item.imageUrl, item.title, Modifier.size(160.dp, 240.dp), contentScale = ContentScale.Crop)
                    Column(Modifier.padding(16.dp)) {
                        Text(item.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = look.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(item.detail, fontSize = 12.sp, color = look.accent, maxLines = 1)
                        Spacer(Modifier.height(8.dp))
                        Text(item.overview, fontSize = 12.sp, lineHeight = 16.sp, color = look.soft, maxLines = 8, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
    Spacer(Modifier.height(20.dp))
    PillButton("Neither", look) { onAnswer(listOf(Quiz.NEITHER)) }
}

@Composable
private fun Thinking(message: String, look: QuizLook) {
    // Something keeps the selection while there's nothing to select.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val t = rememberInfiniteTransition(label = "thinking")
    val phase = t.animateFloat(0f, 3f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "dots")
    Column(Modifier.fillMaxSize().focusRequester(focus).focusable(), Arrangement.Center, Alignment.CenterHorizontally) {
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(3) { i ->
                Box(Modifier.size(20.dp).graphicsLayer {
                    val d = kotlin.math.abs(phase.value - i - 0.5f).let { minOf(it, 3f - it) }
                    val s = 1.5f - d.coerceAtMost(1f) * 0.8f
                    scaleX = s; scaleY = s
                }.background(look.accent, CircleShape))
            }
        }
        Spacer(Modifier.height(28.dp))
        Text(message, fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = look.ink)
    }
}

@Composable
private fun Results(
    state: QuizState,
    look: QuizLook,
    onOpen: (AngItem) -> Unit,
    onSeen: (AngItem) -> Unit,
    onUndo: () -> Unit,
    onMore: () -> Unit,
    onRestart: () -> Unit,
    focused: AngItem?,
    onFocus: (AngItem) -> Unit,
) {
    val first = remember { FocusRequester() }
    LaunchedEffect(state.picks.isNotEmpty()) { if (state.picks.isNotEmpty()) runCatching { first.requestFocus() } }
    val now = state.picks.firstOrNull { it.item.key == focused?.key } ?: state.picks.firstOrNull()

    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        Text(if (state.picks.isEmpty()) "Hmm." else "Tonight's shortlist", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = look.ink)
        Spacer(Modifier.width(16.dp))
        Text(
            state.note.ifBlank { "Select to play · hold select if you've seen it" },
            fontSize = 13.sp, color = if (state.note.isBlank()) look.soft else look.accent, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(bottom = 4.dp),
        )
    }
    // The selected pick, in words. Fixed height, so nothing below moves.
    Column(Modifier.height(100.dp).width(820.dp).padding(top = 6.dp)) {
        now?.let { p ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(p.item.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = look.ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                Spacer(Modifier.width(12.dp))
                if (p.scores.isNotBlank()) Text(p.scores, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = look.accent, maxLines = 1)
                else RatingTag(p.item.ratingRef, true, always = true)
            }
            Text(p.facts, fontSize = 13.sp, color = look.soft, maxLines = 1)
            Text(p.item.overview, fontSize = 13.sp, lineHeight = 17.sp, color = look.ink.copy(alpha = 0.85f), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
    Spacer(Modifier.height(10.dp))
    Row(Modifier.height(252.dp), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
        // By position, not by title: when a seen one is replaced, the selection stays put.
        state.picks.forEachIndexed { i, p ->
            PickCard(p, i, look, if (i == 0) Modifier.focusRequester(first) else Modifier, { onOpen(p.item) }, { onSeen(p.item) }) { onFocus(p.item) }
        }
    }
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        PillButton("Start over", look, autoFocus = state.picks.isEmpty(), onClick = onRestart)
        if (state.hasMore) PillButton("Show me others", look, onClick = onMore)
        state.justSeen?.let { PillButton("Undo: haven't seen ${it.title.take(28)}", look, onClick = onUndo) }
    }
}

/** A pick, turned over like a card when it's dealt. */
@Composable
private fun PickCard(p: Pick, index: Int, look: QuizLook, modifier: Modifier, onClick: () -> Unit, onSeen: () -> Unit, onFocus: () -> Unit) {
    val turn = remember(p.item.key) { Animatable(0f) }
    LaunchedEffect(p.item.key) { delay(index * 110L); turn.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) }
    var focused by remember { mutableStateOf(false) }
    // A new title sliding into the selected spot counts as selecting it.
    LaunchedEffect(p.item.key, focused) { if (focused) onFocus() }
    Column(Modifier.width(134.dp).padding(top = 8.dp)) {
        FocusCard(
            onClick = onClick, onLongClick = onSeen, container = look.card, edge = look.edge, corner = 14.dp,
            modifier = modifier.size(126.dp, 189.dp).onFocusChanged { focused = it.hasFocus }
                .graphicsLayer { rotationY = (1 - turn.value) * 90f; cameraDistance = 14f * density },
        ) {
            if (p.item.imageUrl != null) AsyncImage(p.item.imageUrl, p.item.title, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Text(p.item.title, fontSize = 14.sp, color = look.ink, textAlign = TextAlign.Center, modifier = Modifier.align(Alignment.Center).padding(10.dp))
            p.item.badge?.let {
                Text(it, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = look.onAccent,
                    modifier = Modifier.align(Alignment.TopStart).padding(8.dp).background(look.accent, RoundedCornerShape(7.dp)).padding(horizontal = 7.dp, vertical = 2.dp))
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(p.item.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = look.ink)
        Text(p.why.joinToString(" · ").ifBlank { p.item.detail }, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = look.accent)
    }
}

@Composable
private fun PillButton(text: String, look: QuizLook, strong: Boolean = false, autoFocus: Boolean = false, onClick: () -> Unit) {
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    FocusCard(
        onClick = onClick,
        container = if (strong) look.accent else look.card,
        focusedContainer = if (strong) look.accent else look.cardFocused,
        edge = if (strong) null else look.edge,
        corner = 22.dp, focusedScale = 1.05f,
        modifier = Modifier.focusRequester(focus).height(42.dp),
    ) {
        Text(look.label(text), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, fontFamily = look.mono, color = if (strong) look.onAccent else look.ink, maxLines = 1,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 20.dp))
    }
}
