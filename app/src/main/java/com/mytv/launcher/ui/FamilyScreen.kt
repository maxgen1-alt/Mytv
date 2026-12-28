@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.mytv.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.mytv.launcher.family.Family
import com.mytv.launcher.family.FamilyStore
import com.mytv.launcher.family.Layout
import com.mytv.launcher.family.Person
import com.mytv.launcher.family.Tree

/** One column of the tree, and one row, on screen. */
private val COL = 88.dp
private val ROW = 124.dp
private val NODE = 78.dp

/**
 * The whole family on one screen.
 *
 * Everyone is drawn at once, a row per generation, with the lines between
 * them: you can see the shape of the family before you read a single name.
 * Moving the remote walks from person to person. Pressing select zooms into
 * whoever you are on, their parents, their brothers and sisters, their
 * children, and opens what is known about them. Back zooms out again.
 */
@Composable
fun FamilyScreen() {
    val context = LocalContext.current
    LaunchedEffect(Unit) {
        FamilyStore.loadLocal(context)
        FamilyStore.refresh(context)
    }
    val tree = Family.tree
    if (tree.people.isEmpty()) {
        Box(Modifier.fillMaxSize().background(Palette.Background), contentAlignment = Alignment.Center) {
            Text("Loading the family...", color = Palette.InkSoft, fontSize = 16.sp)
        }
        return
    }

    val layout = remember(tree) { Layout(tree) }
    var onPerson by remember(tree) { mutableStateOf(Family.ROOT) }
    var close by remember(tree) { mutableStateOf(false) }
    val person = tree[onPerson] ?: tree[Family.ROOT] ?: return

    BackHandler(enabled = close) { close = false }

    // Whoever is in front: them, the people either side of them, and the
    // generations directly above and below. Everyone else fades back.
    val near = remember(person, tree) {
        (listOf(person) + tree.parents(person) + tree.children(person) +
            tree.partners(person) + tree.siblings(person) + tree.relatives(person))
            .map { it.id }.toSet()
    }

    val tint by animateColorAsState(
        Color(person.branch.color).copy(alpha = 0.16f),
        tween(700, easing = FastOutSlowInEasing), label = "branch",
    )

    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.Background).background(tint)) {
        val wide = maxWidth
        val tall = maxHeight
        val contentWide = COL * layout.columns
        val contentTall = ROW * layout.rowCount

        // Zoomed out, the whole tree fits with room for the header. Zoomed in,
        // a name is comfortable to read from the sofa.
        val fit = minOf(
            (wide - 60.dp) / contentWide,
            (tall - 150.dp) / contentTall,
        ).coerceIn(0.28f, 1f)
        val target = if (close) maxOf(fit * 2.4f, 1.05f) else fit

        val spot = layout.spots[person.id]
        val scale by animateFloatAsState(target, tween(620, easing = FastOutSlowInEasing), label = "scale")
        // Zoomed out we centre the tree; zoomed in we centre the person, and
        // leave the right third of the screen for their card.
        val wantX = if (!close || spot == null) (wide.value - contentWide.value * scale) / 2f
        else wide.value * 0.33f - (spot.x + 0.5f) * COL.value * scale
        val wantY = if (!close || spot == null) (tall.value - contentTall.value * scale) / 2f + 14f
        else tall.value * 0.46f - (spot.row + 0.5f) * ROW.value * scale
        val panX by animateFloatAsState(wantX, tween(620, easing = FastOutSlowInEasing), label = "panX")
        val panY by animateFloatAsState(wantY, tween(620, easing = FastOutSlowInEasing), label = "panY")

        Box(
            Modifier
                .size(contentWide, contentTall)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = panX * density
                    translationY = panY * density
                    transformOrigin = TransformOrigin(0f, 0f)
                },
        ) {
            TreeLines(layout, tree, near, close)
            layout.spots.forEach { (id, at) ->
                val who = tree[id] ?: return@forEach
                PersonNode(
                    person = who,
                    dim = close && id !in near,
                    onFocus = { onPerson = id },
                    onClick = { onPerson = id; close = true },
                    modifier = Modifier.offset(x = COL * at.x - (NODE - COL) / 2, y = ROW * at.row),
                    focusFirst = id == Family.ROOT,
                )
            }
        }

        // Header, and the name of whoever the remote is on.
        Column(Modifier.align(Alignment.TopStart).padding(start = 44.dp, top = 26.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Family", color = Palette.Ink, fontSize = 27.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.width(14.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(8.dp))
                        .background(Color(person.branch.color).copy(alpha = 0.22f))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(person.branch.label, color = Color(person.branch.color), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            Text(
                person.name.substringBefore(" (") + generationLabel(tree, person.id),
                color = Palette.InkSoft, fontSize = 14.sp,
            )
        }

        Text(
            if (close) "Back to the whole tree" else "Select someone to open them  ·  ${tree.people.size} people  ·  ${tree.withPictures} photographs",
            color = Palette.InkSoft, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 44.dp, bottom = 22.dp),
        )

        AnimatedVisibility(
            visible = close,
            enter = slideInHorizontally(tween(520, easing = FastOutSlowInEasing)) { it } + fadeIn(tween(380)),
            exit = slideOutHorizontally(tween(420, easing = FastOutSlowInEasing)) { it } + fadeOut(tween(220)),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            PersonCard(person, tree, Modifier.width(430.dp).padding(end = 34.dp))
        }
    }
}

private fun generationLabel(tree: Tree, id: String): String = when (val g = tree.generation(id)) {
    0 -> ""
    in 1..99 -> "   ·   $g ${if (g == 1) "generation" else "generations"} back"
    else -> "   ·   ${-g} down"
}

/** Parents to children, husbands to wives, and the links we cannot place properly yet. */
@Composable
private fun TreeLines(layout: Layout, tree: Tree, near: Set<String>, close: Boolean) {
    Canvas(Modifier.fillMaxSize()) {
        val col = COL.toPx()
        val row = ROW.toPx()
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 12f))
        fun centre(id: String): Offset? = layout.spots[id]?.let {
            Offset((it.x + 0.5f) * col, it.row * row + NODE.toPx() / 2)
        }
        layout.lines.forEach { line ->
            val a = centre(line.from) ?: return@forEach
            val b = centre(line.to) ?: return@forEach
            val lit = !close || (line.from in near && line.to in near)
            val person = tree[line.to] ?: return@forEach
            val colour = Color(person.branch.color).copy(alpha = if (lit) 0.5f else 0.12f)
            when (line.kind) {
                Layout.Line.Kind.COUPLE ->
                    drawLine(colour.copy(alpha = if (lit) 0.75f else 0.15f), a, b, strokeWidth = 3f)
                Layout.Line.Kind.PARENT -> {
                    val top = a + Offset(0f, NODE.toPx() / 2 - 6f)
                    val bottom = b - Offset(0f, NODE.toPx() / 2 - 6f)
                    val path = Path().apply {
                        moveTo(top.x, top.y)
                        cubicTo(top.x, (top.y + bottom.y) / 2, bottom.x, (top.y + bottom.y) / 2, bottom.x, bottom.y)
                    }
                    drawPath(path, colour, style = Stroke(width = if (lit) 2.6f else 1.6f))
                }
                else -> drawLine(colour, a, b, strokeWidth = 2f, pathEffect = dash)
            }
        }
    }
}

@Composable
private fun PersonNode(
    person: Person,
    dim: Boolean,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier,
    focusFirst: Boolean,
) {
    var focused by remember { mutableStateOf(false) }
    val grow by animateFloatAsState(if (focused) 1.18f else 1f, tween(260, easing = FastOutSlowInEasing), label = "grow")
    val fade by animateFloatAsState(if (dim && !focused) 0.22f else 1f, tween(420), label = "fade")
    val first = remember { FocusRequester() }
    LaunchedEffect(focusFirst) { if (focusFirst) runCatching { first.requestFocus() } }

    Column(
        modifier
            .width(NODE)
            .alpha(fade)
            .graphicsLayer { scaleX = grow; scaleY = grow }
            .then(if (focusFirst) Modifier.focusRequester(first) else Modifier)
            .onFocusChanged { if (it.isFocused) { focused = true; onFocus() } else focused = false }
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(person, 52.dp, ring = focused)
        Spacer(Modifier.height(5.dp))
        Text(
            person.name.substringBefore(" (").substringBefore(",").substringBefore(" "),
            color = if (focused) Palette.Ink else Palette.Ink.copy(alpha = 0.82f),
            fontSize = 11.sp,
            fontWeight = if (focused) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun PersonCard(p: Person, tree: Tree, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0xE60E0F12))
            .border(1.dp, Color(p.branch.color).copy(alpha = 0.4f), RoundedCornerShape(22.dp))
            .padding(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(p, 86.dp, ring = false)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(p.name, color = Palette.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp)
                val line = listOf(p.years, p.place).filter { it.isNotEmpty() }.joinToString("  ·  ")
                if (line.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(line, color = Color(p.branch.color), fontSize = 14.sp)
                }
                if (p.living) {
                    Spacer(Modifier.height(3.dp))
                    Text("Living  ·  name only", color = Palette.InkSoft, fontSize = 11.sp)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        p.facts.forEach { fact ->
            Row(Modifier.padding(bottom = 10.dp)) {
                Box(Modifier.padding(top = 7.dp).size(5.dp).clip(CircleShape).background(Color(p.branch.color)))
                Spacer(Modifier.width(11.dp))
                Text(fact, color = Palette.Ink.copy(alpha = 0.86f), fontSize = 14.sp, lineHeight = 19.sp)
            }
        }
        if (p.facts.isEmpty()) {
            Text(
                if (p.living) "No details kept here. Living people are names only."
                else "Nothing more is known yet.",
                color = Palette.InkSoft, fontSize = 13.sp,
            )
        }
        val family = listOf(
            "Parents" to tree.parents(p),
            "Children" to tree.children(p),
            "Brothers and sisters" to tree.siblings(p),
        ).filter { it.second.isNotEmpty() }
        if (family.isNotEmpty()) Spacer(Modifier.height(6.dp))
        family.forEach { (title, people) ->
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("$title: ", color = Palette.InkSoft, fontSize = 12.sp)
                Text(
                    people.joinToString(", ") { it.name.substringBefore(" (").substringBefore(",") },
                    color = Palette.Ink.copy(alpha = 0.75f), fontSize = 12.sp, lineHeight = 16.sp,
                )
            }
        }
    }
}

/** A photograph where we have one, otherwise the initials on the branch's colour. */
@Composable
private fun Avatar(p: Person, size: Dp, ring: Boolean) {
    val edge by animateColorAsState(
        if (ring) Color.White else Color(p.branch.color).copy(alpha = 0.55f),
        tween(240), label = "edge",
    )
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(p.branch.color).copy(alpha = if (p.hasPicture) 0.1f else 0.3f))
            .border(if (ring) 3.dp else 2.dp, edge, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val res = p.photoRes
        if (res != null) {
            Image(
                painter = painterResource(res),
                contentDescription = p.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else if (!p.photoUrl.isNullOrBlank()) {
            AsyncImage(
                model = p.photoUrl,
                contentDescription = p.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape),
            )
        } else {
            Text(
                initials(p.name),
                color = Palette.Ink.copy(alpha = 0.92f),
                fontSize = (size.value / 3f).sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private fun initials(name: String): String =
    name.substringBefore(" (").substringBefore(",")
        .split(" ").filter { it.isNotBlank() }.take(2)
        .map { it.first().uppercaseChar() }.joinToString("")
