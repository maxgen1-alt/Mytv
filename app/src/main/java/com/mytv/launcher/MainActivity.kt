package com.mytv.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.mytv.launcher.sports.Teams
import com.mytv.launcher.ui.AngListScreen
import com.mytv.launcher.ui.AngScreen
import com.mytv.launcher.ui.EditAppsScreen
import com.mytv.launcher.ui.HomeScreen
import com.mytv.launcher.ui.NbaScreen
import com.mytv.launcher.ui.MyTvTheme
import com.mytv.launcher.ui.TeamScreen
import com.mytv.launcher.ui.TraktLinkScreen
import com.mytv.launcher.ui.WatchlistScreen
import com.mytv.launcher.watching.WatchNext

class MainActivity : ComponentActivity() {

    private val vm: LauncherViewModel by viewModels()

    private val watchNextPermission =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
            // No prompt on some firmware: the request comes straight back denied.
            if (result.values.none { it }) vm.showPermissionHelp()
            vm.refreshWatching()
        }

    private fun requestWatchNext() = watchNextPermission.launch(WatchNext.PERMISSIONS.toTypedArray())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Ask once on first launch so Continue Watching just works.
        val prefs = getSharedPreferences("launcher", MODE_PRIVATE)
        if (!prefs.getBoolean("asked_watch_next", false) && WatchNext(this).needsPermission()) {
            prefs.edit().putBoolean("asked_watch_next", true).apply()
            requestWatchNext()
        }

        handleWatchTeam(intent)

        setContent {
            val gameDay by vm.gameDay.collectAsStateWithLifecycle()
            val profile by vm.profile.collectAsStateWithLifecycle()
            val nothingTheme by vm.nothingTheme.collectAsStateWithLifecycle()
            MyTvTheme(gameDay, nothing = nothingTheme && profile == LauncherViewModel.Profile.ME) {
                val screen by vm.screen.collectAsStateWithLifecycle()

                // We're the home screen: Back from Home does nothing, Back elsewhere returns Home.
                BackHandler(enabled = true) { if (screen != Screen.Home) vm.back() }

                val pickProfile by vm.pickProfile.collectAsStateWithLifecycle()

                when (val s = screen) {
                    Screen.Home -> if (profile == LauncherViewModel.Profile.ANG) {
                        // Ang's profile: her TV is the home screen.
                        val ang by vm.ang.collectAsStateWithLifecycle()
                        val apps by vm.apps.collectAsStateWithLifecycle()
                        AngScreen(
                            ang,
                            onOpenList = vm::openAngList,
                            continueWatching = remember(ang.continueWatching, ang.watchingNow) { vm.withWatchingNow(ang.continueWatching, ang.watchingNow) },
                            onShow = vm::openAngShow,
                            onRate = vm::angRate,
                            onResume = vm::playWatchItem,
                            apps = apps,
                            onApp = vm::launchApp,
                            onSwitchProfile = vm::openProfilePicker,
                            onQuiz = { vm.openQuiz(hers = true) },
                        )
                    } else {
                        val apps by vm.apps.collectAsStateWithLifecycle()
                        val weather by vm.weather.collectAsStateWithLifecycle()
                        val teams by vm.teams.collectAsStateWithLifecycle()
                        val nbaSummary by vm.nbaSummary.collectAsStateWithLifecycle()
                        val fantasy by vm.fantasy.collectAsStateWithLifecycle()
                        val football by vm.football.collectAsStateWithLifecycle()
                        val watching by vm.watching.collectAsStateWithLifecycle()
                        val busy by vm.busy.collectAsStateWithLifecycle()
                        val updateReady by vm.updateReady.collectAsStateWithLifecycle()
                        val popular by vm.popular.collectAsStateWithLifecycle()
                        val my by vm.my.collectAsStateWithLifecycle()
                        // Derived lists are remembered: rebuilding them on every update would
                        // hand every row new lists and redraw the whole Home screen.
                        val homeWatching = remember(watching, my.guide.watching) {
                            watching.copy(items = vm.withWatchingNow(watching.items, my.guide.watching))
                        }
                        val watchingNow = remember(my.guide.watching) { my.guide.watching.associateBy { MANUAL_PREFIX + it.key } }
                        val popularItems = remember(popular, my.ratings) {
                            popular.map { (service, t) ->
                                val item = vm.popularItem(service, t)
                                if (my.ratings[item.key] == com.mytv.launcher.ang.Rating.LIKE) item.copy(badge = "♥ Liked") else item
                            }
                        }
                        val newForYou = remember(my) { if (my.showForYouRow) my.guide.newShows.take(20) else emptyList() }
                        val missedForYou = remember(my) { if (my.showForYouRow) my.guide.missed.take(20) else emptyList() }
                        val newMovies = remember(my) { if (my.showForYouRow) my.guide.newMovies.take(20) else emptyList() }
                        val missedMovies = remember(my) { if (my.showForYouRow) my.guide.missedMovies.take(20) else emptyList() }
                        HomeScreen(
                            apps = apps,
                            teams = teams,
                            watching = homeWatching,
                            watchingNow = watchingNow,
                            busy = busy,
                            updateReady = updateReady,
                            popular = popularItems,
                            newForYou = newForYou,
                            missedForYou = missedForYou,
                            newMovies = newMovies,
                            missedMovies = missedMovies,
                            watchLater = my.guide.watchLater,
                            myRatings = my.ratings,
                            onOpenTitle = vm::openTitle,
                            onRateTitle = vm::myRate,
                            onQuiz = { vm.openQuiz(hers = false) },
                            onWatchlist = { vm.navigate(Screen.Watchlist) },
                            onFamily = { vm.navigate(Screen.Family) },
                            onUpdate = vm::installUpdate,
                            onApp = vm::launchApp,
                            onMoveApp = vm::moveApp,
                            onHideApp = { vm.setHidden(it, true) },
                            onEditApps = { vm.navigate(Screen.EditApps) },
                            onTeam = vm::onTeamPressed,
                            onTeamPage = { vm.navigate(Screen.TeamPage(it.key)) },
                            nba = nbaSummary,
                            onNba = { vm.navigate(Screen.Nba) },
                            fantasy = fantasy,
                            onFantasy = vm::toggleFantasy,
                            football = football,
                            onFootball = vm::toggleFootball,
                            onAng = { vm.navigate(Screen.Ang) },
                            onWatchItem = vm::playWatchItem,
                            onAllowWatchNext = ::requestWatchNext,
                            onTurnOnTracking = vm::allowTracking,
                            onLinkTrakt = { vm.navigate(Screen.TraktLink) },
                            tonight = my.guide.tonight,
                            guest = profile == LauncherViewModel.Profile.GUEST,
                            profileLabel = profile.label,
                            onProfile = vm::openProfilePicker,
                            weather = weather,
                            onSystemSettings = { vm.navigate(Screen.SystemSetup) },
                            onSleepTimer = vm::setSleepTimer,
                        )
                    }
                    is Screen.TeamPage -> {
                        val team = Teams.byKey(s.teamKey) ?: return@MyTvTheme
                        val detail by vm.teamDetail.collectAsStateWithLifecycle()
                        TeamScreen(team, detail, onWatch = { game, option -> vm.watchGame(team, game, option) })
                    }
                    Screen.Nba -> {
                        val nba by vm.nba.collectAsStateWithLifecycle()
                        NbaScreen(nba, onDay = vm::loadNba, onPlay = vm::playOnPrime)
                    }
                    Screen.EditApps -> {
                        val all by vm.allApps.collectAsStateWithLifecycle()
                        val hidden by vm.hidden.collectAsStateWithLifecycle()
                        val updateStatus by vm.updateStatus.collectAsStateWithLifecycle()
                        val watchState by vm.watching.collectAsStateWithLifecycle()
                        val syncStatus by vm.syncStatus.collectAsStateWithLifecycle()
                        EditAppsScreen(
                            all,
                            hidden,
                            version = vm.versionName,
                            updateStatus = updateStatus,
                            onCheckUpdates = vm::checkForUpdatesNow,
                            watchStatus = watchState.status,
                            needsWatchAccess = watchState.needsPermission,
                            onAllowWatchAccess = ::requestWatchNext,
                            trackStatus = watchState.trackStatus,
                            tracking = watchState.tracking,
                            onTurnOnTracking = vm::allowTracking,
                            syncStatus = syncStatus,
                            onToggle = vm::setHidden,
                            onGetApps = { com.mytv.launcher.apps.AppStore.open(this@MainActivity) },
                            nflInstalled = remember(all) { com.mytv.launcher.apps.RedZone.installed(this@MainActivity) },
                            onGetNfl = { com.mytv.launcher.apps.AppStore.open(this@MainActivity, com.mytv.launcher.apps.RedZone.NFL_APP) },
                        )
                    }
                    Screen.Ang -> {
                        val ang by vm.ang.collectAsStateWithLifecycle()
                        AngScreen(
                            ang,
                            onOpenList = vm::openAngList,
                            continueWatching = remember(ang.continueWatching, ang.watchingNow) { vm.withWatchingNow(ang.continueWatching, ang.watchingNow) },
                            onShow = vm::openAngShow,
                            onRate = vm::angRate,
                            onResume = vm::playWatchItem,
                            onQuiz = { vm.openQuiz(hers = true) },
                        )
                    }
                    Screen.Family -> com.mytv.launcher.ui.FamilyScreen()
                    Screen.AngList -> {
                        val ang by vm.ang.collectAsStateWithLifecycle()
                        AngListScreen(ang, onOpen = vm::openAngShow, onRate = vm::angRate)
                    }
                    Screen.Watchlist -> {
                        val my by vm.my.collectAsStateWithLifecycle()
                        WatchlistScreen(my, onOpen = vm::openTitle, onRate = vm::myRate)
                    }
                    Screen.Quiz -> {
                        val quiz by vm.quiz.state.collectAsStateWithLifecycle()
                        com.mytv.launcher.ui.QuizScreen(
                            quiz,
                            onAnswer = vm.quiz::answer,
                            onOpen = vm::openTitle,
                            onSeen = vm.quiz::seen,
                            onUndo = vm.quiz::undoSeen,
                            onMore = vm.quiz::more,
                            onRestart = { vm.quiz.restart() },
                        )
                    }
                    Screen.TraktLink -> {
                        val link by vm.link.collectAsStateWithLifecycle()
                        TraktLinkScreen(link, linked = link == LinkState.Linked && vm.isTraktLinked, onUnlink = vm::unlinkTrakt)
                    }
                    Screen.SystemSetup -> {
                        val system by vm.system.collectAsStateWithLifecycle()
                        com.mytv.launcher.ui.SystemScreen(
                            system,
                            sendToTvUrl = vm.sendToTvUrl,
                            onMakeHome = vm::makeHome,
                            onUndo = vm::undoHome,
                            onScreensaver = vm::setMyScreensaver,
                            onKickoff = vm::setKickoffAlerts,
                            onScores = vm::setScoreAlerts,
                            onChannel = vm::setUpdateChannel,
                            onBackToApps = { vm.navigate(Screen.EditApps) },
                            onTestNbc = vm::testNbc,
                            onChooseFantasyButton = vm::chooseFantasyButton,
                            onShowFantasy = vm::toggleFantasy,
                            onChooseFootballButton = vm::chooseFootballButton,
                            onShowFootball = vm::toggleFootball,
                            onPairWireless = vm::pairWireless,
                            onPairKeypad = vm::pairWithKeypad,
                            nothingTheme = nothingTheme,
                            onNothingTheme = vm::setNothingTheme,
                        )
                    }
                }

                if (pickProfile) {
                    com.mytv.launcher.ui.ProfilePicker(profile, onPick = vm::chooseProfile, onDismiss = vm::closeProfilePicker)
                }
            }
        }
    }

    private var lastMove = 0L

    /**
     * Smooth remote scrolling: when you hold (or rapidly press) a direction, Android queues
     * repeats faster than the screen can draw, then plays the whole backlog at once and the
     * selection flies to the end of the row. Repeats that are already late, or come faster
     * than about 12 a second, are dropped, so the selection moves steadily and stops when you let go.
     */
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val code = event.keyCode
        val dpad = code == android.view.KeyEvent.KEYCODE_DPAD_LEFT || code == android.view.KeyEvent.KEYCODE_DPAD_RIGHT ||
            code == android.view.KeyEvent.KEYCODE_DPAD_UP || code == android.view.KeyEvent.KEYCODE_DPAD_DOWN
        if (dpad && event.action == android.view.KeyEvent.ACTION_DOWN) {
            val now = android.os.SystemClock.uptimeMillis()
            if (event.repeatCount > 0 && (now - event.eventTime > 120 || now - lastMove < 80)) return true
            // Separate presses that piled up while the screen was busy: the first late one
            // still moves, the backlog behind it is dropped. Otherwise a press seems to do
            // nothing and then the selection shoots down several rows at once.
            if (event.repeatCount == 0 && now - event.eventTime > 180 && now - lastMove < 260) return true
            lastMove = now
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onResume() {
        super.onResume()
        com.mytv.launcher.system.HomeKeeper.ensure(this)
        vm.onResume()
    }

    override fun onPause() {
        super.onPause()
        vm.onPause()
    }

    override fun onStop() {
        super.onStop()
        vm.onStop()
    }

    /** Pressing Home while we're already in front: jump back to the main screen. A kick-off alert's OK opens the game. */
    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        vm.goHome()
        handleWatchTeam(intent)
    }

    private fun handleWatchTeam(intent: android.content.Intent?) {
        // A fantasy player's ▶: their NBA team's game.
        intent?.getStringExtra(EXTRA_WATCH_NBA)?.let { abbr ->
            intent.removeExtra(EXTRA_WATCH_NBA)
            vm.watchNbaTeam(abbr)
            return
        }
        val team = intent?.getStringExtra(EXTRA_WATCH_TEAM) ?: return
        intent.removeExtra(EXTRA_WATCH_TEAM)
        vm.watchTeam(team)
    }

    companion object {
        const val EXTRA_WATCH_TEAM = "com.mytv.launcher.WATCH_TEAM"
        const val EXTRA_WATCH_NBA = "com.mytv.launcher.WATCH_NBA"
    }
}
