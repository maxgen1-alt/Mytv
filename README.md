# MyTV: a minimal home screen for Chromecast with Google TV

A clean, Apple TV-style launcher on a black-to-graphite gradient:

| Row | What it does |
| --- | --- |
| **Top 10** | Not a row you select: as you move across the apps, the area above shows **Top 10 on Netflix / Hulu / Prime Video / Disney+ / Apple TV / Peacock** with posters, and the #1 title's artwork fades in behind. Other apps (YouTube, YouTube TV...) get a greeting and the date instead. |
| **1. Apps** | Every streaming app installed on the Chromecast, shown with its TV banner. Long-press an app to move it left or right or hide it. The **+ Apps** tile at the end shows or hides apps, and opens Google Play to get new ones (**Get more apps**, or **Get the NFL app** straight to its page). |
| **2. Teams** | **Arsenal** and **Lakers** buttons. When a game is on, the button shows a red **LIVE** badge and the score. Pressing it opens the game in the app that's carrying it. In Prime Video, Peacock and YouTube TV, MyTV's home helper then picks your profile and presses Watch live (or OK, if it can't read the app's screen) until the game is playing, so one press starts it. If there's no game, you get a page with upcoming games, recent results and the league table or conference standings. Long-press always opens that page. An **NBA** button sits next to them: every game of the day with live scores (yesterday / today / tomorrow), live games on top, refreshing every 30 seconds. Each game has a **▶ Play** button that opens it in **Prime Video** (NBA League Pass): straight into the game when Prime Video lists it on the TV, otherwise Prime Video opens on its own. Play opens that exact game in Prime Video (found on Prime's NBA League Pass channel), and MyTV's home helper presses Prime's profile and Watch live buttons for you, so it's one click; games that aren't on League Pass open wherever they're on. A **Fantasy** tile shows this week's Midland Monarchs matchup and who's playing now; select it, or press your **fantasy button** in any app (⚙ settings → Fantasy basketball → choose the button), and the matchup slides in over the right half of the screen: this week's and today's category scores, how many starter games each side has played this week and has left to play, all 11 categories side by side, and every starter's line today, live, with the score of their NBA game ("LAL 88–92 BOS · Q3 5:21"). MyTV works it out itself from the league's public day-by-day lineups and ESPN's box scores (no Fantrax sign-in, but Fantrax now wants an API key: request one at fantrax.com/developer for "My own league" and add it as the `FANTRAX_API_KEY` secret). Up/down moves through the players; OK on one who's playing switches to their game, in whichever app carries it. Press the button again, or Back, to slide it away. A **Football** tile does the same for fantasy football (The Skattebros, ESPN): with its own button, the matchup slides in with both scores, projections and win chance, and every starter's points, projection and NFL game; OK on a player whose game is on switches to it. A **Watch NFL RedZone** button at the top opens the NFL app and the home helper presses RedZone and Watch for you (or opens the NFL app's Google Play page if it isn't installed). |
| **3. Continue Watching** | Shows and movies you're in the middle of in any app, most recent first, with progress bars. Select one to resume it in its app. |
| **4. Popular on Your Apps** | The Top 10s of your streaming apps (Paramount+ included, through Prime Video), merged into one ranking. Hold select to like, mark watched, dislike, or hide a title. |
| **5. New Shows for You** | Shows from the last year, picked from what you watched and how you rated it (your 9s and 10s count most), on your apps. |
| **6. Shows You Might Have Missed** | Older picks (2000 on, newer ones first), same taste. |
| **7. New Movies for You / Movies You Might Have Missed** | The same for films, from your Letterboxd ratings. |

A clock and a ⚙ settings button sit in the top-right.

**Nothing look** (your profile only, on by default): pure black with a faint dot grid, a red dot-matrix clock, monospace labels and a red LIVE tag, every app's banner in black and white, switching to its real banner in full colour when you're on it, black-and-white icons, and only the Lakers, Arsenal and the two fantasy teams in colour: the Lakers in gold, fantasy basketball in purple and fantasy football in blue (the slide-in panels get a matching strip). Switch back under ⚙ MyTV settings → **Look → Classic**. Ang's TV and Guest don't change.

> Works on **Chromecast with Google TV** and **Google TV Streamer**. Older
> cast-only Chromecasts (the puck that plugs in with no remote) can't run apps.
> Also runs on **Fire TV** (Fire TV Stick, Cube, Fire TV smart TVs on Fire OS): see
> [Fire TV](#fire-tv) for what's different.

---

## 1. Get the APK

Every push to this repo builds the app on GitHub Actions:

1. Open the repo on GitHub → **Actions** → latest **Build APK** run.
2. Download the **MyTV-apk** artifact (a zip containing `app-release.apk`).

Or build it yourself with Android Studio / `./gradlew assembleRelease`.

## 2. Install it on the Chromecast

1. On the Chromecast: **Settings → System → About**, then click **Android TV OS build** 7 times to turn on developer mode.
2. **Settings → System → Developer options**: turn on **USB debugging** (this covers network ADB too).
3. Find the Chromecast's IP address under **Settings → Network & Internet → (your Wi-Fi)**.
4. On your computer:
   ```sh
   adb connect 192.168.1.50:5555      # your Chromecast's IP; approve the prompt on the TV
   adb install -r app-release.apk
   ```

No computer? Install **Downloader** (by AFTVnews) from the Play Store on the Chromecast and open a direct link to the APK. Or use **Send Files to TV**.

## 3. Make it your home screen

Google TV doesn't let you pick a different home app in Settings. Two options:

**Option A (easy, nothing disabled):** install **Button Mapper** from the Play Store and remap the remote's **Home** button to open **MyTV**.

**Option B (true replacement):** disable the stock Google TV home screen over ADB:
```sh
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
```
Press Home and MyTV comes up. To undo:
```sh
adb shell pm enable com.google.android.apps.tv.launcherx
adb shell pm enable com.google.android.tungsten.setupwraith
```
With the stock launcher disabled, Google's profile and account screens and the Google TV "For you" content aren't available. Everything else, including the Google Assistant / mic search, keeps working.

## Fire TV

MyTV notices when it's on a Fire TV and adjusts itself; on a Chromecast nothing changes.

**Will it run?** Any Fire TV on **Fire OS** (Fire TV Stick, Stick 4K / 4K Max, Lite, Cube, Fire TV smart TVs). Not the **Fire TV Stick 4K Select** and other models on Amazon's **Vega OS**: those can't install Android apps at all. To check: **Settings → My Fire TV → About → Fire TV OS** should say Fire OS.

**Install:**
1. **Settings → My Fire TV → About**: click your Fire TV's name 7 times to show **Developer options**.
2. **Settings → My Fire TV → Developer options**: turn on **ADB debugging**, and allow **Install unknown apps** for **Downloader**.
3. Install **Downloader** (by AFTVnews) from the Amazon Appstore, open the APK's direct link, and install it. (Or from a computer on the same Wi-Fi: `adb connect <Fire TV IP>:5555` then `adb install -r MyTV.apk`.)

**Make it the home screen:** Amazon's home screen can't be replaced or switched off (and MyTV never tries), so MyTV uses its home helper, the same as on a Chromecast: whenever Amazon's home screen comes up (Home button, power-on, backing out of an app), MyTV opens over it.
1. Leave **ADB debugging** on and open **⚙ MyTV settings → Make MyTV my home screen**.
2. The TV asks **Allow USB debugging?**: tick **Always allow** and choose **OK**. MyTV gives itself the one permission it needs and turns the helper on. Press Home to try it.
3. If it can't connect, run this once from a computer (or Bugjaeger on a phone) on the same Wi-Fi, then select the button again:
   ```sh
   adb shell pm grant com.mytv.launcher android.permission.WRITE_SECURE_SETTINGS
   ```

Amazon's profile picker, the quick settings you get by holding Home, Alexa, and Fire TV Settings stay as they are. **Undo everything** switches the helper off and Amazon's home screen is back.

**What's different on Fire TV:**
- **+ Apps → Get more apps** and **Get the NFL app** open the **Amazon Appstore** (Fire TV has no Google Play).
- **Continue Watching** comes from **watch tracking** only: Fire OS doesn't keep Android TV's shared Watch Next list. Turn on watch tracking from the row.
- Apps that only have a phone-style launcher entry on Fire TV (Prime Video, for one) show up in the apps row too.
- Apps have other package names on Fire TV. MyTV finds Prime Video, Peacock, YouTube TV and the NFL app by name, and the home helper listens to whichever one it opened, so one-press games and RedZone work the same. This is untested on real Fire TV hardware, so expect to see it fall back to just opening the app now and then.
- **Find it on Fire TV** (team page, no app has the game) depends on Fire OS taking Android's search request, which it may not.
- The apps row's order and hidden apps sync separately for Fire TVs, so rearranging apps on a Fire Stick never reshuffles your Chromecast. Ratings made on your profile and Ang's still sync to every TV; **Guest** never syncs, so give it to whoever else uses the Fire TV.

## 4. Continue Watching

Android TV keeps a shared **Watch Next** list. Streaming apps add to it whenever you watch something, and Google TV's own Continue Watching row reads from it. MyTV reads the same list, so nothing needs logging. Each card resumes playback inside the app it came from.

It needs the **TV listings** permission, once:
- MyTV asks on first launch. Choose **Allow**.
- If you said no, or no prompt appeared, select the **Turn on Continue Watching** card. If that still doesn't work, the firmware has no on-screen prompt; grant it from a computer:
  ```sh
  adb shell pm grant com.mytv.launcher android.permission.READ_TV_LISTINGS
  ```
  If that says "Unknown permission", run `adb shell pm list permissions | grep -i -E "tv|epg|watch"` and grant the one listed.

What shows up depends on each app: only apps that publish to Watch Next appear. Many big apps now share their list only with Google TV's own home screen, so this can be empty. The **+ Apps** screen says what MyTV can see.

### Watch tracking

For apps that don't share, MyTV can note what you play itself. Apps tell Android what's playing (show, episode, position) so the remote's play/pause works, and MyTV listens for that. It only knows what plays after it's turned on, and how much detail each card gets depends on the app.

It needs **Notification access** for MyTV (it never reads your notifications). Select **Turn on watch tracking** at the end of the Continue Watching row, or **Turn on** on the + Apps screen. If the TV hides that setting, turn it on from a computer:
```sh
adb shell cmd notification allow_listener com.mytv.launcher/com.mytv.launcher.watching.PlayingListener
```
The + Apps screen shows the last thing it noted, exactly as the app reported it.

### Optional: Trakt

To also include things you watched on other devices (phone, laptop), you can connect [Trakt.tv](https://trakt.tv). Its automatic streaming-service sync is a paid VIP feature.
1. Create an API app at **trakt.tv/oauth/applications/new** (redirect URI `urn:ietf:wg:oauth:2.0:oob`).
2. Add the Client ID and Secret as repository secrets named `TRAKT_CLIENT_ID` and `TRAKT_CLIENT_SECRET` (or put them in `local.properties`), then rebuild.
3. A **Connect Trakt** card appears at the end of the row. Select it and enter the code at trakt.tv/activate.

## My Watchlist

The **★ My Watchlist** button sits next to Ang's. It has four tabs:

| Tab | What's in it |
| --- | --- |
| **Watching** | What you marked "Watching now". These are also in your Continue Watching row. |
| **Watched** | Everything you marked "Already watched" or "Like it" (hold select on any title on the home screen) |
| **For You** | Recommendations from those, with IMDb ratings on every poster, mixed across genres |
| **New Seasons** | New seasons, out now, of shows you watched or liked |
| **Coming Soon** | Announced next seasons of your shows, plus upcoming new shows in the genres you watch most |

Your ratings are separate from Ang's. A like counts double an "Already watched" when picking recommendations.

## What to watch (the quiz)

**What to watch?** sits in the Teams row on Home and at the top of Ang's TV. It asks 10 to 15 questions, one screen each, then deals 3 to 5 titles that are on your apps right now.

- **The questions change with your answers.** Who's watching, movie / show / mini-series / mix, genre, then a follow-up for every genre you pick (Reality → dating, competition, cooking...; Crime → whodunit, mob, heist...), how new, how long, how many seasons, famous or hidden gem, subtitles, mood and more. It ends with a face-off or two between real titles. Back goes to the previous question.
- **Mainly English, never animation.** Something foreign only gets in if it's a big hit (Money Heist, Fauda), and at most one per shortlist unless you ask for foreign.
- **Nothing you've seen.** It skips everything you've rated and what's in Continue Watching; with **Me & Ang**, what either of you has seen. Watch Later titles get a boost.
- **Hold select on a pick = seen it.** It goes straight on the Watched list and the next best title takes its place (**Undo** if that was a slip). On **Just Ang** nights, or when opened from her TV for the two of you, it goes on her list.
- **Up to the day.** It looks everything up when you take the quiz. If too little fits, it bends a rule and says which.

| Source | What it adds | Key |
| --- | --- | --- |
| TMDB | What's on your apps, length, seasons, tags | `TMDB_API_KEY` (needed) |
| TVmaze | Shows that premiered on streaming in the last 10 days, today included | none |
| OMDb | IMDb, Rotten Tomatoes and Metacritic scores | `OMDB_API_KEY` |
| Watchmode | The day each movie and show landed on each app | `WATCHMODE_API_KEY` (optional, free at [watchmode.com](https://api.watchmode.com)) |

The questions are in [`quiz/Quiz.kt`](app/src/main/java/com/mytv/launcher/quiz/Quiz.kt), the genre follow-ups in [`quiz/SubGenres.kt`](app/src/main/java/com/mytv/launcher/quiz/SubGenres.kt).

## Ang's TV

The **Ang** button, next to the team buttons, opens her own guide in Love Island colours (teal, pink and yellow):

| Row | What's in it |
| --- | --- |
| **Continue watching** | What she's in the middle of: only shows on her list, in her guide, or her kind of show (never ones she disliked). Select one to resume it. |
| **Watch now** | The Kardashians, plus a new season of any of her shows or of anything she's liked |
| **Easy Watch** | Sitcoms of any year: Friends, The Office, Modern Family and the like, on apps you have |
| **New shows you might like** | Romance, rom-com, coming-of-age and dating shows that started in the last year |
| **Shows you might have missed** | Well-rated shows like that from the last 10 years |
| **Movies for you** | Rom-coms, romance and romantic dramas from the last 10 years, new ones included |
| **Coming soon** | Announced next seasons of her shows and liked shows (dated, or "Date TBA" once renewed), plus new shows of her kind premiering in the next 6 months on your apps |

Every suggestion is English, from the US, Canada or UK, on a streaming app you have installed, and never adult or erotic.

**Teaching it her taste:** hold select on any title.
- **♥ Like it:** shows like it move up and get added to her rows, and it's followed for new seasons (Coming soon, then Watch now).
- **✓ Already watched / Won't watch:** hides it.
- **✕ Dislike:** hides it, and pushes shows like it down.

**♥ Her List** (top-right of Ang's TV) shows everything she's rated, in 5 tabs: Watching, Liked, Watched, Disliked and Won't watch. Hold select on a show to move it to another list, or clear it.

Ratings are saved on the TV. Her hand-picked shows are in [`ang/AngShows.kt`](app/src/main/java/com/mytv/launcher/ang/AngShows.kt). Suggestions come from TMDB, so they need the `TMDB_API_KEY` secret.

## How the team buttons find the game

Scores, schedules, standings and broadcaster info come from ESPN's free public API. No account or key is needed.

When you press **Arsenal** or **Lakers**:
1. MyTV checks today's games in every competition the team plays: Premier League, Champions League, FA Cup and Carabao Cup for Arsenal, and NBA for the Lakers. A game counts if it's live or starts within 20 minutes.
2. It reads which networks ESPN lists for that game (e.g. "Peacock", "USA Net", "ESPN").
3. It picks an installed app that carries that network. It tries the network's own app first (Peacock, Paramount+, ESPN, Prime Video, Max, NBA, Spectrum SportsNet…), then live-TV apps (YouTube TV, Hulu, Sling, Fubo, DirecTV).
4. If none is installed, it searches Google TV for "Arsenal vs <opponent> live".

On the team page during a game, each app that can show it gets its own **Watch on …** button, so you can pick a different one.

The networks-to-apps mapping lives in [`Broadcasters.kt`](app/src/main/java/com/mytv/launcher/sports/Broadcasters.kt). Each competition's fallback broadcasters (used when ESPN lists none) are in [`Team.kt`](app/src/main/java/com/mytv/launcher/sports/Team.kt). Edit those if your setup differs, e.g. you watch the Lakers on Spectrum SportsNet.

**Honest limits:** streaming apps don't publish "play this live game" links, so MyTV opens the right app, and from there it's usually one click on the live game, which they put front and centre. ESPN's API is unofficial and could change.

## Top 10 (TMDB key)

The Top 10s come from [TMDB](https://www.themoviedb.org): the most popular titles right now among everything streaming on that service in the US. Only Netflix publishes an official Top 10, so all six use the same source. That means the order won't exactly match what the apps show.

1. Create a free account at themoviedb.org.
2. Go to **Settings → API** and request a key. Choose "Personal" use; it's approved instantly.
3. Copy the **API Key** (the short one) or the **API Read Access Token** (the long one). Either works.
4. Add it as a repository secret named `TMDB_API_KEY`, then re-run **Build APK**. The TV picks it up through the auto-updater.

## IMDb ratings (OMDb key)

When you stop on a show or movie in Ang's TV or the Popular row, a small **IMDb 7.8** tag appears on the poster. IMDb has no free API, so ratings come from [OMDb](https://www.omdbapi.com). It's free, with a limit of 1,000 lookups a day, and ratings are cached for a week.

1. Go to omdbapi.com → **API Key** → choose **FREE**, and enter your email.
2. Click the activation link in the email. The key arrives in that same email.
3. Add it as a repository secret named `OMDB_API_KEY`, then re-run **Build APK**.

Until the key is added, the tag shows TMDB's score instead (blue **TMDB 7.6**).

### Your watch history

`app/src/main/assets/my_movies.json` is your Letterboxd export (watched films with ratings ×2, and your watchlist as Watch Later). `app/src/main/assets/my_history.json` is your IMDb list (with your ratings) plus your Serialized history. Each TV imports it once into **My Watchlist → Watched**: 9s and 10s (and Serialized's top 20) as liked, everything else as watched. It never overwrites something already rated. Your scores weight the recommendations: a 10 counts five times a 6, and 5 or lower counts against similar shows.

## Syncing between TVs (Supabase)

Ratings (yours and Ang's: watched, watching, likes, dislikes) and the apps row (which apps are hidden, and their order) can sync across every TV through your own free Supabase project. The **+ Apps** screen shows whether the last sync worked.

1. In Supabase, create a project (e.g. **mytv** in a personal organization).
2. In its **SQL Editor**, run:
   ```sql
   create table public.mytv_ratings (
     household  text not null,
     profile    text not null,
     key        text not null,
     data       jsonb,
     updated_at timestamptz not null default now(),
     primary key (household, profile, key)
   );
   alter table public.mytv_ratings enable row level security;
   create policy "own household only" on public.mytv_ratings
     for all to anon
     using (household = current_setting('request.headers', true)::json->>'x-household')
     with check (household = current_setting('request.headers', true)::json->>'x-household');
   ```
3. Add repository secrets `SUPABASE_URL` (Project URL), `SUPABASE_KEY` (publishable / anon key) and `SYNC_HOUSEHOLD` (any long phrase you make up), then re-run **Build APK**.

Each TV uploads a rating the moment it's made and pulls the others when MyTV opens. If the same title is rated on two TVs, the newest rating wins. Ratings made before sync was set up are uploaded on the first sync.

## Updates

MyTV updates itself. Every push builds a new version and publishes it as this repo's `latest` release (`MyTV.apk` plus `version.json`). MyTV checks for one when you open it and every few hours after that, and downloads it in the background.

- **First update:** an **Update ready** button appears in the top-right. Select it, then **Update** on Android's prompt. If Android says MyTV isn't allowed to install apps, turn MyTV on in the screen it opens, press Back and select **Update ready** again.
- **After that** (Android 12+): updates install by themselves while MyTV is in the background, e.g. while you're in another app or the screensaver is on.
- The version number is shown in the top-right of the **+ Apps** screen.

The repo needs to be **public**, since the TV downloads updates without signing in to GitHub.

Every build must be signed with the same key, because Android only accepts an update signed with the same key as the installed app. The key is kept out of the code, in a repository secret named `SIGNING_KEYSTORE_BASE64` (repo **Settings → Secrets and variables → Actions**). Until that secret exists, builds still run but no release is published. That way you can't install a build that would later refuse to update.

## Make MyTV your only home screen

**MyTV settings** (the ▶ tile in the Settings row at the bottom of Home) → **Make MyTV my home screen**. MyTV uses the TV's own debugging connection (Settings → System → Developer options → **USB debugging** must be on) to:
- switch off Google TV's home screen (`com.google.android.apps.tv.launcherx`) and a few unused extras (`HomeSetup.BLOAT`), so power-on and the Home button go to MyTV;
- set MyTV as the home app;
- turn on watch tracking and allow game pop-ups over other apps.

The first time, the TV asks **Allow USB debugging?**: tick *Always allow* and choose OK. Nothing is uninstalled. **Undo everything** in the same screen turns each of those back on and gives Home back to Google TV.

## Screensaver

Google's Ambient mode (Google Photos) stays the default. **MyTV settings → Screensaver → MyTV** switches to MyTV's: pictures of what you're watching and your picks, the time, weather and the next Arsenal / Lakers game or live score. Switching back restores Google's exactly as it was.

## Game alerts, sleep timer

Pop-ups over any app 10 minutes before a game (OK opens it), plus goals and final scores (turn scores off for spoiler-free). They run in the watch-tracking service. **Sleep timer** (Settings row): 30 / 60 / 90 minutes or the end of the current episode, then the TV goes to sleep.

## Profiles

👤 in the top-left: **Me**, **Ang** (her TV becomes Home, with her apps on top) or **Guest** (apps and teams only). MyTV remembers who watched last and opens straight to that profile when the TV comes back on; use 👤 to switch.

## Send to TV

A page for your phone ([docs/send.html](docs/send.html)) that searches TMDB and adds a show or movie to your lists or Ang's, through the same Supabase sync. Turn on GitHub Pages once (repo **Settings → Pages → Deploy from a branch →** this branch, `/docs`), then scan the QR code in **MyTV settings**. The QR code carries the sync details after the `#`, so they never sit on GitHub.

## Update channels

Every push builds a **test** build (release `latest`, a pre-release). TVs follow **stable** (release `stable`) unless switched to test builds in MyTV settings. To ship a build to the TVs: **Actions → Release to TVs → Run workflow**. Updates install while the TV is off.

## Customising

- **Colours:** [`ui/Theme.kt`](app/src/main/java/com/mytv/launcher/ui/Theme.kt) (`Palette.Background` is the gradient).
- **Add another team:** add a `Team(...)` in `Team.kt` and put it in `Teams.all`. You'll need its ESPN team ID: the number in the team's espn.com URL.

## Project layout

```
app/src/main/java/com/mytv/launcher/
  MainActivity.kt          screen switching, Home/Back handling
  LauncherViewModel.kt     all app state + actions
  apps/                    installed apps, ordering/hiding, Google TV search
  sports/                  ESPN client + parser, broadcaster → app mapping, teams
  watching/                Continue Watching: Watch Next, watch tracking, Trakt
  quiz/                    What to watch: questions, sources, ranking
  ui/                      Compose for TV screens
```
