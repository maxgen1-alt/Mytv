@file:OptIn(ExperimentalTvMaterial3Api::class, androidx.compose.animation.ExperimentalAnimationApi::class)

package com.mytv.launcher.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import com.mytv.launcher.family.Family
import com.mytv.launcher.family.FamilyStore
import com.mytv.launcher.family.Person
import com.mytv.launcher.family.Tree

/**
 * The family tree, built for a remote control: one person in the middle, the
 * people around them in rows you can step onto. Choosing a parent climbs a
 * generation and everything slides downward, as if the tree itself scrolled up.
 */
@Composable
fun FamilyScreen() {
    val context = LocalContext.current
    // Whatever we already have goes up at once; a newer family.json from the
    // repository swaps in behind it, usually within a second or two.
    LaunchedEffect(Unit) {
        FamilyStore.loadLocal(context)
        FamilyStore.refresh(context)
    }
    val tree = Family.tree
    var currentId by remember { mutableStateOf(Family.ROOT) }
    // +1 when we climb to an older generation, -1 going down, 0 sideways.
    var direction by remember { mutableStateOf(0) }
    val trail = remember { mutableStateOf(listOf(Family.ROOT)) }

    val person = tree[currentId] ?: tree[Family.ROOT] ?: run {
        Box(Modifier.fillMaxSize().background(Palette.Background), contentAlignment = Alignment.Center) {
            Text("Loading the family...", color = Palette.InkSoft, fontSize = 16.sp)
        }
        return
    }
    val go: (Person, Int) -> Unit = { p, dir ->
        if (p.id != currentId) {
            direction = dir
            trail.value = (trail.value + p.id).takeLast(6)
            currentId = p.id
        }
    }

    val tint by animateColorAsState(
        Color(person.branch.color).copy(alpha = 0.22f),
        tween(700, easing = FastOutSlowInEasing),
        label = "branch",
    )

    Box(
        Modifier
            .fillMaxSize()
            .background(Palette.Background)
            .background(Brush.radialGradient(listOf(tint, Color.Transparent), radius = 1400f)),
    ) {
        Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 30.dp)) {

            FamilyHeader(person, trail.value, tree)

            Spacer(Modifier.height(18.dp))

            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(36.dp)) {

                // The person themselves: slides in from whichever way we moved.
                AnimatedContent(
                    targetState = person,
                    transitionSpec = {
                        val h = if (direction >= 0) 1 else -1
                        (slideInVertically(tween(460, easing = FastOutSlowInEasing)) { it / 3 * -h } +
                            fadeIn(tween(340)) + scaleIn(tween(460, easing = FastOutSlowInEasing), initialScale = 0.92f))
                            .togetherWith(
                                slideOutVertically(tween(460, easing = FastOutSlowInEasing)) { it / 3 * h } +
                                    fadeOut(tween(220)) + scaleOut(tween(460), targetScale = 0.94f),
                            )
                    },
                    modifier = Modifier.width(470.dp).fillMaxHeight(),
                    label = "person",
                ) { p -> PersonCard(p) }

                // Parents first, so climbing the tree is the easy move. Whichever
                // row comes first takes the focus when a new person opens.
                val rows = listOf(
                    Triple("Parents", tree.parents(person), 1),
                    Triple("Partner", tree.partners(person), 0),
                    Triple("Brothers and sisters", tree.siblings(person), 0),
                    Triple("Children", tree.children(person), -1),
                    Triple("Related", tree.relatives(person), 0),
                ).filter { it.second.isNotEmpty() }

                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                    rows.forEachIndexed { i, (title, people, dir) ->
                        RelationRow(title, people, person, autofocus = i == 0) { go(it, dir) }
                    }
                }
            }

            Text(
                "Press back to leave  ·  ${tree.people.size} people  ·  ${tree.withPictures} photographs" +
                    if (Family.updated.isNotBlank()) "  ·  last added to ${Family.updated}" else "",
                color = Palette.InkSoft, fontSize = 13.sp,
            )
        }
    }
}

@Composable
private fun FamilyHeader(person: Person, trail: List<String>, tree: Tree) {
    val gen = tree.generation(person.id)
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Family", color = Palette.Ink, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(16.dp))
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color(person.branch.color).copy(alpha = 0.22f))
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Text(person.branch.label, color = Color(person.branch.color), fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(12.dp))
            Text(
                when {
                    gen > 0 -> "$gen ${if (gen == 1) "generation" else "generations"} back"
                    gen < 0 -> "${-gen} down"
                    else -> "Your generation"
                },
                color = Palette.InkSoft, fontSize = 14.sp,
            )
        }
        Spacer(Modifier.height(6.dp))
        // The path you took to get here, oldest step first.
        Text(
            trail.mapNotNull { tree[it]?.name?.substringBefore(" (")?.substringBefore(",") }.joinToString("  ›  "),
            color = Palette.InkSoft.copy(alpha = 0.7f), fontSize = 12.sp, maxLines = 1,
        )
    }
}

@Composable
private fun PersonCard(p: Person) {
    Column(
        Modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(22.dp))
            .background(Color(0x14FFFFFF))
            .border(1.dp, Color(p.branch.color).copy(alpha = 0.35f), RoundedCornerShape(22.dp))
            .padding(26.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(p, 108.dp)
            Spacer(Modifier.width(18.dp))
            Column {
                Text(p.name, color = Palette.Ink, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                if (p.years.isNotEmpty() || p.place.isNotEmpty()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        listOf(p.years, p.place).filter { it.isNotEmpty() }.joinToString("  ·  "),
                        color = Color(p.branch.color), fontSize = 15.sp,
                    )
                }
                if (p.living) {
                    Spacer(Modifier.height(4.dp))
                    Text("Living  ·  name only", color = Palette.InkSoft, fontSize = 12.sp)
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        p.facts.forEach { fact ->
            Row(Modifier.padding(bottom = 12.dp)) {
                Box(Modifier.padding(top = 7.dp).size(5.dp).clip(CircleShape).background(Color(p.branch.color)))
                Spacer(Modifier.width(12.dp))
                Text(fact, color = Palette.Ink.copy(alpha = 0.86f), fontSize = 15.sp, lineHeight = 21.sp)
            }
        }
        if (p.facts.isEmpty()) {
            Text(
                if (p.living) "No details kept here. Living people are names only."
                else "Nothing more is known yet.",
                color = Palette.InkSoft, fontSize = 14.sp,
            )
        }
    }
}

@Composable
private fun RelationRow(
    title: String,
    people: List<Person>,
    current: Person,
    autofocus: Boolean = false,
    onPick: (Person) -> Unit,
) {
    if (people.isEmpty()) return
    val first = remember { FocusRequester() }
    LaunchedEffect(current.id) {
        if (autofocus) runCatching { first.requestFocus() }
    }
    Column(Modifier.padding(bottom = 18.dp)) {
        Text(title.uppercase(), color = Palette.InkSoft, fontSize = 11.sp, letterSpacing = 1.6.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(end = 24.dp),
            modifier = Modifier.height(132.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items(people, key = { it.id }) { other ->
                PersonChip(
                    other,
                    modifier = if (autofocus && other.id == people.first().id) Modifier.focusRequester(first) else Modifier,
                    onClick = { onPick(other) },
                )
            }
        }
    }
}

@Composable
private fun PersonChip(p: Person, modifier: Modifier = Modifier, onClick: () -> Unit) {
    FocusCard(
        onClick = onClick,
        modifier = modifier.width(176.dp).height(112.dp),
        container = Palette.Card,
        corner = 16.dp,
    ) {
        Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Avatar(p, 54.dp)
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    p.name.substringBefore(" (").substringBefore(","),
                    color = Palette.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, lineHeight = 17.sp,
                )
                if (p.years.isNotEmpty()) {
                    Text(p.years, color = Color(p.branch.color), fontSize = 11.sp)
                }
            }
        }
    }
}

/** A photograph where we have one, otherwise the initials on the branch's colour. */
@Composable
private fun Avatar(p: Person, size: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier
            .size(size)
            .clip(CircleShape)
            .background(Color(p.branch.color).copy(alpha = if (p.hasPicture) 0.1f else 0.3f))
            .border(2.dp, Color(p.branch.color).copy(alpha = 0.55f), CircleShape),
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
                modifier = Modifier.alpha(0.95f),
            )
        }
    }
}

private fun initials(name: String): String =
    name.substringBefore(" (").substringBefore(",")
        .split(" ").filter { it.isNotBlank() }.take(2)
        .map { it.first().uppercaseChar() }.joinToString("")
