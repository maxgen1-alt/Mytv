@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.mytv.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import kotlin.math.sin

/** One column of the tree, and one row, on screen. */
private val COL = 88.dp
private val ROW = 124.dp
private val NODE = 78.dp

/**
 * The whole family on one screen.
 *
 * Everyone is drawn at once, a row per generation, with the lines between
 * them: you can see the shape of the family before you read a single name.
 * Maximilian and Angelica are the middle of it, and the two families grow
 * away to either side.
 *
 * Land on anybody and their bloodline lights up: every line of descent from
 * them back to the oldest person known on their side turns bright, and a
 * spark runs down each of those lines, ancestor to child, over and over.
 * Press select to zoom in and read what is known. Back zooms out again.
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
    // Everyone this person descends from, however far back.
    val bloodline = remember(person, tree) { tree.ancestorsOf(person) + person.id }

    // The whole screen takes on the colour of whoever you are on.
    val hue by animateColorAsState(
        Color(person.branch.color), tween(700, easing = FastOutSlowInEasing), label = "hue",
    )
    // One clock for everything that never stops moving.
    val forever = rememberInfiniteTransition(label = "forever")
    val spark by forever.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing), RepeatMode.Restart), label = "spark",
    )
    val breath by forever.animateFloat(
        0f, 1f, infiniteRepeatable(tween(2200, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "breath",
    )
    // Everyone arrives a generation at a time, oldest first, on first sight.
    var arrived by remember(tree) { mutableStateOf(false) }
    LaunchedEffect(tree) { arrived = true }

    BoxWithConstraints(Modifier.fillMaxSize().background(Palette.Background)) {
        val wide = maxWidth
        val tall = maxHeight
        val contentWide = COL * layout.columns
        val contentTall = ROW * layout.rowCount

        // A slow wash of the branch's colour behind everything, breathing.
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    listOf(hue.copy(alpha = 0.20f + 0.06f * breath), Color.Transparent),
                    center = Offset(wide.value * 1.9f, tall.value * 2.6f),
                    radius = (wide.value + tall.value) * 1.5f,
                ),
            ),
        )

        // Zoomed out, the whole tree fits with room for the header. Zoomed in,
        // a name is comfortable to read from the sofa.
        val fit = minOf(
            (wide - 60.dp) / contentWide,
            (tall - 150.dp) / contentTall,
        ).coerceIn(0.28f, 1f)
        val target = if (close) maxOf(fit * 2.4f, 1.05f) else fit

        val spot = layout.spots[person.id]
        // Springs, not easings: the tree settles into place like a real thing
        // rather than sliding to a stop.
        val glide = spring<Float>(dampingRatio = 0.72f, stiffness = Spring.StiffnessVeryLow)
        val scale by animateFloatAsState(target, glide, label = "scale")
        // Zoomed out we centre the tree; zoomed in we centre the person, and
        // leave the right third of the screen for their card.
        val wantX = if (!close || spot == null) (wide.value - contentWide.value * scale) / 2f
        else wide.value * 0.33f - (spot.x + 0.5f) * COL.value * scale
        val wantY = if (!close || spot == null) (tall.value - contentTall.value * scale) / 2f + 14f
        else tall.value * 0.46f - (spot.row + 0.5f) * ROW.value * scale
        val panX by animateFloatAsState(wantX, glide, label = "panX")
        val panY by animateFloatAsState(wantY, glide, label = "panY")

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
            TreeLines(layout, tree, near, bloodline, close, spark, breath, person.id)
            layout.spots.forEach { (id, at) ->
                val who = tree[id] ?: return@forEach
                PersonNode(
                    person = who,
                    dim = close && id !in near,
                    kin = id in bloodline,
                    arrived = arrived,
                    delay = at.row * 70,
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
                        .background(
                            Brush.horizontalGradient(
                                listOf(hue.copy(alpha = 0.34f), Color(person.branch.glow).copy(alpha = 0.14f)),
                            ),
                        )
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        person.branch.label,
                        color = Color(person.branch.glow),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Text(
                person.name.substringBefore(" (") + generationLabel(tree, person.id),
                color = Palette.InkSoft, fontSize = 14.sp,
            )
        }

        val back = bloodline.size - 1
        Text(
            when {
                close -> "Back to the whole tree"
                back > 0 -> "$back known before them  ·  ${tree.people.size} people  ·  ${tree.withPictures} photographs"
                else -> "Select someone to open them  ·  ${tree.people.size} people  ·  ${tree.withPictures} photographs"
            },
            color = Palette.InkSoft, fontSize = 12.sp,
            modifier = Modifier.align(Alignment.BottomStart).padding(start = 44.dp, bottom = 22.dp),
        )

        AnimatedVisibility(
            visible = close,
            enter = slideInHorizontally(spring(0.7f, Spring.StiffnessLow)) { it } +
                fadeIn(tween(380)) + scaleIn(tween(460), initialScale = 0.92f),
            exit = slideOutHorizontally(tween(420, easing = FastOutSlowInEasing)) { it } +
                fadeOut(tween(220)) + scaleOut(tween(300), targetScale = 0.94f),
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

/** Where a cubic curve has got to, a fraction of the way along. */
private fun along(a: Offset, c1: Offset, c2: Offset, b: Offset, t: Float): Offset {
    val u = 1f - t
    return Offset(
        u * u * u * a.x + 3f * u * u * t * c1.x + 3f * u * t * t * c2.x + t * t * t * b.x,
        u * u * u * a.y + 3f * u * u * t * c1.y + 3f * u * t * t * c2.y + t * t * t * b.y,
    )
}

/**
 * Parents to children, husbands to wives, and the links we cannot place yet.
 *
 * The lines of the focused person's own descent are drawn brighter than the
 * rest, in the colour of their branch, with a spark running down each one.
 */
@Composable
private fun TreeLines(
    layout: Layout,
    tree: Tree,
    near: Set<String>,
    bloodline: Set<String>,
    close: Boolean,
    spark: Float,
    breath: Float,
    on: String,
) {
    Canvas(Modifier.fillMaxSize()) {
        val col = COL.toPx()
        val row = ROW.toPx()
        val half = NODE.toPx() / 2
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 12f))
        fun centre(id: String): Offset? = layout.spots[id]?.let {
            Offset((it.x + 0.5f) * col, it.row * row + half)
        }

        // A halo behind whoever the remote is on, breathing in and out.
        val who = tree[on]
        val at = centre(on)
        if (who != null && at != null) {
            val ring = Color(who.branch.glow)
            val reach = half * (2.5f + 0.5f * breath)
            drawCircle(
                Brush.radialGradient(
                    listOf(ring.copy(alpha = 0.3f), Color.Transparent),
                    center = at, radius = reach,
                ),
                radius = reach, center = at,
            )
        }

        layout.lines.forEach { line ->
            val a = centre(line.from) ?: return@forEach
            val b = centre(line.to) ?: return@forEach
            val person = tree[line.to] ?: return@forEach
            val lit = !close || (line.from in near && line.to in near)
            // A line of descent belongs to the bloodline only if both ends do.
            val kin = line.kind == Layout.Line.Kind.PARENT &&
                line.from in bloodline && line.to in bloodline
            val base = Color(person.branch.color)
            val bright = Color(person.branch.glow)
            val colour = when {
                kin -> bright.copy(alpha = 0.9f)
                lit -> base.copy(alpha = 0.42f)
                else -> base.copy(alpha = 0.1f)
            }
            when (line.kind) {
                Layout.Line.Kind.COUPLE ->
                    drawLine(
                        Brush.linearGradient(
                            listOf(Color(tree[line.from]?.branch?.color ?: person.branch.color), base),
                            start = a, end = b,
                        ),
                        a, b,
                        strokeWidth = if (lit) 3.4f else 1.6f,
                        alpha = if (lit) 0.8f else 0.14f,
                    )
                Layout.Line.Kind.PARENT -> {
                    val top = a + Offset(0f, half - 6f)
                    val bottom = b - Offset(0f, half - 6f)
                    val mid = (top.y + bottom.y) / 2
                    val c1 = Offset(top.x, mid)
                    val c2 = Offset(bottom.x, mid)
                    val path = Path().apply {
                        moveTo(top.x, top.y)
                        cubicTo(c1.x, c1.y, c2.x, c2.y, bottom.x, bottom.y)
                    }
                    // A soft wide pass underneath makes a bloodline glow.
                    if (kin) drawPath(path, bright.copy(alpha = 0.16f), style = Stroke(width = 9f))
                    drawPath(
                        path, colour,
                        style = Stroke(width = if (kin) 3.2f else if (lit) 2.4f else 1.5f),
                    )
                    if (kin) {
                        // The spark: ancestor at the top, this person at the
                        // bottom, running down over and over.
                        val on = along(top, c1, c2, bottom, spark)
                        val fade = sin(spark * Math.PI).toFloat()
                        drawCircle(bright.copy(alpha = 0.22f * fade), radius = 8f, center = on)
                        drawCircle(bright.copy(alpha = 0.85f * fade), radius = 3.4f, center = on)
                    }
                }
                // A marriage that ended: thin and broken, so it reads at a
                // glance as something that was rather than something that is.
                Layout.Line.Kind.FORMER -> drawLine(
                    colour, a, b, strokeWidth = if (lit) 1.9f else 1.2f,
                    alpha = if (lit) 0.45f else 0.12f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(5f, 11f)),
                )
                // Brothers and sisters: dotted, and rounded so the dots read
                // as beads rather than dashes.
                Layout.Line.Kind.SIBLING -> drawLine(
                    colour, a, b, strokeWidth = if (lit) 2.4f else 1.4f,
                    alpha = if (lit) 0.6f else 0.14f,
                    cap = StrokeCap.Round,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(0.1f, 9f)),
                )
                else -> drawLine(colour, a, b, strokeWidth = 2f, pathEffect = dash)
            }
        }
    }
}

@Composable
private fun PersonNode(
    person: Person,
    dim: Boolean,
    kin: Boolean,
    arrived: Boolean,
    delay: Int,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier,
    focusFirst: Boolean,
) {
    var focused by remember { mutableStateOf(false) }
    // A proper spring on focus, so landing on someone has a little weight.
    val grow by animateFloatAsState(
        if (focused) 1.22f else 1f,
        spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow), label = "grow",
    )
    val fade by animateFloatAsState(if (dim && !focused) 0.2f else 1f, tween(420), label = "fade")
    // Arriving: each generation drops in a moment after the one above it.
    val born by animateFloatAsState(
        if (arrived) 1f else 0f,
        spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow), label = "born",
    )
    val show by animateFloatAsState(
        if (arrived) 1f else 0f, tween(420, delayMillis = delay), label = "show",
    )
    val first = remember { FocusRequester() }
    LaunchedEffect(focusFirst) { if (focusFirst) runCatching { first.requestFocus() } }

    Column(
        modifier
            .width(NODE)
            .alpha(fade * show)
            .graphicsLayer {
                scaleX = grow * (0.86f + 0.14f * born)
                scaleY = grow * (0.86f + 0.14f * born)
                translationY = (1f - born) * 34f * this.density
            }
            .then(if (focusFirst) Modifier.focusRequester(first) else Modifier)
            .onFocusChanged { if (it.isFocused) { focused = true; onFocus() } else focused = false }
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Avatar(person, 52.dp, ring = focused, kin = kin)
        Spacer(Modifier.height(5.dp))
        Text(
            person.name.substringBefore(" (").substringBefore(",").substringBefore(" "),
            color = when {
                focused -> Color(person.branch.glow)
                kin -> Palette.Ink
                else -> Palette.Ink.copy(alpha = 0.78f)
            },
            fontSize = 11.sp,
            fontWeight = if (focused || kin) FontWeight.Bold else FontWeight.Normal,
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
            .background(
                Brush.verticalGradient(
                    listOf(Color(p.branch.color).copy(alpha = 0.16f), Color.Transparent),
                ),
            )
            .border(1.dp, Color(p.branch.color).copy(alpha = 0.5f), RoundedCornerShape(22.dp))
            .padding(24.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(p, 86.dp, ring = false, kin = true)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(p.name, color = Palette.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, lineHeight = 24.sp)
                val line = listOf(p.years, p.place).filter { it.isNotEmpty() }.joinToString("  ·  ")
                if (line.isNotEmpty()) {
                    Spacer(Modifier.height(3.dp))
                    Text(line, color = Color(p.branch.glow), fontSize = 14.sp)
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
                Box(
                    Modifier.padding(top = 7.dp).size(5.dp).clip(CircleShape)
                        .background(Color(p.branch.glow)),
                )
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
private fun Avatar(p: Person, size: Dp, ring: Boolean, kin: Boolean) {
    val base = Color(p.branch.color)
    val bright = Color(p.branch.glow)
    val edge by animateColorAsState(
        when {
            ring -> bright
            kin -> base.copy(alpha = 0.85f)
            else -> base.copy(alpha = 0.4f)
        },
        tween(260), label = "edge",
    )
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    listOf(
                        lerp(base, bright, 0.3f).copy(alpha = if (p.hasPicture) 0.14f else 0.46f),
                        base.copy(alpha = if (p.hasPicture) 0.08f else 0.2f),
                    ),
                ),
            )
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
                color = Palette.Ink.copy(alpha = 0.94f),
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
