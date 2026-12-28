@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.mytv.launcher.ui

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.Button
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.mytv.launcher.MANUAL_PREFIX
import com.mytv.launcher.WatchState
import com.mytv.launcher.ang.AngItem
import com.mytv.launcher.ang.Rating
import com.mytv.launcher.apps.TvApp
import com.mytv.launcher.sports.Game
import com.mytv.launcher.sports.GameDay
import com.mytv.launcher.sports.TeamInfo
import com.mytv.launcher.sports.Team
import com.mytv.launcher.sports.Teams
import com.mytv.launcher.topten.TopTenService
import com.mytv.launcher.topten.TopTitle
import com.mytv.launcher.watching.WatchItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private val RowPadding = PaddingValues(horizontal = 48.dp)
private val TileWidth = 176.dp
private val TileHeight = 99.dp

@Composable
fun HomeScreen(
    apps: List<TvApp>,
    teams: Map<String, TeamInfo>,
    watching: WatchState,
    busy: String?,
    updateReady: Boolean,
    popular: List<AngItem>,
    newForYou: List<AngItem>,
    missedForYou: List<AngItem>,
    newMovies: List<AngItem>,
    missedMovies: List<AngItem>,
    watchLater: List<AngItem>,
    myRatings: Map<String, Rating>,
    /** Continue Watching key → the "Watching now" title it came from. */
    watchingNow: Map<String, AngItem>,
    onOpenTitle: (AngItem) -> Unit,
    onRateTitle: (AngItem, Rating?) -> Unit,
    onQuiz: () -> Unit,
    onWatchlist: () -> Unit,
    onUpdate: () -> Unit,
    onApp: (TvApp) -> Unit,
    onMoveApp: (TvApp, Int) -> Unit,
    onHideApp: (TvApp) -> Unit,
    onEditApps: () -> Unit,
    onTeam: (Team) -> Unit,
    onTeamPage: (Team) -> Unit,
    nba: com.mytv.launcher.NbaSummary,
    onNba: () -> Unit,
    fantasy: com.mytv.launcher.fantasy.FantasyMatchup?,
    onFantasy: () -> Unit,
    football: com.mytv.launcher.fantasy.FootballMatchup?,
    onFootball: () -> Unit,
    onAng: () -> Unit,
    onFamily: () -> Unit = {},
    onWatchItem: (WatchItem) -> Unit,
    onAllowWatchNext: () -> Unit,
    onTurnOnTracking: () -> Unit,
    onLinkTrakt: () -> Unit,
    tonight: List<AngItem> = emptyList(),
    /** Guest profile: just the apps and the teams, nothing personal. */
    guest: Boolean = false,
    profileLabel: String = "",
    onProfile: () -> Unit = {},
    weather: com.mytv.launcher.weather.Weather.Now? = null,
    onSystemSettings: () -> Unit = {},
    onSleepTimer: (Int) -> Unit = {},
) {
    val firstApp = remember { FocusRequester() }
    // The title in focus, for the preview at the top (after a short pause, so moving fast stays smooth).
    // Kept as state objects read only by the preview itself: moving between titles must not
    // rebuild the whole home screen.
    val focusedTitle = remember { mutableStateOf<AngItem?>(null) }
    val preview = remember { mutableStateOf<AngItem?>(null) }
    LaunchedEffect(Unit) {
        snapshotFlow { focusedTitle.value }.collectLatest { item ->
            if (item == null) { preview.value = null; return@collectLatest }
            delay(350)
            preview.value = item
        }
    }
    var sleepMenu by remember { mutableStateOf(false) }
    val onTitleFocus: (AngItem?) -> Unit = remember { { focusedTitle.value = it } }
    var menuFor by remember { mutableStateOf<TvApp?>(null) }
    var rateFor by remember { mutableStateOf<AngItem?>(null) }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // Back on the top rows (apps, teams): the whole screen glides back to the very top, so
    // the clock and header are fully in view and the framing is the same as when it opened.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val backToTop: Modifier = remember {
        Modifier.onFocusChanged { f ->
            if (f.hasFocus && (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)) {
                scope.launch { androidx.compose.runtime.withFrameNanos { }; listState.animateScrollToItem(0) }
            }
        }
    }

    LaunchedEffect(apps.isNotEmpty()) {
        if (apps.isNotEmpty()) runCatching { firstApp.requestFocus() }
    }

    val nothing = LocalNothing.current
    Box(Modifier.fillMaxSize().background(LocalBackground.current)) {
        // The dot grid in its own layer: drawn once, not again on every frame you scroll.
        if (nothing) Box(Modifier.fillMaxSize().graphicsLayer().dotGrid())
        PreviewBackdrop(preview)
        // Watch Later, shows and movies apart (tidier with a long list).
        val (laterMovies, laterShows) = remember(watchLater) { watchLater.partition { it.isMovie } }
        // Lazy, top to bottom too: only the rows on screen (and just below) are built and load
        // their pictures; the rest are made as you scroll down. Much faster to open and to move in.
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(vertical = 28.dp),
        ) {
            item(key = "top", contentType = "top") {
                Column {
                    TopBar(updateReady, onUpdate, profileLabel, onProfile, weather)
                    Spacer(Modifier.height(18.dp))
                }
            }

            // Row 1: streaming apps
            item(key = "apps", contentType = "apps") {
                Column(backToTop) {
                    if (nothing) SectionTitle("01 — Apps", Modifier.padding(start = 48.dp))
                    LazyRow(
                        contentPadding = RowPadding,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.height(TileHeight + 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(apps, key = { it.packageName }) { app ->
                            AppTile(
                                app = app,
                                modifier = if (app == apps.first()) Modifier.focusRequester(firstApp) else Modifier,
                                onClick = { onApp(app) },
                                onLongClick = { menuFor = app },
                            )
                        }
                        item(key = "__edit") { EditTile(onEditApps) }
                    }
                    Spacer(Modifier.height(14.dp))
                }
            }

            // Row 2: team buttons
            item(key = "teams", contentType = "teams") {
                Column(backToTop) {
                    if (nothing) SectionTitle("02 — Teams", Modifier.padding(start = 48.dp))
                    LazyRow(
                        contentPadding = RowPadding,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.height(TileHeight + 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        items(Teams.all, key = { it.key }) { team ->
                            TeamTile(
                                team = team,
                                info = teams[team.key],
                                onClick = { onTeam(team) },
                                onLongClick = { onTeamPage(team) },
                            )
                        }
                        item(key = "__nba") { NbaTile(nba, onNba) }
                        item(key = "__fantasy") { FantasyTile(fantasy, onFantasy) }
                        item(key = "__football") { FootballTile(football, onFootball) }
                    }
                    Spacer(Modifier.height(18.dp))
                }
            }

            // Row 3: the things that are ours, not the apps' or the leagues'.
            if (!guest) item(key = "mine", contentType = "mine") {
                Column(backToTop) {
                    if (nothing) SectionTitle("03 \u2014 Mine", Modifier.padding(start = 48.dp))
                    LazyRow(
                        contentPadding = RowPadding,
                        horizontalArrangement = Arrangement.spacedBy(18.dp),
                        modifier = Modifier.height(TileHeight + 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        item(key = "__quiz") { QuizTile(onQuiz) }
                        item(key = "__watchlist") { WatchlistTile(onWatchlist) }
                        item(key = "__ang") { AngTile(onAng) }
                        item(key = "__family") { FamilyTile(onFamily) }
                    }
                    Spacer(Modifier.height(18.dp))
                }
            }

            if (!guest) {
                // Row 3: continue watching
                item(key = "continue", contentType = "continue") {
                    Column {
                        SectionTitle("Continue Watching", Modifier.padding(start = 48.dp))
                        ContinueWatchingRow(watching, onWatchItem, onAllowWatchNext, onTurnOnTracking, onLinkTrakt) { wi -> watchingNow[wi.key]?.let { rateFor = it } }
                    }
                }
                // What's hot across the apps you have, then picks from what you watched and rated.
                listOf(
                    "Tonight" to tonight,
                    "Watch Later · Shows" to laterShows,
                    "Watch Later · Movies" to laterMovies,
                    "Popular on Your Apps" to popular,
                    "New Shows for You" to newForYou,
                    "Shows You Might Have Missed" to missedForYou,
                    "New Movies for You" to newMovies,
                    "Movies You Might Have Missed" to missedMovies,
                ).forEach { (title, list) ->
                    if (list.isNotEmpty()) item(key = title, contentType = "titles") {
                        Column { TitleRow(title, list, onOpenTitle, onTitleFocus) { rateFor = it } }
                    }
                }
            }

            item(key = "settings", contentType = "settings") {
                Column {
                    Spacer(Modifier.height(18.dp))
                    QuickSettingsRow(onSystemSettings) { sleepMenu = true }
                }
            }
        }

        PreviewInfo(preview, Modifier.align(Alignment.TopEnd))

        if (busy != null) BusyOverlay(busy)
    }

    rateFor?.let { item ->
        TasteMenu(
            title = item.title,
            current = myRatings[item.key],
            container = Palette.Card,
            accent = Palette.Live,
            onPick = { r -> onRateTitle(item, r); rateFor = null },
            onDismiss = { rateFor = null },
            likeHint = "More like this in Shows for You",
            watchedHint = "Hide it, and use it for recommendations",
        )
    }

    if (sleepMenu) {
        SleepMenu(onPick = { m -> onSleepTimer(m); sleepMenu = false }, onDismiss = { sleepMenu = false })
    }

    menuFor?.let { app ->
        AppMenu(
            app = app,
            onDismiss = { menuFor = null },
            onMove = { delta -> onMoveApp(app, delta) },
            onHide = { onHideApp(app); menuFor = null },
        )
    }
}

@Composable
private fun TopBar(
    updateReady: Boolean,
    onUpdate: () -> Unit,
    profileLabel: String,
    onProfile: () -> Unit,
    weather: com.mytv.launcher.weather.Weather.Now?,
) {
    val context = LocalContext.current
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = Date()
            delay(15_000)
        }
    }
    val nothing = LocalNothing.current
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 48.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (profileLabel.isNotBlank()) {
            FocusCard(onClick = onProfile, corner = 18.dp, container = Palette.CardSoft, focusedScale = 1.06f, modifier = Modifier.height(36.dp)) {
                if (nothing) Text(
                    profileLabel.uppercase(),
                    color = Palette.Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = NothingLook.Mono,
                    letterSpacing = 1.sp,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 14.dp),
                ) else Text(
                    "👤 $profileLabel",
                    color = Palette.Ink,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 14.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
        }
        weather?.let { w ->
            if (nothing) Text(w.tempText, color = Palette.Ink, fontSize = 18.sp, fontFamily = NothingLook.Mono)
            else Text("${w.icon} ${w.tempText}", color = Palette.Ink, fontSize = 18.sp, fontWeight = FontWeight.Medium)
            if (w.place.isNotBlank()) Text("  ${w.place}", color = Palette.InkSoft, fontSize = 14.sp)
        }
        Spacer(Modifier.weight(1f))
        if (updateReady) {
            FocusCard(onClick = onUpdate, corner = 18.dp, container = Palette.Ink, focusedScale = 1.06f, modifier = Modifier.height(36.dp)) {
                Text(
                    "Update ready",
                    color = Palette.Base,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center).padding(horizontal = 16.dp),
                )
            }
            Spacer(Modifier.width(16.dp))
        }
        if (nothing) {
            // "TUE 03 NOV" and a big dot-matrix clock.
            Text(
                java.text.SimpleDateFormat("EEE dd MMM", java.util.Locale.getDefault()).format(now).uppercase(),
                color = NothingLook.Grey,
                fontSize = 13.sp,
                fontFamily = NothingLook.Mono,
                letterSpacing = 2.sp,
            )
            Spacer(Modifier.width(18.dp))
            Text(
                DateFormat.getTimeInstance(DateFormat.SHORT).format(now),
                color = NothingLook.Red,
                fontSize = 38.sp,
                fontFamily = NothingLook.Dot,
                fontWeight = FontWeight.ExtraBold,
            )
        } else Text(
            DateFormat.getTimeInstance(DateFormat.SHORT).format(now),
            color = Palette.Ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.Medium,
        )
        Spacer(Modifier.width(16.dp))
        FocusCard(
            onClick = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            },
            corner = 18.dp,
            container = Palette.CardSoft,
            focusedScale = 1.12f,
            modifier = Modifier.size(36.dp),
        ) {
            Text("⚙", fontSize = 18.sp, modifier = Modifier.align(Alignment.Center))
        }
    }
}

@Composable
private fun AppTile(app: TvApp, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    if (LocalNothing.current) { NothingAppTile(app, modifier, onClick, onLongClick); return }
    FocusCard(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier.size(TileWidth, TileHeight),
    ) {
        val banner = app.banner
        val icon = app.icon
        when {
            banner != null -> Image(banner, app.label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else -> Column(
                Modifier.fillMaxSize().padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                icon?.let { Image(it, null, Modifier.size(44.dp)) }
                Spacer(Modifier.height(6.dp))
                Text(app.label, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/**
 * Nothing look: every app in black and white until you're on it, then its real banner in
 * full colour. One picture per tile; selecting only swaps its colour filter (nothing is
 * worked out or redrawn from scratch), so moving along the row stays instant.
 */
@Composable
private fun NothingAppTile(app: TvApp, modifier: Modifier, onClick: () -> Unit, onLongClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val art = app.banner ?: app.icon
    val banner = app.banner != null
    FocusCard(
        onClick = onClick,
        onLongClick = onLongClick,
        modifier = modifier
            .size(TileWidth, TileHeight)
            .onFocusChanged { focused = it.hasFocus },
    ) {
        if (art == null) Text(
            remember(app.label) { nothingName(app.label) },
            color = Color.White,
            fontSize = 15.sp,
            fontFamily = NothingLook.Mono,
            fontWeight = FontWeight.Bold,
            letterSpacing = 1.sp,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp),
        ) else Image(
            art, app.label,
            if (banner) Modifier.fillMaxSize() else Modifier.align(Alignment.Center).size(56.dp),
            contentScale = if (banner) ContentScale.Crop else ContentScale.Fit,
            colorFilter = if (focused) null else MonoFilter,
        )
    }
}

/** "Prime Video" → "PRIME VIDEO", "Disney+" → "DISNEY+", without the vendor's extras ("for Android TV"). */
private fun nothingName(label: String): String =
    label.replace(Regex("(?i)\\s*(for|on) (android|google) tv.*$"), "").replace(Regex("(?i)\\s*-\\s*android tv.*$"), "").trim().uppercase()

/** Nothing look: pictures in black and white. */
private val MonoFilter = androidx.compose.ui.graphics.ColorFilter.colorMatrix(androidx.compose.ui.graphics.ColorMatrix().apply { setToSaturation(0f) })

@Composable
private fun EditTile(onClick: () -> Unit) {
    FocusCard(onClick = onClick, container = Palette.CardSoft, modifier = Modifier.size(TileHeight, TileHeight)) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val nothing = LocalNothing.current
            Text("+", fontSize = 30.sp, color = Palette.Ink, fontFamily = if (nothing) NothingLook.Dot else null)
            Text(if (nothing) "APPS" else "Apps", fontSize = 12.sp, color = Palette.InkSoft, fontFamily = if (nothing) NothingLook.Mono else null)
        }
    }
}

@Composable
private fun TeamTile(team: Team, info: TeamInfo?, onClick: () -> Unit, onLongClick: () -> Unit) {
    val live = info?.live
    var focused by remember { mutableStateOf(false) }
    val pulseColor = if (team.key == Teams.lakers.key) Palette.LakersGold else Palette.ArsenalRed
    val nothing = LocalNothing.current
    FocusCard(
        onClick = onClick,
        onLongClick = onLongClick,
        // Nothing look: the Lakers stay Lakers gold (and pulse white when live, to show on the gold).
        container = if (nothing && team.key == Teams.lakers.key) NothingLook.Lakers else Palette.Card,
        modifier = Modifier
            .size(TileWidth, TileHeight)
            .onFocusChanged { focused = it.hasFocus }
            .then(if (live != null) Modifier.livePulse(if (nothing && team.key == Teams.lakers.key) Color.White else pulseColor, scale = if (focused) 1.08f else 1f) else Modifier),
    ) {
        AsyncImage(
            model = team.logoUrl,
            contentDescription = team.name,
            modifier = Modifier.align(Alignment.Center).size(if (focused && live == null && info?.next != null) 52.dp else 68.dp),
            contentScale = ContentScale.Fit,
        )
        // Hovering shows the next game, so you don't have to open the team page.
        val next = info?.next
        if (focused && live == null && next != null) {
            val them = next.opponentOf(team.espnId)
            Column(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    remember(next.startMillis) { GameDay.whenText(next.startMillis, System.currentTimeMillis(), java.time.ZoneId.systemDefault()) },
                    fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, maxLines = 1,
                )
                Text(
                    (if (next.isHome(team.espnId)) "vs " else "at ") + them.name,
                    fontSize = 11.sp, color = Palette.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (live != null) {
            LiveBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
            val us = if (live.isHome(team.espnId)) live.home else live.away
            val them = live.opponentOf(team.espnId)
            Text(
                "${us.score ?: "0"}–${them.score ?: "0"}",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = Palette.Ink,
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            )
        }
    }
}

/** Every NBA game today: live count and scores on the next page, Play on Prime Video. */
@Composable
private fun NbaTile(summary: com.mytv.launcher.NbaSummary, onClick: () -> Unit) {
    FocusCard(
        onClick = onClick,
        modifier = Modifier
            .size(TileWidth, TileHeight)
            .then(if (summary.live > 0) Modifier.livePulse(Palette.Live) else Modifier),
    ) {
        AsyncImage(
            model = NBA_LOGO,
            contentDescription = "NBA",
            modifier = Modifier.align(Alignment.Center).size(60.dp),
            contentScale = ContentScale.Fit,
            colorFilter = if (LocalNothing.current) MonoFilter else null,
        )
        if (summary.live > 0) LiveBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
        val games = when {
            summary.live > 0 -> "${summary.live} on now"
            summary.today > 0 -> "${summary.today} games today"
            else -> ""
        }
        if (games.isNotEmpty()) {
            Text(
                games,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = Palette.Ink,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 6.dp),
            )
        }
    }
}

/**
 * Your fantasy team: the Midland Monarchs logo with this week's category score
 * in the corner (green ahead, red behind); selected, it shows the opponent and
 * today's score. Select slides the matchup in (your fantasy button does too, in any app).
 */
@Composable
private fun FantasyTile(m: com.mytv.launcher.fantasy.FantasyMatchup?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val live = m?.live.orEmpty().isNotEmpty()
    val nothing = LocalNothing.current
    FocusCard(
        onClick = onClick,
        container = if (nothing) NothingLook.Fantasy else Color.Black,
        modifier = Modifier
            .size(TileWidth, TileHeight)
            .onFocusChanged { focused = it.hasFocus }
            .then(if (live) Modifier.livePulse(if (nothing) Color.White else Color(0xFF8B2BE2), scale = if (focused) 1.08f else 1f) else Modifier),
    ) {
        Image(
            painter = androidx.compose.ui.res.painterResource(com.mytv.launcher.R.drawable.monarchs_logo),
            contentDescription = "Midland Monarchs",
            modifier = Modifier.align(Alignment.Center).size(if (focused && m != null) 66.dp else 86.dp),
            contentScale = ContentScale.Fit,
        )
        if (m != null) {
            val ahead = m.week.wins - m.week.losses
            if (!focused) Text(
                m.week.toString(),
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = when { nothing -> Color.White; ahead > 0 -> Color(0xFF7CD992); ahead < 0 -> Color(0xFFFF8A80); else -> Palette.Ink },
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            )
            if (focused) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("Week ${m.week} · Today ${m.today}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, maxLines = 1)
                    Text("vs ${m.opponent}", fontSize = 11.sp, color = Palette.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (live) LiveBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}

/**
 * Your fantasy football team: its ESPN logo with the score in the corner
 * (green ahead, red behind); selected, it shows the opponent's score and
 * the projection. Select slides the matchup in (your football button does too, in any app).
 */
@Composable
private fun FootballTile(m: com.mytv.launcher.fantasy.FootballMatchup?, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val live = m?.live.orEmpty().isNotEmpty()
    val context = androidx.compose.ui.platform.LocalContext.current
    val nothing = LocalNothing.current
    FocusCard(
        onClick = onClick,
        container = if (nothing) NothingLook.Football else Color(0xFF0B1E3A),
        modifier = Modifier
            .size(TileWidth, TileHeight)
            .onFocusChanged { focused = it.hasFocus }
            .then(if (live) Modifier.livePulse(if (nothing) Color.White else Color(0xFF2E7DF6), scale = if (focused) 1.08f else 1f) else Modifier),
    ) {
        val logo = m?.mine?.logo
        if (logo != null) {
            AsyncImage(
                model = remember(logo) {
                    coil.request.ImageRequest.Builder(context).data(logo).decoderFactory(coil.decode.SvgDecoder.Factory()).build()
                },
                contentDescription = m.mine.name,
                modifier = Modifier.align(Alignment.Center).size(if (focused) 58.dp else 76.dp),
                contentScale = ContentScale.Fit,
            )
        } else {
            Text("🏈", fontSize = 40.sp, modifier = Modifier.align(Alignment.Center))
        }
        if (m != null) {
            val diff = m.mine.points - m.theirs.points
            val score = "${pts(m.mine.points)}–${pts(m.theirs.points)}"
            if (!focused) Text(
                score,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = when { nothing -> Color.White; diff > 0 -> Color(0xFF7CD992); diff < 0 -> Color(0xFFFF8A80); else -> Palette.Ink },
                modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
            )
            if (focused) {
                Column(
                    Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0xB3000000)).padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(score, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, maxLines = 1)
                    Text("vs ${m.theirs.name}", fontSize = 11.sp, color = Palette.InkSoft, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        if (live) LiveBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
}

private fun pts(v: Double) = String.format(java.util.Locale.US, "%.1f", v)

@Composable
private fun AngTile(onClick: () -> Unit) {
    if (LocalNothing.current) {
        FocusCard(onClick = onClick, modifier = Modifier.size(TileWidth, TileHeight)) {
            Text("ANG ♥", fontSize = 26.sp, fontFamily = NothingLook.Dot, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.align(Alignment.Center))
        }
        return
    }
    FocusCard(onClick = onClick, modifier = Modifier.size(TileWidth, TileHeight)) {
        Box(Modifier.fillMaxSize().background(AngPalette.Tile), contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Ang", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("♥", fontSize = 24.sp, color = AngPalette.Yellow)
            }
        }
    }
}

@Composable
private fun ContinueWatchingRow(
    state: WatchState,
    onItem: (WatchItem) -> Unit,
    onAllow: () -> Unit,
    onTrack: () -> Unit,
    onLink: () -> Unit,
    onHold: (WatchItem) -> Unit,
) {
    // The hint sits inside the row (same height), so nothing below jumps when shows arrive.
    val hint = if (state.items.isNotEmpty()) null else when {
        state.loading -> "Loading…"
        !state.needsPermission && state.tracking -> "Nothing in progress right now. Start something in any app and it shows up here."
        else -> null
    }
    LazyRow(
        contentPadding = RowPadding,
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        modifier = Modifier.height(190.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (hint != null) {
            item(key = "__hint") {
                Box(Modifier.height(130.dp).padding(top = 8.dp), contentAlignment = Alignment.CenterStart) {
                    Text(hint, color = Palette.InkSoft, fontSize = 14.sp)
                }
            }
        }
        items(state.items, key = { it.key }) { item ->
            // Cards you added with "Watching now" can be changed with hold select.
            WatchCard(item, onClick = { onItem(item) }, onLongClick = if (item.key.startsWith(MANUAL_PREFIX)) ({ onHold(item) }) else null)
        }
        if (state.needsPermission) {
            item(key = "__allow") {
                SetupTile("Turn on Continue Watching", "Show what you're in the middle of in every app.", onAllow)
            }
        }
        if (!state.tracking && !state.loading) {
            item(key = "__track") {
                SetupTile("Turn on watch tracking", "MyTV notes what you play in each app, with episodes.", onTrack)
            }
        }
        if (state.traktConfigured) {
            item(key = "__trakt") {
                if (state.traktLinked) TraktTile(onLink)
                else SetupTile("Connect Trakt", "Optional: add history from other devices.", onLink)
            }
        }
    }
}

@Composable
private fun SetupTile(title: String, body: String, onClick: () -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        FocusCard(onClick = onClick, container = Palette.CardSoft, modifier = Modifier.size(260.dp, 130.dp)) {
            Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center) {
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                Text(body, fontSize = 12.sp, color = Palette.InkSoft)
            }
        }
    }
}

@Composable
private fun WatchCard(item: WatchItem, onClick: () -> Unit, onLongClick: (() -> Unit)? = null) {
    Column(Modifier.width(232.dp).padding(top = 8.dp)) {
        FocusCard(onClick = onClick, onLongClick = onLongClick, modifier = Modifier.size(232.dp, 130.dp)) {
            if (item.imageUrl != null) {
                AsyncImage(
                    model = item.imageUrl,
                    contentDescription = item.title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    item.title,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.align(Alignment.Center).padding(12.dp),
                )
            }
            val nothing = LocalNothing.current
            item.progress?.let { p ->
                if (nothing) {
                    // A row of little dashes, filled up to where you are.
                    val filled = (p.coerceIn(0f, 1f) * 22).toInt().coerceAtLeast(1)
                    Row(
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(10.dp).height(3.dp),
                        horizontalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        repeat(22) { i ->
                            Box(
                                Modifier.weight(1f).fillMaxHeight()
                                    .background(if (i < filled) Color.White else Color(0x66FFFFFF), RoundedCornerShape(2.dp)),
                            )
                        }
                    }
                    return@let
                }
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .padding(10.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.5f)),
                ) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(p.coerceIn(0.02f, 1f)).background(Color.White))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(item.title, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.Ink)
        Text(item.subtitle, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Palette.InkSoft)
    }
}

@Composable
private fun TraktTile(onClick: () -> Unit) {
    Column(Modifier.padding(top = 8.dp)) {
        FocusCard(onClick = onClick, container = Palette.CardSoft, modifier = Modifier.size(TileHeight, 130.dp)) {
            Text("Trakt", fontSize = 13.sp, color = Palette.InkSoft, modifier = Modifier.align(Alignment.Center))
        }
    }
}

/** A row of posters you can open (click) or rate (hold select). Hidden when empty. */
@Composable
private fun TitleRow(
    title: String,
    items: List<AngItem>,
    onOpen: (AngItem) -> Unit,
    onFocus: (AngItem?) -> Unit = {},
    onHold: (AngItem) -> Unit,
) {
    if (items.isEmpty()) return
    Spacer(Modifier.height(12.dp))
    SectionTitle(title, Modifier.padding(start = 48.dp))
    LazyRow(
        contentPadding = RowPadding,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.height(250.dp),
        verticalAlignment = Alignment.Top,
    ) {
        items(items, key = { it.key }) { item ->
            TitleCard(item, onClick = { onOpen(item) }, onLongClick = { onHold(item) }, onFocused = { f -> onFocus(if (f) item else null) })
        }
    }
}

/** "What to watch": the quiz that picks something for tonight. */
@Composable
private fun QuizTile(onClick: () -> Unit) {
    FocusCard(onClick = onClick, modifier = Modifier.size(TileWidth, TileHeight)) {
        val nothing = LocalNothing.current
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            if (nothing) {
                Text("?", fontSize = 36.sp, fontFamily = NothingLook.Dot, fontWeight = FontWeight.ExtraBold, color = NothingLook.Red)
                Text("WHAT TO WATCH", fontSize = 13.sp, fontFamily = NothingLook.Mono, letterSpacing = 1.sp, color = Palette.Ink)
            } else {
                Text("🍿", fontSize = 28.sp)
                Text("What to watch?", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            }
        }
    }
}

/** The family tree: everyone we have found, from Maximilian back to Odessa. */
@Composable
private fun FamilyTile(onClick: () -> Unit) {
    FocusCard(onClick = onClick, modifier = Modifier.size(TileWidth, TileHeight)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            val nothing = LocalNothing.current
            if (nothing) {
                Text("\u2638", fontSize = 26.sp, color = Color.White)
                Text("FAMILY TREE", fontSize = 13.sp, fontFamily = NothingLook.Mono, letterSpacing = 1.sp, color = Palette.Ink)
            } else {
                Text("\uD83C\uDF33", fontSize = 26.sp)
                Text("Family Tree", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            }
        }
    }
}

@Composable
private fun WatchlistTile(onClick: () -> Unit) {
    FocusCard(onClick = onClick, modifier = Modifier.size(TileWidth, TileHeight)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            val nothing = LocalNothing.current
            Text("★", fontSize = 26.sp, color = if (nothing) Color.White else Color(0xFFF5C518))
            if (nothing) Text("WATCHLIST", fontSize = 14.sp, fontFamily = NothingLook.Mono, letterSpacing = 1.sp, color = Palette.Ink)
            else Text("My Watchlist", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
        }
    }
}

/**
 * Apple TV-style preview: the focused title's wide picture fills the
 * background (dimmed, so the rows stay readable).
 */
@Composable
private fun PreviewBackdrop(state: androidx.compose.runtime.State<AngItem?>) {
    val url = state.value?.backdropUrl ?: return
    AsyncImage(
        model = coil.request.ImageRequest.Builder(LocalContext.current).data(url).size(960, 540).crossfade(300).build(),
        contentDescription = null,
        modifier = Modifier.fillMaxSize().alpha(0.32f),
        contentScale = ContentScale.Crop,
    )
}

/** Title, IMDb rating, what's new and a short description of the focused title, top-right. */
@Composable
private fun PreviewInfo(state: androidx.compose.runtime.State<AngItem?>, modifier: Modifier) {
    val item = state.value ?: return
    Column(
        modifier
            .padding(top = 20.dp, end = 40.dp)
            .width(460.dp)
            .background(Color(0xCC0B0B0E), RoundedCornerShape(16.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(item.title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Palette.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Spacer(Modifier.width(10.dp))
            RatingTag(item.ratingRef, true, Modifier, always = true)
        }
        val extra = listOfNotNull(item.badge, item.detail.takeIf { it.isNotBlank() }).joinToString(" · ")
        if (extra.isNotBlank()) Text(extra, fontSize = 13.sp, color = Color(0xFFF5C518), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (item.overview.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(item.overview, fontSize = 13.sp, color = Palette.InkSoft, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Wi-Fi, Bluetooth, sleep timer, the TV's settings and MyTV's: what you'd otherwise open Google's settings for. */
@Composable
private fun QuickSettingsRow(onSystemSettings: () -> Unit, onSleep: () -> Unit) {
    val context = LocalContext.current
    fun open(action: String) {
        runCatching { context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { runCatching { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    }
    SectionTitle("Settings", Modifier.padding(start = 48.dp))
    LazyRow(
        contentPadding = RowPadding,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        modifier = Modifier.height(110.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        item(key = "wifi") { QuickTile("📶", "Wi-Fi") { open(Settings.ACTION_WIFI_SETTINGS) } }
        item(key = "bt") { QuickTile("🎧", "Bluetooth") { open(Settings.ACTION_BLUETOOTH_SETTINGS) } }
        item(key = "sleep") { QuickTile("🌙", "Sleep timer", onSleep) }
        item(key = "display") { QuickTile("🔊", "Display & sound") { open("android.settings.DISPLAY_SETTINGS") } }
        item(key = "all") { QuickTile("⚙", "All settings") { open(Settings.ACTION_SETTINGS) } }
        item(key = "mytv") { QuickTile("▶", "MyTV settings", onSystemSettings) }
    }
}

@Composable
private fun QuickTile(icon: String, label: String, onClick: () -> Unit) {
    FocusCard(onClick = onClick, container = Palette.CardSoft, modifier = Modifier.size(150.dp, 84.dp)) {
        Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
            if (LocalNothing.current) {
                // Colour emoji can't be made black and white: the label alone, Nothing-style.
                Text(label.uppercase(), fontSize = 13.sp, fontFamily = NothingLook.Mono, letterSpacing = 1.sp, color = Palette.Ink, maxLines = 1)
            } else {
                Text(icon, fontSize = 22.sp)
                Text(label, fontSize = 13.sp, color = Palette.Ink, maxLines = 1)
            }
        }
    }
}

@Composable
private fun SleepMenu(onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.background(Palette.Card, RoundedCornerShape(20.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("Sleep timer", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Palette.Ink)
            Spacer(Modifier.height(4.dp))
            Text("The TV turns off when it's done", fontSize = 13.sp, color = Palette.InkSoft)
            Spacer(Modifier.height(16.dp))
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
            listOf(30 to "30 minutes", 60 to "1 hour", 90 to "1½ hours", -1 to "End of this episode", 0 to "Off").forEachIndexed { i, (m, label) ->
                FocusCard(
                    onClick = { onPick(m) },
                    container = Palette.CardSoft,
                    focusedScale = 1.04f,
                    modifier = Modifier.padding(vertical = 4.dp).size(280.dp, 44.dp).ignoreHeldSelect()
                        .let { if (i == 0) it.focusRequester(first) else it },
                ) {
                    Text(label, fontSize = 15.sp, color = Palette.Ink, modifier = Modifier.align(Alignment.Center))
                }
            }
        }
    }
}

@Composable
private fun BusyOverlay(message: String) {
    Box(Modifier.fillMaxSize().background(Palette.Base.copy(alpha = 0.85f)), contentAlignment = Alignment.Center) {
        Text(message, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
    }
}

@Composable
private fun AppMenu(app: TvApp, onDismiss: () -> Unit, onMove: (Int) -> Unit, onHide: () -> Unit) {
    val first = remember { FocusRequester() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .ignoreHeldSelect()
                .background(Palette.Card, RoundedCornerShape(18.dp))
                .padding(24.dp)
                .width(280.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(app.label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Palette.Ink)
            Button(onClick = { onMove(-1) }, modifier = Modifier.fillMaxWidth().focusRequester(first)) { Text("Move left") }
            Button(onClick = { onMove(1) }, modifier = Modifier.fillMaxWidth()) { Text("Move right") }
            Button(onClick = onHide, modifier = Modifier.fillMaxWidth()) { Text("Hide from top row") }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth()) { Text("Done") }
        }
    }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
}
