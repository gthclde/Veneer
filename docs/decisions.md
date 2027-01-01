# Decisions log

Running log of decisions, spike results and deviations from the brainstorm notes
(the brainstorm is the source of truth and is not edited; deviations are recorded here).
Newest entries at the bottom of each section.

## Verified stack

Checked 2026-11-23. Re-check before every release, on the vendor's site, not from memory.

| Component | Used | Checked at | Note |
|---|---|---|---|
| Gradle | 9.9.2 | services.gradle.org/versions/current, docs.gradle.org/current/release-notes.html | Wrapper pinned with distribution SHA-256; CI checks the wrapper jar hash. |
| Android Gradle Plugin | 9.5.2 | Google Maven metadata (`com.android.tools.build:gradle`); developer.android.com/build/releases/gradle-plugin | **Deviation:** brainstorm says 9.4.x. 9.5.0 came out October 2026. The release-notes page lists up to 9.5.1; 9.5.2 is the newest stable on Google Maven. Needs Gradle >= 9.6.0, JDK >= 17, max API 37. Built-in Kotlin, no kotlin-android plugin. |
| Kotlin | 2.4.21 | kotlinlang.org/docs/releases.html | 2.5.0 is RC (planned December 2026); not used. The Kotlin version is set by the Compose compiler plugin version, which AGP's built-in Kotlin follows. |
| KSP | 2.3.14 | Maven Central metadata (`com.google.devtools.ksp:symbol-processing-api`) | **Deviation:** KSP is no longer versioned per Kotlin release, so there is no "matching" build. Compatibility with Kotlin 2.4.21 is proven by the build only as far as the plugin applies; Room code generation is first exercised when the data layer lands. |
| Compose BOM | 2026.11.01 | developer.android.com/develop/ui/compose/bom/bom-mapping, Google Maven | |
| Room | 3.0.3 (`androidx.room3`) | developer.android.com/jetpack/androidx/releases/room3 | 3.1.0 is alpha. With `androidx.sqlite:sqlite-bundled` 2.7.1 and the Room Gradle plugin (schemas in `app/schemas`). |
| Media3 | 1.11.1 | developer.android.com/jetpack/androidx/releases/media3 | 1.12.0 is beta. |
| GeckoView | 162.0.20261218144139 | maven.mozilla.org (`org.mozilla.geckoview:geckoview`, `maven-metadata.xml`: latest and release, updated 2026-12-21), checked 2027-01-01 | The brainstorm says 161.x; security fixes come only with the current version. Its POM declares `play-services-fido`, which is excluded (see 2026-11-30). |
| uBlock Origin | 1.78.2 | git tags of github.com/gorhill/uBlock | Official Firefox build from the GitHub release, fetched at build time and pinned by SHA-256. |
| kotlinx-coroutines / lifecycle-runtime-ktx | 1.11.0 / 2.11.1 | Maven Central, Google Maven | Latest stable. |
| androidx.sqlite (bundled driver) | 2.7.1 | Google Maven | Latest stable; JVM variant used by the tests. |
| Kotlin Multiplatform plugin / Android KMP library plugin | 2.4.21 / 9.5.2 | Same versions as Kotlin and AGP | developer.android.com/kotlin/multiplatform/plugin |
| OkHttp | 5.5.1 | Maven Central metadata (`com.squareup.okhttp3:okhttp`) | Apache-2.0. Feed and channel requests; no cookie jar. |
| Coil 3 (`coil-compose`, `coil-gif`, `coil-network-okhttp`) | 3.6.3 | Maven Central metadata, git tags of github.com/coil-kt/coil | Apache-2.0. Thumbnails, and the GIFs in comments (`coil-gif`, played by Android's own decoder). |
| kotlinx-serialization-json | 1.13.0 | Maven Central metadata (`org.jetbrains.kotlinx:kotlinx-serialization-json`, released 2026-11-11), checked 2026-11-26 | Apache-2.0. Reads YouTube's page data; only the `JsonElement` tree API, no compiler plugin. |
| WorkManager (`work-runtime`) | 2.12.0 | developer.android.com/jetpack/androidx/releases/work, Google Maven | Background feed refresh. |
| compileSdk | 37.2 | SDK repository (dl.google.com/android/repository) | **Deviation:** brainstorm says 37 unless a 37.1-only API is needed. GeckoView 160 requires compiling against 37.2 and Compose UI 1.13 against 37.1, so the build fails on 37.0. |
| targetSdk | 37 | | Unchanged. |
| minSdk | 33 | | Confirmed by the owner on 2026-11-23. |
| Build tools | 37.0.0 | SDK repository | AGP 9.5 minimum is 36.0.0. |
| JDK | 21 (toolchain), Java 17 bytecode | developer.android.com AGP 9.5 compatibility table (minimum 17) | Temurin 21 in CI. |
| activity-compose / core-ktx | 1.13.0 / 1.19.1 | Google Maven | Latest stable. |
| GitHub Actions | checkout v7.0.1, setup-java v6.3.0, upload-artifact v7.0.2 | git tags of each action repo | Pinned by commit SHA. |

## Decisions

- **2026-11-23 — Zero warnings.** Kotlin `allWarningsAsErrors`, Lint `warningsAsErrors`, and
  `org.gradle.warning.mode=fail` in `gradle.properties`, so it applies locally as well as in CI.
- **2026-11-23 — Three lint checks are disabled:** `GradleDependency`, `NewerVersionAvailable`,
  `AndroidGradlePluginVersion`. They fail the build whenever any dependency publishes a new
  version, which would break CI on days nobody changed anything. Versions are bumped on
  purpose, after the check documented in the table above. No other check is suppressed.
- **2026-11-23 — Android backup is off.** `allowBackup=false` plus data-extraction rules that
  exclude everything from cloud backup and device transfer. History, subscriptions and
  playlists leave the device only through the app's own export (brainstorm Q8).
- **2026-11-23 — Version.** `version.properties` is the only source. versionCode =
  major*10000 + minor*100 + patch; the build rejects minor or patch >= 100. Starting at 0.1.0.
  All three ABI APKs share one versionCode (F-Droid may later want one per ABI).
- **2026-11-23 — Signing.** The key is read from environment variables (`VENEER_KEYSTORE_FILE`,
  `VENEER_KEYSTORE_PASSWORD`, `VENEER_KEY_ALIAS`, `VENEER_KEY_PASSWORD`). When present, debug
  and release builds are both signed with it; otherwise the default debug key is used.
- **2026-11-23 — CI.** One workflow for pull requests and pushes to `master`: unit tests, lint,
  debug APKs uploaded per ABI as `Veneer-<version>-dev.<run>-<abi>.apk`. On `master`, if no
  release exists for the version in `version.properties`, it builds release APKs and creates
  tag `v<version>` with a GitHub release; without signing secrets that step is skipped with a
  warning. The Gradle caching action (`gradle/actions`) is not used; `setup-java` caches
  Gradle files.
- **2026-11-23 — Release builds are not minified yet.** R8 is switched on once there is real
  code to shrink and GeckoView's keep rules can be tested on a device.

- **2026-11-24 — uBlock Origin is fetched at build time**, not committed: the `fetchUblock`
  Gradle task downloads the signed Firefox build from uBO's GitHub release, verifies the
  SHA-256 and unpacks it into the APK as a built-in GeckoView extension. F-Droid will need
  this replaced by a source build or a vendored copy.
- **2026-11-24 — The adapter is a second built-in WebExtension** (`assets/extensions/veneer`).
  GeckoView has no "run this JavaScript" call; page scripts and CSS can only come from an
  extension. All YouTube-specific CSS, JS and parsing live there (brainstorm Q12), and it
  talks to the app over a native-messaging port.
- **2026-11-24 — Consent is pre-set by request header, not by a stored cookie.** The adapter
  adds `SOCS=CAI` ("reject all") to the Cookie header of YouTube requests that carry no
  consent cookie. GeckoView has no API to write a cookie into a session before it loads.
- **2026-11-24 — Gecko's own Safe Browsing and tracking protection are off.** Safe Browsing
  would download lists from Google; the engine only ever loads youtube.com, and uBlock Origin
  does the blocking. No crash handler and no telemetry delegate are registered.
- **2026-11-24 — Media3's `SimpleBasePlayer` is used behind `@OptIn(UnstableApi)`.** It is the
  intended base class for a player that mirrors an external one, but Media3 still marks it
  unstable, so its API may change between Media3 releases.

- **2026-11-24 — Phase 2 go-ahead (owner).** All five recommendations from the Phase 1
  summary accepted, the proposed Phase 2 order accepted, spike PR #2 merged as the record.
  Owner's note on the fallback: age restriction and bot checks cannot be resolved without
  signing in, so the app must first recognise them (YouTube's `playabilityStatus`) and show
  its own message; the full page is only for unknown states such as a consent dialog.
- **2026-11-24 — Data layer as a Kotlin Multiplatform module (`:data`).** Room 3's testing
  guide recommends local JVM tests with Room KMP and the bundled SQLite driver instead of
  Robolectric. `:data` therefore has an Android target (used by the app) and a JVM target
  (used only by the tests), built with AGP's `com.android.kotlin.multiplatform.library`
  plugin. Room's generated database constructor is an `expect object`, which needs the
  documented compiler flag `-Xexpect-actual-classes` (expect/actual classes are Beta).
  Both targets use `BundledSQLiteDriver`, so tests and phone run the same SQLite.
- **2026-11-24 — Own schema, version 1** (`data/schemas`): `videos` (shared by feed,
  history and playlists; unknown durations stay null until filled in), `subscriptions`,
  `feed_entries` (newest 100 per channel), `watch_history` (playback started = watched),
  `playback_positions` (separate, own setting and clear button), `playlists` and
  `playlist_items` (positions 0..n-1, duplicates allowed), `saved_playlists` (YouTube
  playlists as bookmarks), `search_history`. Video rows are always updated in place, never
  replaced, so history and playlists are not lost through cascades.
- **2026-11-24 — Privacy rules live in the repositories.** History, positions and searches
  are only written when their setting is on and incognito is off; incognito does not even
  store the video. Resume skips the first 5 s and the last 10 s.

- **2026-11-24 — What an age-restricted video looks like** (owner's test, `HtVdAasjOgU`,
  build dev.14): YouTube shows "Sign in to confirm your age — This video may be
  inappropriate for some users" with a "Sign in" button inside the player area, so it stays
  visible with the player-only CSS; nothing plays (0 / 0 s). Plan for the player core: read
  `playabilityStatus` and show the app's own message instead (age restriction: needs a
  signed-in account, not supported; bot check: message plus one retry in a fresh session;
  unavailable: YouTube's reason text). The full page is shown only for states the adapter
  does not recognise.

- **2026-11-24 — Age restriction as reported by YouTube** (same test, log): `playabilityStatus`
  is `LOGIN_REQUIRED` with reason "Sign in to confirm your age", and the response has no
  formats at all. The adapter kept retrying to switch off autoplay every 3 s on that page;
  the player core stops all page work once a video is reported unplayable.
- **2026-11-24 — Workflow (owner).** One branch per pull request is fine. The owner tests each
  pull request's APK; after the OK it is merged and the merge produces a new version. The
  version is raised as the last commit of each pull request: minor for each Phase 2 step,
  patch for fixes.

- **2026-11-24 — Phase 2 step 2 split in two pull requests.** 2a "playback core" (engine,
  queue, playability, resume and history, links, first player screen) and 2b "player screen"
  (mini player with drag-down, landscape/fullscreen #3, quality and data saver, queue
  screen, PiP polish).
- **2026-11-24 — Spike engine replaced.** `GeckoHost` (one runtime, uBO and adapter, the
  background-script channel), `PlaySession` (one private session per video, typed page
  events), `PlayerController` (queue, playability, fallback, resume, history, Media3). The
  spike's measurement tools (start-time test, codec/consent/uBO switches) are gone; the
  diagnostics screen keeps the log, player stats and uBO's filter-list page.
- **2026-11-24 — Isolation rules in code:** every video gets a fresh private session; the next
  one opens only after the previous is closed and Gecko's private cookie store is empty (polled
  through the adapter, at most 1.5 s). At app start, site data of youtube.com, google.com,
  googlevideo.com, ytimg.com and doubleclick.net is cleared; extension storage (uBO's lists)
  is kept. uBO is switched back on at start if an earlier build switched it off.
- **2026-11-24 — Playability handling:** age restriction, other sign-in reasons and
  unavailable videos close the session and show the app's message; a bot check is retried
  once in a fresh session; an unknown status, a consent page or nothing playing after 15 s
  shows the full page with a "Back to player" button.
- **2026-11-24 — Resume** uses YouTube's own `t=` URL parameter, so playback starts at the
  saved position without a visible seek. A shared link's own time wins over the resume point.
- **2026-11-24 — Links:** Veneer accepts "Share" (text) and "Open with" for youtube.com,
  m./music.youtube.com and youtu.be. The VIEW filter is deliberately not an App Link
  (`autoVerify="false"`, as lint recommends): Veneer cannot verify youtube.com; the user can
  allow the links in Android's "Open by default" settings.
- **2026-11-24 — Material 3 1.5 deprecations:** the value/callback overloads of `Slider` and
  `OutlinedTextField` are deprecated; the player uses `SliderState` and the link field
  `TextFieldState`.

- **2026-11-24 — Player sheet (step 2b).** One GeckoView that is resized between the expanded
  position (top, 16:9; full screen in landscape) and the mini bar (bottom left, 64 dp high)
  while dragging, so the page never has to move to another view. Drag the video down to
  collapse, tap the mini bar to expand, Back collapses, the mini bar's close button empties the
  queue. Vertical drags go to the sheet, horizontal drags are still kept from the page.
- **2026-11-24 — Full screen:** landscape with the player expanded is full screen (system bars
  hidden, swipe shows them). The full-screen button turns the screen to landscape, or hands
  rotation back to the sensor.
- **2026-11-24 — Video quality:** the effective quality is the lowest of the user's choice
  (remembered across videos; "Auto" leaves it to YouTube), the data-saver cap on metered
  networks (setting, off by default, switch in step 6), and 144p while the app is in the
  background without picture-in-picture (brainstorm Q9; the audio track is unaffected, spike 4).

- **2026-11-24 — Player sheet, second version** (owner's test of dev.20: stopped half-way,
  jumpy, no fling). Now Compose's `AnchoredDraggable`: it always settles at one end, a fling or
  passing 30 % of the way decides which. The video keeps its expanded size while moving and
  is only scaled; it is resized once on landing. For that GeckoView uses its TextureView
  backend (a SurfaceView cannot be scaled; costs some GPU work during playback).
- **2026-11-24 — Resume rules (owner):** only a video opened directly (Play, a shared link)
  continues from the saved position; queue entries and the automatic next video start from 0.
  A video watched to the end forgets its position. If the resume point turns out to be in the
  last 10 s once the length is known, playback starts from 0. (Before, a finished video kept
  its full length as position, and a queued copy jumped straight to its end.)
- **2026-11-24 — After the end of a video** YouTube ignores `play()` on the video element; play
  and seek now use the player API (`playVideo`, `seekTo`), which restarts it. The "ended"
  state stays until playback starts again, and YouTube's own controls, end screen and pause
  overlays are hidden by the adapter's CSS (the app has its own controls).
- **2026-11-24 — Subtitles stay in 1.1** (owner), tracked in #8. Seek-bar preview frames are
  in the backlog as #9 (from YouTube's storyboard sprites; version not decided).

- **2026-11-24 — Adapter CSS is now an allow-list:** inside `#movie_player` only the video
  container, YouTube's buffering spinner and the caption area (for subtitles, 1.1) are shown.
  The owner's test showed a new end-screen grid that the old block-list missed; an allow-list
  also covers whatever YouTube adds or renames later.
- **2026-11-24 — End of a video from two signals:** the `ended` event of the video element and
  YouTube's player state (`getPlayerState() == 0`); on a long video only the latter came, so the
  queue did not move on. The adapter reports the end once per play, the controller ignores
  repeats.
- **2026-11-24 — Keyboard:** the app frame pads for `safeDrawing` (system bars, cutout and
  keyboard, `adjustResize`), so the mini player sits on top of the keyboard while typing.

- **2026-11-25 — Player sheet, third version** (owner's test of dev.23: laggy when the keyboard
  opens, once the page sat off-centre after expanding again). The browser view now keeps the
  expanded size at all times and is only scaled into the player box (measured and scaled in
  layout), so Gecko never sees a resize while collapsing or expanding; the off-centre page was
  most likely Gecko keeping a zoom or scroll position from the small size. The app frame no
  longer shrinks for the keyboard; the mini bar and the small video are lifted by the keyboard
  height in the placement step only, so the keyboard animation does not recompose or re-measure.

- **2026-11-25 — Full-screen button and rotation:** the button forces landscape (or, to exit,
  portrait) and hands rotation back to the sensor once the phone is held that way (like
  NewPipe). Before, "exit" only released the lock, which did nothing after rotating by hand.
  The release waits until the phone has been held that way for 1 s (releasing at once made
  the screen flip back for an instant while Android's rotation detection caught up), and with
  auto-rotate switched off the forced orientation is kept until the button is used again.
- **2026-11-25 — Keyboard:** expanding the player (or a new video opening it) clears focus and
  hides the keyboard; it belonged to the link field, which the expanded player covers.

- **2026-11-25 — Full screen as a state machine** (owner's suggestion after several rotation
  edge cases). `ScreenMode` is pure and unit-tested; it decides full screen from how the phone is
  held (sensor, steady for 0.3 s), the button, whether the player is expanded and whether
  auto-rotate is on. While the player is expanded the app requests the orientation itself
  (portrait or landscape) instead of handing it to Android's auto-rotation, which removes the
  races between the two. The button's choice wins until the phone is held to match it; then
  holding decides again. Back in full screen leaves full screen first. Replaces the earlier
  orientation lock and its timer.
- **2026-11-25 — Keyboard** is hidden only once the player has settled at the top after the
  finger is lifted (not while dragging past the threshold).

- **2026-11-25 — Sheet travel with the keyboard open:** the collapsed end of the sheet now sits
  on top of the keyboard's target height (`imeAnimationTarget`, which changes once per show or
  hide), so the player follows the finger 1:1 also with the keyboard open. Before, the travel
  assumed no keyboard and the player lagged behind the finger.
- **2026-11-25 — Audio focus:** Gecko plays the sound but does not take part in Android's audio
  focus, so the app requests it while playing: a short loss (voice typing, calls, navigation)
  pauses and resumes afterwards, a permanent loss (another media app) pauses, unplugged
  headphones pause.
- **2026-11-25 — CI storage:** pull-request runs upload only the arm64 APK, kept 7 days
  (three APKs of ~240 MB per run, kept 90 days, exhausted the private repository's free
  artifact storage). Documentation-only changes skip CI. Releases still carry all three ABIs.
  While Actions is unavailable, test builds are built in the session and signed with the same
  release key, so they install over CI builds.
- **2026-11-26 — CI storage, second step** (the quota was still hit after deleting old runs;
  GitHub recalculates with a delay, and one 240 MB APK per push would fill 500 MB again
  quickly): test builds compress Gecko's native libraries (arm64 test APK 240 → 150 MB;
  releases unchanged), the workflow deletes a branch's older test builds before uploading the
  new one, and a failed upload is a warning instead of a red run.

- **2026-11-25 — Subscriptions and feed (step 3).** The feed comes from each channel's RSS feed
  (`/feeds/videos.xml?channel_id=`), fetched with OkHttp outside Gecko, without a cookie jar;
  only the "reject all" consent cookie is sent (`SOCS=CAI`), which also keeps channel-page
  requests from being redirected to the consent page. The parser is SAX from `javax.xml`
  (works on Android and in JVM tests) and refuses document type declarations. Shorts are
  recognised by their `/shorts/` link in the feed; durations stay unknown until a video has
  played or appears on a search or channel page (see step 4).
- **2026-11-25 — Refresh:** opening the feed refreshes channels older than 30 minutes; pulling
  down refreshes all; WorkManager refreshes channels older than 1 hour every 4 hours when a
  network is available. Four feeds are fetched in parallel; a failure is counted per channel
  and shown in the subscriptions list.
- **2026-11-25 — Subscribing** before search and channel pages exist: a Subscribe button below
  the channel name in the expanded player, and a field in the Subscriptions tab that takes
  channel links (`/channel/UC…`, `/@handle`, `/c/…`, `/user/…`; handles are resolved by
  loading the channel page) or video links (played). Tabs sit at the top so they do not
  compete with the mini player at the bottom.
- **2026-11-25 — Thumbnails** are loaded by Coil straight from `i.ytimg.com` (no cookies), as
  NewPipe does; this reveals the device's IP address to YouTube's image server, like every
  other request.
- **2026-11-26 — Feed depth and Shorts (owner's test of 0.5.0):** the feed reached back only a
  few days for channels posting many Shorts, because a channel's RSS feed holds its 15 newest
  uploads, Shorts included. Each refresh now also reads the channel's automatic "videos" list
  (`feeds/videos.xml?playlist_id=UULF…`, regular videos only; 15 entries reached back 8 months
  instead of 2 for Kurzgesagt) and, while Shorts are shown, its Shorts list (`UUSH…`). A
  missing list is not an error. Shorts have their own feed (Videos / Shorts chips above the
  feed); the feed menu has "Show Shorts" (default on; off hides the Shorts feed and skips the
  Shorts lists). Pruning keeps the newest 100 videos and 100 Shorts per channel separately.
  Older videos than these lists hold need the "load more" decision (see step 4).
- **2026-11-26 — Brand colours (owner's request):** a dark base (`#0B0F0D`, always dark, no
  wallpaper colours) with light text and light buttons, and bright neon green (`#39FF14`) as
  the brand mark, used sparingly: launcher icon, progress bars on thumbnails (now on a light
  track; the old ones were barely visible), the seek bar, the mini player's progress line, the
  selected tab, "now playing", loading and refresh indicators, switches. Selected rows use a
  dark green tint.
- **2026-11-26 — Light and dark (owner's follow-up):** the app follows the system's dark/light
  setting instead of always being dark; both modes carry the neon mark. On the light base
  (`#F7FAF8`) pure neon is nearly invisible, so bars and indicators use a slightly deeper
  green (`#22D30A`) and small green text a readable `#0D7A00`; marks over video and thumbnails
  stay pure neon. Buttons are dark on light and light on dark. The launcher icon stays neon on
  dark in both modes.
- **2026-11-26 — Theme setting (owner's request):** a first Settings page (gear next to search)
  with Appearance: as in the system, light or dark. Applied through Android's per-app night
  mode (`UiModeManager.setApplicationNightMode`), so window background, system bars and
  dialogs follow too; the activity handles the `uiMode` change itself, so the player and the
  page stack survive the switch. The page also has "Show Shorts" and the diagnostics link
  (moved from the bottom of the Subscriptions tab). Step 6 fills in the rest.
  Also fixed: text outside a card (video titles, channel names in the lists) was drawn black
  on the dark base, because no default text colour was set for the app's background.

- **2026-11-26 — Search, channel pages and video page (step 4); deviation from the brainstorm.**
  The brainstorm (Q13) has a short-lived Gecko *data session* load search and channel pages.
  Instead, search and channel pages are fetched like the RSS feed: one plain HTTPS GET of the
  same desktop page the web client loads (`/results?search_query=…`, `/channel/UC…/videos`),
  same consent cookie, no cookie jar, the device language as `Accept-Language`, and the
  page's own data (`ytInitialData`, brainstorm Q10) read in Kotlin. Reasons: well under a
  second instead of a Gecko page load (~4 s), no second Gecko session next to the playing one
  (both would share the private cookie jar, see Phase 1 recommendation 1), and the parsers are
  tested on the JVM against real pages (fixtures captured 2026-11-26). If YouTube starts
  refusing plain requests, a Gecko data session can feed the same parsers.
- **2026-11-26 — Video page** data (description, view count, publish date, chapters, related
  videos) comes from the watch page that is playing anyway: the adapter hands over the raw
  related items and the app reads them with the same parser as search and channel pages, so
  one fix covers all three. No extra request.
- **2026-11-26 — Parsers take both item shapes** YouTube serves today (`videoRenderer` and the
  newer `lockupViewModel`), skip unknown items, and fall back to searching the whole tree when
  the expected path is gone. Search keeps videos and channels and skips shelves ("Latest
  from …", "People also watched", Shorts shelves), playlists and posts. Channel search results
  show handle and subscribers told apart by the "@" (YouTube currently puts the handle in the
  field called `subscriberCountText`).
- **2026-11-26 — "Load more" (owner's decision: option 1, the way NewPipe does it).** The next
  page of search results and older channel videos come from the request the web client makes
  when a list scrolls to its end: a POST to `/youtubei/v1/search` or `/browse` with the page's
  continuation token. It carries what the page itself gave for this: client name and version,
  language and region, and the visitor ID the page was served with (anonymous, no cookies; it
  links the "more" request to the page it continues, as in a browser). The page's copy of the
  device's IP address and user agent are not sent back. Consent cookie only, no cookie jar.
  The list asks for more when its end comes into view; a failure shows a retry button. The
  feed does not page: it is built from the RSS lists (see "Feed depth and Shorts"); older
  videos of a channel are on its channel page.
- **2026-11-27 — Reviving the player (owner's test: after a long pause in the background, play
  did nothing until another video was started).** A long background pause can cost the page:
  Android may kill Gecko's content process, and YouTube's stream links expire after some
  hours. Now a killed or crashed page is noticed (Gecko's crash/kill callbacks); while playing
  it is reloaded at once, while paused on the next play. Pressing play on a live page that
  does not start within 5 s also reloads it. Reloading opens a fresh session of the same queue
  entry at the paused position; after two reloads without playback the page is shown instead.
- **2026-11-27 — "Load more" kept spinning once (owner's test).** Likely cause: a part that held
  only items already shown left the list length unchanged, so the footer did not ask again
  until scrolled away and back. The footer now asks again for each new next-page token, and
  paging stops when YouTube returns the same token twice.
- **2026-11-27 — Watched and "not interested" are separate states (issue #15, owner agreed).**
  *Watched* belongs to the video (history, progress bar, resume, every list); *not interested*
  only hides it from the feed and records nothing else. "Watched" means fully watched: played
  to the end or marked by hand; started videos keep their progress bar and stay in the feed.
  Marking by hand is an explicit request and is kept also with history off or in incognito;
  playing to the end follows the history setting. "Mark as unwatched" removes the mark and the
  resume position, and the history entry too if it only existed because of the mark.
- **2026-11-27 — Feed gestures (owner's choice):** swipe left hides a video from the feed,
  swipe right marks it watched; the same swipe on a hidden or watched row undoes it. No undo
  snackbar: the feed menu's "Show hidden videos" shows hidden ones dimmed, to un-hide them by
  swipe or menu. "Hide watched videos" (feed menu and Settings) leaves fully watched videos
  out of both feeds.
- **2026-11-27 — Database schema 2** adds `watch_history.finished_at` and the `feed_hidden`
  table through a Room auto-migration. A JVM test builds a filled database exactly as schema
  file 1 describes it and opens it with the current code, so users' data is migrated, never
  recreated.
- **2026-11-27 — History tab (step 5):** the watch history, last watched first, with progress
  bars and watched marks; playing an entry continues where it was left; entries can be marked
  watched/unwatched or removed, and the whole history cleared (resume positions stay).
  Search results, channel pages and related videos now show progress and watched marks too.
- **2026-11-27 — Getting the log out (owner's request):** sharing a file was awkward (no copy,
  no save to storage). Diagnostics now also has "Copy log" (this app start's log, at most 300
  lines, as text to paste) and "Save log…" (the system file picker, for example Downloads).
- **2026-11-27 — Feed refreshes run in the refresher's own scope.** A log showed a refresh
  cancelled by leaving the screen and counted as a failed feed. Refreshes no longer belong to
  a screen, and a cancelled one is not counted as a failure.
- **2026-11-27 — Owner's test of 0.7.x:**
  - *Channel pictures:* subscribing from the player or a link stored no picture (only the
    channel page has one; the RSS feed has none). A refresh now fetches the channel page once
    for subscriptions without a picture.
  - *Swipe rows looped with "Show hidden videos"* (flying in, flickering between "show again"
    and "hide"): Material's SwipeToDismissBox fired its dismiss again by itself on rows that
    appeared, so hide/unhide toggled endlessly. Replaced by a plain horizontal drag that acts
    once when the finger lets go past a third of the row.
  - *Stutter when flinging the feed:* the feed query re-ran every few seconds during playback
    (resume positions) and every visible row recomposed, because Compose treated the Room
    classes from the data module as unstable. Now: unchanged results are dropped
    (`distinctUntilChanged`), a stability configuration lets rows with equal data skip, rows
    have a content type, and only dimmed rows get a graphics layer. Test APKs are now release
    builds (not debuggable): Compose runs much slower in debuggable builds, so the earlier test
    builds were slower than a release. R8 is still off (open item).
- **2026-11-27 — Local playlists (step 5):** a Playlists tab (the home tabs scroll now: four
  tabs and two icons do not fit a phone at a fixed width) and a playlist page with Play all,
  Shuffle, Rename and Delete; entries can be moved up or down, removed, marked watched, and
  playing one plays the playlist from there. "Add to playlist" is in every video menu, next to
  the channel under the player (current video) and on the queue ("Save as playlist"); the
  picker also creates new playlists. Reordering by dragging is not built yet (menu only).
- **2026-11-27 — Privacy settings and incognito (step 5):** Settings has "History and privacy":
  incognito, watch history, resume, search history, and clearing each of them. Incognito is
  kept in memory only (brainstorm Q14: "for that session"), so it is off at every app start;
  while on, an "Incognito" chip next to search shows it and turns it off with a tap.
- **2026-11-27 — Releases skipped after merging several pull requests in a row:** runs for
  master shared one concurrency group, and GitHub keeps only one waiting run per group, so
  v0.7.0 and v0.7.1 were cancelled before they ran. Master pushes now get a group per commit;
  the two runs were re-run one after the other.
- **2026-11-27 — Settings (step 6):**
  - *Audio:* "Prefer original audio" (default on, owner's rule) and an optional preferred
    language. The adapter tries them in order (`#veneer=audio:original+de`): the original
    first, so a preferred language only picks the track where the original cannot be told
    apart; with the original switched off, the preferred language is tried first. No match
    keeps YouTube's choice.
  - *Video quality:* the player's choice (now also in Settings) and the data saver ("On
    mobile data, at most", off by default, brainstorm Q16). Audio is never lowered; the
    background still drops video to the lowest step.
  - *Search:* "Suggestions from YouTube" can be switched off (earlier searches are still
    suggested), as announced in step 4.
  - *App language:* opens Android's per-app language page (English or German); the build
    already generates the locale list.
- **2026-11-27 — NewPipe import (step 7, brainstorm Q8: one-way).** Settings → Import takes a
  NewPipe backup (ZIP with `newpipe.db`), NewPipe's subscription export (JSON) or Google
  Takeout's subscriptions (CSV, alone or inside the Takeout ZIP); the type is recognised from
  the content. The reader was written from NewPipe's published Room schema files (versions 6
  to 9, read on 2026-11-27; no NewPipe code used, per the licence rule): subscriptions,
  streams, stream_history, stream_state, playlists (+ join), remote_playlists,
  search_history. Columns are looked up before use, so older and newer schemas only lose
  what they lack (tested with schemas 9 and 6). Only YouTube entries are taken; other
  services are counted and reported. Only videos that history, positions or playlists refer
  to are stored (NewPipe's streams table also holds its feed). Dates are expected in
  milliseconds; values that only make sense as seconds are converted.
- **2026-11-27 — Import merges and is repeatable:** existing subscriptions stay as they are;
  history keeps the later date and higher play count; a resume position is taken only where
  Veneer has none, and a NewPipe position within the last 10 s marks the video fully watched;
  a playlist with an existing name gets only its missing videos; searches keep the later
  date. Importing the same file again adds nothing. Nothing is written before the owner
  confirms the counts; the import ignores the history settings (an explicit request).
  NewPipe's settings files are not read. The ZIP's database is copied to the cache under a
  fixed name (no paths from the archive are used) with a 1 GB limit, and deleted afterwards.
- **2026-11-27 — Nightly smoke test (step 8).** `.github/workflows/smoke.yml` runs every night
  at 03:17 UTC (and by hand) the smoke tests in `app/src/test/.../smoke`: the app's own request
  and parsing code against live YouTube (channel RSS feed, the videos and Shorts lists, search
  with "load more", the channel page with "load more", suggestions, and the watch page's player
  data: playability, separate audio and video formats, related videos). They are skipped in
  normal builds and run with `-Pveneer.smoke=true`. A failure opens or updates an issue
  labelled `smoke-test`. YouTube often refuses data-centre addresses (seen from the build
  container on the watch page); such a refusal marks the check *skipped* with a warning, not
  failed. Other network errors are retried once after 10 s (one run saw a channel page
  without page data that was fine on the next run), and an error says what page came instead
  (title, size, consent or bot-check markers). First runs on GitHub: feed, lists, search
  with "load more", channel page with "load more" and suggestions passed; the watch page was
  skipped (bot check). Not covered: the adapter inside Gecko (selectors, player API), which needs a real
  browser session; that remains the owner's device test.
- **2026-11-28 — Quality and subtitle changes are checked (owner: quality changes had no
  effect, subtitle language could not be switched).** Both commands now read back what
  YouTube does: quality via `getPlaybackQuality`/`getPlaybackQualityLabel` after 2.5 s,
  repeated with the older `setPlaybackQuality` call up to three times; subtitles via
  `getOption("captions", "track")`, with the track cleared and set again by language if the old
  one stays. The player's quality button shows what YouTube actually plays, and its menu says
  when the mobile-data cap (data saver) holds the quality down. The log shows the chosen
  quality, the cap and the result. The cause on the owner's phone is not known yet.
- **2026-11-28 — Subtitles came back after "Off" (owner).** The checks and retries of an
  earlier subtitle choice kept running and could switch a track on again after "Off". Every
  choice now carries a number; checks of an older choice stop. "Off" clears the track, unloads
  YouTube's subtitle module and checks after 0.6 s that no track is shown, repeating up to
  five times. The log line `captions: {on: false, showing, ok, attempt}` shows the result.
- **2026-11-28 — Subtitles and quality reworked after reading YouTube's player code (owner, on
  0.13.1-local.3: subtitles on by default for some videos, the language did not switch, after
  "Off" they never came back; 1080p played as 720p, "Auto" looked stuck).** The player code
  (`base.js` and `captions.js` of player b485e332) showed the causes:
  - the track list leaves out generated tracks unless asked with `{includeAsr: true}`, so most
    languages were "not found" and YouTube's own English stayed;
  - `unloadModule("captions")` (used for "Off") leaves the module without a track list; after
    it no track can be set, which is why subtitles never came back;
  - YouTube turns subtitles on by itself for some videos (audio language differs from the page
    language, uploader settings, "captions initial state").
  Now the app tells the adapter what it wants at every start (the choice for this video, else
  the language from Settings, else off), and the adapter's poll loop compares that with
  `getOption("captions", "track")` and corrects it the way YouTube's own menu does
  (`setOption("captions", "track", track or {})`), with `toggleSubtitles`/`toggleSubtitlesOn`
  and `loadModule` as fallbacks, never `unloadModule`. If YouTube later changes the track by
  itself, that is corrected up to three times. The subtitles button shows what YouTube really
  shows.
  Quality: `setPlaybackQuality(q)` equals `setPlaybackQualityRange(q, q)`, and "auto" really
  hands the choice back; "stuck" was the button, which showed only the playing step. It now
  adds a small "AUTO" while YouTube chooses, the menus mark the current choice, and the quality
  menu lists only the steps YouTube offers for the video. YouTube lowers the quality by itself
  when frames are dropped (its "performance cap", kept per codec); the menu says so when the
  played step differs from the choice, and the log has dropped and total frames.
- **2026-11-28 — Share (owner).** The video page has a share button: Android's share sheet
  with `https://www.youtube.com/watch?v=…`, which also offers "Copy"; Veneer itself is left
  out of the list. Its menu offers the plain link or the link at the current position
  (`&t=…s`). Every video menu in the lists has "Share" too. An "Open in browser" button was
  tried in 0.14.0-local.1 (an intent selector for the browser category, because Veneer also
  opens YouTube links) and did not open the browser on the owner's phone; the owner dropped it,
  as sharing to the browser does the same.
- **2026-11-28 — The start page's tabs can be rearranged (owner).** Hold a tab and drag it
  along the row; it swaps places with a neighbour once it has passed that neighbour's middle
  (`TabDrag`, tested). The order is stored in the settings (`tab_order`), and the first tab is
  the one shown when the app starts. Tabs added in later versions follow at the end.
- **2026-11-28 — New logo (owner: the placeholder looked "scuffed").** Drawn from scratch: a
  play triangle made of three stacked layers (plies of veneer), the top one in the full brand
  neon, the two below dimmer, on the same dark background. One vector serves as the launcher
  foreground and as the monochrome layer for themed icons (the layers differ only in alpha),
  and it stays inside the adaptive icon's safe zone. The owner chose it over three
  alternatives (a "V" of two bands, a "V" with a small play triangle, three stacked play
  triangles), which are kept in `docs/logo/alternatives/`. The logo is centred by its
  smallest enclosing circle, so its corners are equally far from a round icon's edge (the
  first draft was centred by its bounding box and sat left of the centre; owner's report).
  Reworked once more (owner: the top slice was far too large, and the alternatives still felt
  off in a circle): the logo's three layers now have the same thickness (the top one had 40 %
  of the height and 61 % of the area) on an exactly equilateral triangle; the "V" marks are one
  strip folded into a mirror-symmetric "V"; the stack's triangles sit straight behind one
  another. The rules used (shapes whose centres agree, visual weight instead of the bounding
  box, overshoot for pointed ends, an even rhythm) and the sources are in `docs/logo/README.md`.
  `docs/logo/generate.py` draws everything and writes the launcher drawable.
- **2026-11-28 — R8 on for release builds (owner: "go with R8 and APK size").** Release
  builds are shrunk (`isMinifyEnabled`, `isShrinkResources`): dex 39 MB -> 7 MB, the arm64
  APK 240 MB -> 207 MB. Names are kept (`-dontobfuscate`) and so are file names and line
  numbers, so stack traces in the in-app log stay readable; renaming would save about another
  3 MB. No rules of Veneer's own were needed: it uses no reflection, and the libraries bring
  theirs. Checked in the build output: GeckoView keeps its whole API and every class its
  engine calls over JNI; Room's and WorkManager's generated databases and the workers are
  kept. Debug builds stay unshrunk, so R8 problems show only in release builds and on the
  device. (Pull-request APKs are release builds since 2026-12-29.)
- **2026-11-28 — Native libraries compressed in release builds too (owner's choice).** The
  arm64 release APK is 105 MB to download instead of 207 MB; every update, above all every new
  Gecko, is a full download from GitHub (later F-Droid). Android extracts the libraries at
  install, so the app takes about 284 MB on the phone instead of about 207 MB.
- **2026-11-28 — Back to the player alone when a shown page starts playing (owner: after a
  long pause the video no longer filled the player; the whole YouTube page was visible).**
  When nothing plays within 15 s, or a dialog comes up, the app shows the whole page so it can
  be dealt with. After a long pause Android has often ended Gecko's content process, so
  resuming reloads the page from cold and can pass those 15 s; when the video then started,
  the app went back to "playing" but left the page shown. Now any start of playback shows the
  player alone again (log: "playing: showing the player alone again").
- **2026-11-28 — Full-screen controls away from the gesture zones (owner: the seek bar sat
  too close to the edges; the bottom edge starts "switch apps").** In full screen the time,
  buttons and seek bar keep out of Android's gesture zones as the system reports them
  (`WindowInsets.systemGestures`, which follow the back-gesture sensitivity, and the camera
  cutout), plus 8 dp at the sides and 12 dp at the bottom; at least 16 dp at the sides and
  24 dp at the bottom where a mode reports no zones.
- **2026-11-30 — Channel pages: "load more" continued with the oldest videos (owner: after a
  few dozen videos the list jumped years back, hundreds of videos missing).** The channel
  page's data has the grid's own "load more" token and, after it, one token per sort chip
  (Latest, Popular, Oldest). The parser took the last token of all, which is "Oldest". It now
  takes the grid's continuation item. The parser test checks the token itself (it only checked
  that there was one); without the fix it fails.
- **2026-11-30 — The isolated page is kept at its top left (owner, with a screenshot and a log:
  after the app came back from the background the video sat lower than the player, the top
  black; full screen and back fixed it).** The cause is not known: the log shows only the trip
  to the background and back. Either the page was scrolled (YouTube's own code can scroll it,
  and `overflow: hidden` does not stop scripts) or Gecko's view kept a scroll offset across the
  rebuilt surface. Now the adapter undoes every scroll of the isolated page at once, and on
  return to the foreground the app scrolls Gecko's view to the top
  (`PanZoomController.scrollToTop`) and has the adapter log where the player sits
  (`viewport: {reason, shifted, before, after}`), so the next occurrence names the cause.
- **2026-11-30 — Playlists: drag to reorder.** Every entry on a playlist page has a handle
  (☰) at its start; dragging it moves the entry, the others slide out of its way, and near the
  top or bottom edge the list scrolls by itself. The new place is saved when the entry is let
  go (`PlaylistRepository.move`). The order logic is the start page tabs' (`DragOrder`, was
  `TabDrag`), with heights instead of widths. "Move up" / "Move down" stay in the menu for
  screen readers.
- **2026-11-30 — Google Play Services removed from the APK (found while checking GeckoView
  161).** Mozilla's GeckoView release on Maven declares `play-services-fido` (with
  play-services-base, -basement and -tasks) as a runtime dependency, for WebAuthn. Every Veneer
  APK so far contained it: 621 Google classes in the 0.17.2 release dex, against the owner's
  rule (no Google Play Services, F-Droid compatible). Now `com.google.android.gms` and
  `com.google.firebase` are excluded from every configuration of the app, so no dependency can
  bring them in again, and R8 is told the missing classes are expected. Checked with `dexdump`:
  no `com.google.android.gms` class is in the APK; the only references left are in GeckoView's
  `WebAuthnTokenManager`. That code is never reached: WebAuthn is switched off with the Gecko
  preference `security.webauth.webauthn = false`, from a config file Gecko reads at start
  (`configFilePath`, honoured in release builds). The adapter logs a warning if a page can still
  see WebAuthn.
- **2026-11-30 — GeckoView 161.** Updated from 160.0.20261116130455 to 161.0.20261118180411,
  Mozilla's current release on maven.mozilla.org (checked 2026-11-30). Its dependencies are the
  same as 160's (Kotlin 2.4.21, Media3 1.11.1, AndroidX core 1.19.1, play-services-fido 21.3.1,
  which stays excluded). No change to Veneer's code was needed, and nothing Veneer uses is
  deprecated (the build fails on any warning). arm64 release APK: 105.9 MB.
- **2026-11-30 — uBlock Origin download retried.** The release build for 0.17.2 failed because
  GitHub's download server answered "HTTP 618" for the uBO release file; the job was run again.
  The download (`fetchUblock`) now tries up to four times, with 5, 10 and 15 s pauses, before
  the build fails. The checksum check is unchanged.
- **2026-12-02 — Fewer feed requests (owner: pulling to refresh again and again might bring bot
  checks).**
  - Pull to refresh refreshes only channels not refreshed in the last 60 s; when none is due, a
    short message says the feed was refreshed less than a minute ago.
  - Opening the feed refreshes channels older than 30 min (unchanged; stricter than the 5–10
    min the owner suggested), the background refresh runs every 4 h for channels older than
    1 h (unchanged).
  - A channel's videos or Shorts list that does not exist (404: no Shorts, no long videos) is
    not asked for again for a week (`CheckTimes`, kept in the app's settings); the log says
    so once instead of on every refresh.
- **2026-12-02 — Going public: a fresh repository, Apache License 2.0.**
  - The private repository was renamed to `Veneer-archive` and stays private, with the old
    issues and pull requests. The public `gthclde/Veneer` starts from the same history with
    the owner's commit address replaced by GitHub's no-reply address (31 merge commits;
    `git filter-repo --mailmap`). Rewriting the old repository in place was not enough:
    GitHub keeps every pull request's commits under read-only references, and 31 of 32
    still reached the old address. Files are identical; commit IDs, tags and releases are
    new (releases restart with v0.19.0, the first build without Google Play Services).
    Issue and pull request numbers in old commit messages refer to the archive.
  - The repository is SHA-1 (a first attempt was created as SHA-256, which Git still calls
    experimental and which not all tools read).
  - Licence: the owner asked for one that is very permissive for others, so **Apache License
    2.0** (patent grant included; the licence of most of the stack). Copyright names the
    GitHub account, not a person. No NewPipe code is in the repository. The APK also carries
    uBlock Origin (GPLv3, unmodified, its licence text inside the extension) and GeckoView
    (MPL 2.0); `NOTICE` lists them. A licences screen in the app is a later step.
- **2026-12-02 — Remote adapter updates (brainstorm Q12; owner approved the design).**
  - *What:* only the adapter's page script (`content.js`: selectors, CSS, player commands, page
    data), never app code. The Kotlin parsers for feeds, search and channel pages still need an
    app update.
  - *How it is loaded:* the extension no longer lists `content.js` in its manifest. Its
    background script registers the page script with `contentScripts.register` at start, as
    the app chooses: the built-in file or the text of a downloaded update. GeckoView 161 has
    that API (checked in its `omni.ja`), and it takes code as text. A new registration applies
    to pages opened later, i.e. from the next video. If the app does not answer within 5 s, or
    registering fails, the built-in file is registered. The extension's version went to 0.2.0
    so Gecko reads the new manifest.
  - *Where from:* every release of this repository carries `veneer-adapter.js`,
    `veneer-adapter.json` (adapter protocol, version code, the script's SHA-256) and
    `veneer-adapter.json.sig`; the app reads them from `releases/latest/download/`.
  - *Signing:* ECDSA P-256 with SHA-256 (Android, the JVM and openssl all support it; Ed25519
    on Android 13 is not certain). The key is separate from the APK key; its private half is
    the GitHub secret `ADAPTER_SIGNING_KEY`, its public half is in `AdapterRelease.kt`. CI
    checks each signature against that public key before publishing.
  - *Accepted only if:* the signature is valid, the protocol is the app's (`ADAPTER_PROTOCOL`,
    raised whenever content.js needs a matching app change), the version is newer than the
    built-in adapter and not older than the stored download, and the script matches its SHA-256.
    Checked again at every start.
  - *Consent:* off by default; switching it on in Settings asks first, explaining that the code
    comes from GitHub and is not checked by F-Droid or the app store (F-Droid and IzzyOnDroid
    policy). One build for everyone.
  - *When:* at most once a day, after a feed refresh, or with "Check now".
  - *Fallback:* when videos do not start twice in a row under a downloaded adapter (the page had
    to be shown, or its data was not understood), that version is never used again and the
    built-in adapter takes over from the next video.
- **2026-12-03 — The highest version is marked as the latest release.** The runs for 0.19.1
  and 0.20.0 ran side by side, and GitHub marked 0.19.1, created last, as "latest". The app's
  adapter updates and Obtainium read the latest release, so they would have seen 0.19.1. CI now
  marks the highest version tag as latest after every release.
- **2026-12-03 — No drawing in the background (issue #7).** Android killed Gecko's GPU process
  once for using too much CPU in the background (90 s in 5 min; owner's log). The page stayed on
  the video view, so Gecko kept decoding and drawing a video nobody saw. Now the page is taken
  off the view when the app leaves the screen and put back when it returns; the page stays
  active, so playback goes on (picture-in-picture counts as visible and is not affected).
  Every minute in the background the log shows the CPU time of the app's processes ("background
  cpu, last 60 s, video not drawn: gpu … s, main … s"; Gecko's isolated page processes cannot be
  read). A switch in Diagnostics brings back the old behaviour, to compare on the device.
- **2026-12-03 — 24/7 streams and live streams in the player.**
  - *Feed:* a stream that started long ago (Lofi Girl's radios run for years) is not among a
    channel's newest uploads in its RSS feed, so it never reached "Live now". The channel's
    Live tab (`/channel/…/streams`) lists the streams on air first, marked live: it is read
    every 2 h for channels known to stream and every 3 days for the others (to find new 24/7
    channels), for at most 6 channels per refresh, none after a bot check. Streams it shows on
    air go to "Live now"; a channel's stream that it no longer shows has ended, and one that the
    RSS feed never dated leaves the feed. While the tab is read, live streams need no look at
    their own page. Trimming a channel's feed now keeps live and upcoming streams (an undated
    24/7 stream was the first to be dropped).
  - *Player:* a stream on air has no length and no place to come back to. No resume position is
    saved or used for it (an old one is deleted; a start time from a shared link is kept). The
    controls show a "LIVE" mark instead of the time and seek bar: neon at the live edge, grey
    behind it, and then a tap goes back to the live edge (YouTube's own `seekToLiveHead`; the
    adapter reports `isAtLiveHead` with the time). The media notification shows no length.
  - The adapter changes add a field and a command; an older app or adapter ignores them, so the
    adapter protocol stays 1.
  - Smoke test: Lofi Girl's Live tab must show a stream on air.
- **2026-12-03 — Search results without a channel name (smoke test, now and then).** YouTube
  sometimes answers a search with all results in the newer list format, in which the first
  row holds the channel's picture with the name inside it, then views and age, and a
  description snippet follows as a row of its own. The parser took the channel from plain text
  in the first row and views and age from the last row, so it found no channel and took the
  snippet for the views. Caught in the build container (one of six searches); the result is
  now a test fixture (`search-lockup.json`). The parser reads the name from the avatar stack,
  views and age from the same row, and skips snippet rows; the earlier layouts are unchanged.
- **2026-12-03 — Streams tab and counts in the feed (owner's request).**
  - *Streams tab:* "Live now" (on air, newest start first) and "Upcoming" (soonest first) share
    one tab next to Videos and Shorts, replacing the Upcoming tab and the "Live now" group on
    top of the Videos feed (owner: collapsible group or its own tab; a tab, as with Upcoming
    before). The chip counts both ("Streams (3)") and has a neon dot while something is on
    air. The switch is now "Show streams tab" (default on; the earlier "Show upcoming streams"
    choice carries over). With it off, streams on air are not shown in the feed at all.
  - *Views:* the RSS feeds (channel feed and the UULF/UUSH lists) carry each entry's view count
    (`media:statistics`); it is stored with the video and shown in feed rows as "4.9M views ·
    2 days ago", short and in the device's language (`CompactDecimalFormat`). Videos that no
    feed lists any more keep their last count; videos only known from elsewhere show none.
  - *Viewers:* the channel's Live tab gives each stream on air YouTube's own viewer wording
    ("11K watching", page language); it is stored when the tab is read (every 2 h for streaming
    channels) and shown in place of the date. It is cleared once a stream is no longer live.
  - Schema 4 adds `videos.view_count` and `videos.live_viewers` (auto-migration, tested from
    schema 3). Smoke test: RSS entries have views, Lofi Girl's streams have viewer text.
  - *Numbers follow the text language (owner: "4,9M views" in English).* Android formats
    numbers for the device's locale, region included: English texts with a German region gave
    a decimal comma. View counts, speeds and the player's view count now use the language the
    app's texts are in (`text_language` in each strings file), without the region.
  - *Fixed: streams gone after subscribing again (owner's test).* Unsubscribing takes a
    channel's streams out of the feed, but the time its Live tab was last read stayed, so the
    tab was not read again for up to 2 h, and streams that started long ago (Lofi Girl's)
    came back only then. Subscribing now makes the Live tab due at once.
- **2026-12-03 — Channel tabs, viewer order, refreshes that finish in the background.**
  - *Channel pages* have the feed's tabs (owner's request): Videos, Shorts and Streams, each
    YouTube's own tab of the channel (`/videos`, `/shorts`, `/streams`), loaded when first
    shown, with "load more". Shorts and Streams follow the feed's switches. The Streams tab
    shows the streams on air under "Live now" and then the others as YouTube lists them
    (scheduled, then past). YouTube answers a tab a channel does not have with its Home tab;
    such a page now gives no items (the feed's Live tab check read the Home tab's videos
    before, harmlessly, as none were live). Shorts come in their own item shape
    (`shortsLockupViewModel`: title and "272K views" only).
  - *Most viewers first* (owner: sortable, and the default) for streams on air in the feed and
    on channel pages; "Newest" is the other choice, one setting for both. Lofi Girl alone had
    22 streams on air.
  - *Viewer counts* come only as text in the page language, often rounded ("8.3K watching",
    "8.253 aktive Zuschauer", "8,2 k spectateurs", "1.8万 人が視聴中"). `ViewerCount` reads the
    number back (short-number words of the common languages, CJK units); it is shown in the
    app's own short form like views ("8.3K watching", owner: same as the feed) and used for
    the order. Text without a readable number is shown as YouTube wrote it and sorts last.
  - *Refreshes started in the app* (pull to refresh, opening the feed, after an import or
    switching Shorts on) run as WorkManager jobs (owner: minimising the app must not stop a
    refresh half way). Android keeps the app running for a job, without the notification a
    foreground service would need: an expedited job on Android 12 and later, a normal one
    once the app's share of those is used up. A job stopped anyway is run again later.
    Before, the refresh ran in the app's own coroutine scope, and Android freezes the
    processes of apps in the background that run no job, service or playback.
- **2026-12-03 — Live marker on channel tabs, both sort directions (owner's notes on 0.22).**
  - A channel's Streams tab has the neon dot while the channel is on air, as the feed's has.
    The channel header says so on every tab (`decoratedAvatarViewModel.liveData`, YouTube's
    "LIVE" ring around the picture), so no extra request is needed; a loaded Streams tab with
    streams on air counts too.
  - Streams on air can be ordered four ways: most or fewest viewers, newest or oldest
    (owner: reversible). One setting for the feed and channel pages, most viewers first by
    default; the 0.22.0 choice carries over. Unreadable viewer counts go last both ways.
- **2026-12-03 — Vertical videos are full screen upright (owner's request).** The page
  reports the video's picture size (the `resize` event of the video element, now also sent
  once when the element is found already sized); a video taller than wide is "vertical". The
  full-screen machine takes the shape as an input: a vertical video's full screen is upright
  and only the button switches it (holding the phone sideways does nothing, as in YouTube's
  app); when the next video has the other shape, full screen stays and turns with it, and a
  horizontal one that follows outside full screen goes by how the phone is held. The shape is
  kept between videos until the next one's size is known, so a queue of Shorts does not turn
  the screen sideways in between. Picture-in-picture uses 9:16 for vertical videos. The
  adapter only sends an existing message once more, so the adapter protocol stays 1.
- **2026-12-03 — Comments (issue #3, planned for 1.1 in the brainstorm).**
  - *Where:* a "Comments" row on the video page below the description and chapters, with
    YouTube's short count. A tap shows the comments in place of the video page, below the
    player; Back or the close button return to the page. Queue and related videos stay where
    they were. Videos with comments turned off say so in the row; live streams (chat, no
    comments) have no row.
  - *When loaded:* only when opened, so a video played in the background or in the queue makes
    no extra request. A new video starts a new list.
  - *Where from:* the adapter reads the comment section's tokens (top and newest) and the web
    client's data (name, version, region, visitor ID) from the playing page, so nothing extra
    is loaded for it. The comments, their next parts and replies come from the web client's own
    request (`/youtubei/v1/next`, no cookies), like "load more" in search (decision 2026-11-26).
    The request asks for the app's text language, so times ("6 years ago") and counts read like
    the rest of the app.
  - *Shown:* avatar, author (the video's channel highlighted), verified mark, time, text with
    tappable links, likes, the creator's heart, pinned; long comments open on a tap. Replies are
    collapsed under their comment, open on tap, with "Show more replies". Sort by top or newest.
    Read-only: no sign-in, so no writing, liking or replying.
  - *Links in comments:* a time stamp seeks in the playing video, a link to another video plays
    it, a channel mention opens the channel, a web link opens in the browser at its target
    (YouTube's redirect link is unwrapped, so YouTube does not see the tap).
  - *Both shapes:* comments in the current shape (`commentViewModel` with its content in the
    answer's entity list) and the older `commentRenderer` are read. The nightly smoke test
    loads the comments, a next part and replies of a stable video.
- **2026-12-03 — Fixed: audio only, no picture, on the first start after an update (owner's
  log).** Right after the start, the log shows the screen reported as stopped and never as
  started again while the app was in use: five videos played as if in the background (lowest
  quality, page not drawn, issue #7's rule) until the owner left the app and came back. The
  screen set one "in the background" flag on its start and stop, so a stop arriving after
  another start (an older screen stopping after a newer one started) won. Whether the app is
  in sight is now counted over all its screens (`ScreenVisibility`, from the application's
  activity callbacks); each screen's start and stop is logged with its task, to confirm the
  cause if it happens again.
- **2026-12-03 — Background quality only after 30 s away (issue #9).** The owner hears a short
  drop-out when the app goes to the background and when it comes back. The likeliest cause is
  the quality switch at both moments (the lowest step in the background, brainstorm Q9): a
  switch requested through YouTube's player throws away what is buffered, and sound and
  picture wait for the new stream. Now the video drops to the lowest step only after 30 s in
  the background, so a short trip to another app switches nothing, there or back. A video
  that starts in the background starts at the lowest step (its first switch happens at the
  start anyway). Coming back after a longer time still switches back up once. The log now
  shows every stall of the player with its length ("video stalled 1.2 s at 300.5 s"), so the
  owner's log tells whether the remaining drop-outs come from the quality switch or from
  something else (the view being taken off the screen, audio focus).
- **2026-12-03 — Double-tap seeking adds up (owner's request, as in YouTube's web player).** A
  double tap on the left or right half starts a seek of 10 s; each further quick tap adds
  10 s in its own direction (six taps on the left: 50 s back). The sum shows on that side
  ("−50 s") and is skipped 0.7 s after the last tap, in one seek. A single tap still shows or
  hides the controls.
- **2026-12-04 — Seeks fade the sound; a bigger mark for seek taps (owner's requests).**
  - *Fade:* every seek made a slight tick, the sound being cut off mid-wave. The adapter now
    lowers the video element's volume to almost nothing over 70 ms before the jump and raises
    it again over 100 ms once sound comes back (first 40/60 ms; the owner still heard a slight
    tick) (at once if the new spot is buffered, else when
    the player plays again). The volume to return to is kept while a fade runs, so quick seeks
    in a row cannot lower it step by step, and it is put back after 3 s whatever happens.
    Paused or muted videos are seeked without a fade. Not quite 0, as YouTube's player may take
    a 0 for "muted". Only the video's own sound is faded (the element's volume inside the
    page); Android's media volume and other apps are not touched.
  - *Back from picture-in-picture:* the video was once found shifted down, the top of the player
    black, until the phone was turned. The page is now put back at its top left 0.3 s and 1.5 s
    after picture-in-picture ends, as already done when the app comes back from the background;
    the log says whether it was off.
  - *Seek taps:* the third of the video on the tapped side lights up as an arc with arrows and
    the sum ("−50 s"), and pulses at every counted tap, instead of the small label.
- **2026-12-04 — YouTube links of every kind; one input for search and links (owner: links
  still open in NewPipe; "one input for all of the stuff").**
  - *Links:* Veneer has listed itself for youtube.com, m., music. and youtu.be addresses since
    the start, but cannot own them (no verified App Link for someone else's domain), so
    Android sends them to Veneer only after the user allows it under "Open by default" →
    "Add link". Settings → Links shows how many of the addresses are allowed and opens that
    system page. An address another app already opens must be released there first.
  - *What opens:* a video plays (a video inside a playlist link plays that video), a playlist
    (`/playlist?list=…`) opens its page, a channel (`/channel/…`, `/@handle`, `/c/…`,
    `/user/…`) opens the channel. Shared text works the same way.
  - *YouTube playlists:* a new page with the playlist's picture, title, owner (tap: channel),
    count and description, its videos in parts of 100 as you scroll, "Play all" and "Shuffle"
    (they load the rest first, up to 1,000 videos), and a bookmark that keeps it under "Saved
    from YouTube" in the Playlists tab. Only the name, owner, count and picture are kept; the
    videos are read from YouTube each time. Bookmarks imported from NewPipe show there too.
    A playlist page can end with a second "load more" token for other sections; the one right
    after the videos is used.
  - *Search:* the search field also takes a pasted address (with or without `https://`). A
    video shows as the only result, with title and channel from YouTube's oEmbed answer (the
    video's address alone if that fails); a channel or playlist opens its page. Only real
    addresses count: an ID or "@name" typed on its own stays a search. Addresses are not kept
    in the search history. The subscriptions page keeps its own field until the owner decides
    whether it should go.
- **2026-12-04 — Only video, playlist and channel addresses open in Veneer; no link field on
  the subscriptions page (owner: youtube.com itself opened Veneer, which said it was no
  video; "remove the redundant link field").** Veneer used to take every address on YouTube's
  hosts, so with links allowed, YouTube's home page could not be opened in the browser. The
  link filter now lists only the paths Veneer opens: `/watch`, `/shorts/`, `/live/`,
  `/embed/`, `/v/`, `/playlist`, `/channel/`, `/c/`, `/user/` and `/@…`, plus every
  youtu.be address but its bare host. Everything else on YouTube stays with the browser.
  The subscriptions page lost its link field: the search takes links now, and a channel is
  subscribed from its page or from the player.
- **2026-12-04 — Going on after an interruption goes back 2 s (issue #21, owner's request).**
  When something outside the app pauses the video, the next play goes on 2 s earlier, so the
  word or sound that was cut off is heard again. Interruptions are: another app taking the
  sound for a moment and giving it back (a call, a notification, voice typing, navigation;
  playback goes on by itself), another app taking it for good, and headphones unplugged (the
  user presses play). The user's own pause, a seek, or another video cancel it; a live
  stream at its live edge is not rewound. The seek is made while still paused, so it needs
  no fade. If the page had to be reloaded in the meantime, it is reloaded 2 s earlier. Not
  done after the user's own pause, as asked; a rewind that grows with the length of the
  pause (as some podcast players do) can follow if wanted. The log says "going on after an
  interruption: back 2.0s".
- **2026-12-05 — Store screenshots are drawn from the app's own screens with made-up sample
  data (owner: "start with the screenshots").** `app/src/screenshotTest` renders the real
  Compose screens on the JVM with Robolectric (Android's own graphics code) and Roborazzi,
  and writes them to `fastlane/metadata/android/en-US/images/phoneScreenshots/`, where
  F-Droid looks for them. Shots: feed with the mini player, player with details and queue,
  subscriptions, playlists, and the feed in the light theme. Everything shown is invented:
  eight channels, their videos, history, playlists; thumbnails and avatars are coloured
  shapes drawn by the test (Coil's preview handler), so no YouTube content, logo or face is
  in the store listing and nothing is fetched. The video picture in the player is such a
  thumbnail (in inspection mode the player shows the thumbnail instead of GeckoView).
  Regenerate with `./gradlew :app:testDebugUnitTest --tests '*Screenshots*'
  -Pveneer.screenshots=true`. The test tools and that source folder are only added with the
  property, so normal builds, CI and F-Droid builds never download them. For the same
  reason, Robolectric's Android jars (hundreds of MB, which Maven Central answers with
  HTTP 429 after a few downloads) come from Google's official copy of Maven Central
  (`maven-central.storage-download.googleapis.com`, same files), only in screenshot runs
  and only for `org.robolectric` (owner's OK). Small changes in the app for this:
  `GeckoHost` can be made without starting Gecko, and `PlayerController` has a test-only
  way to set its state. The settings page is not shown yet: it needs the real app object.
- **2026-12-05 — The wanted audio track is chosen before the video starts (issue #50; owner:
  the video restarted at every start to switch to the original audio).** YouTube's player
  remembers a chosen audio track in the page's localStorage (`yt-player-user-settings`, item
  484 when signed out, 483 signed in) and reads it before it starts loading media; every
  Veneer page is a fresh private session, so that memory was always empty and YouTube's
  default (often an automatic dub) played first. The adapter now catches the page's player
  data as it is assigned (a setter on `ytInitialPlayerResponse`), picks the track with the
  same rules as before (original, then the preferred language) and writes it there, before
  the player exists. The page can assign that data more than once, the first time without
  formats (first test build: nothing was preselected), so only an assignment that lists
  audio tracks decides; the log records how many tracks each assignment had. There is no cookie or URL parameter for this (read in YouTube's player
  code, base.js 05692067; the same approach as the open-source extensions ytAudioSelector and
  youtube-original-audio). The check after playback starts stays as the safety net, and its
  switch now passes YouTube's second argument (`setAudioTrack(track, true)`), which changes
  the track at the current position instead of reloading. The log shows `audio` with
  `phase: "preselect"` (target, YouTube's default, the tracks), then "playing wanted track"
  without a "switching" line when it worked. The stored choice lives only in the private
  session and is cleared with it.
- **2026-12-05 — Review screenshots of every screen, English and German (owner: so the UI can
  be looked at and improved, in each language).** `ReviewScreenshots` renders 27 screens per
  language into `app/build/review-screenshots/<en|de>/`:
  - feed with mini player, light feed, Streams, the feed and video menus;
  - player, scrolled, light, comments, full screen;
  - subscriptions, history, playlists, a playlist, the new-playlist and add-to-playlist dialogs;
  - a YouTube playlist, a channel, search and results;
  - settings (four parts, plus light);
  - the first start.

  Search, channel, YouTube playlist and comments are answered from the parser tests' saved
  pages, so they show real YouTube content and stay out of the store listing; everything
  else is the invented sample data. Run with `--tests '*Review*' -Pveneer.screenshots=true`.
  Each shot waits for the database, which runs on its own threads. Settings now gets the
  adapter updates passed in instead of reading them from the app object, which is what kept
  it out of the screenshots. The first review by four reviewer agents (design, UX,
  language, accessibility) became issues #51–#67.
- **2026-12-05 — Play opens the player again (issue #40, found in the code audit).** The sheet
  was meant to open whenever a new video starts from Play or a shared link, but the trigger
  watched the player state through `snapshotFlow`, which only sees Compose state, so it fired
  once at start and never again: with the mini bar showing, Play kept the player collapsed.
  The player state now counts "play now" requests (`playRequests`), and the screen opens the
  sheet on each new count. Adding to the queue, Play next, skipping and removing do not open
  it. `PlayerSheetTest` (with the screenshots) checks both and fails on the old trigger.
- **2026-12-05 — Screenshots and screen tests in CI (owner: "definitely like it, but not if the
  cost is too high").** Measured on a 4-core machine like GitHub's: the screen behaviour test
  takes 20 s, all 59 pictures about 2 minutes, plus the test sources compiled again and
  Robolectric's Android jar (~240 MB) fetched from Google's Maven mirror. So:
  - every CI run adds the screen behaviour tests (screenshotTest classes ending in `Test`,
    such as `PlayerSheetTest`), about one minute;
  - `screenshots.yml` draws every screen (store pictures and both review languages) every
    night and on pull requests that touch the UI, strings or the screenshot code, in
    parallel to CI, and keeps them as the run's artifact `screenshots` for 14 days; a failed
    nightly run opens an issue labelled `screenshots`;
  - pictures are not compared against saved ones: the clock in the status bar and relative
    dates differ from run to run, and changing the look is often the point of a change.
  CI's clean-up of older test builds now deletes only APKs, so a pull request's screenshots
  stay. No version bump: the app does not change.
- **2026-12-05 — Screenshots on the repository's front page (owner's request; part of #30).**
  The README shows four store pictures (feed with mini player, player, subscriptions,
  playlists) right under the introduction, with a note that the content is made up. The
  first CI screenshot run showed that the player pictures had lost their controls since
  every screen waits for the database (#69): that wait lets the controls' three seconds run
  out. `revealControls()` taps the video before those pictures are taken.
- **2026-12-05 — Every screenshot is also checked automatically (issue #73; owner: "who
  would notice issues if they are not checked?").** Before each picture, `LayoutChecks`
  walks the screen's semantics (the screen plus any open menu or dialog) and reports:
  - app text cut off: shortened with "…", lines left out, or cut or hidden at the side (by
    the screen or a row too narrow for it). Only text that matches one of the app's own
    strings counts, since YouTube titles are shortened on purpose; cut at the top or bottom
    is normal in scrolling lists and ignored;
  - a word split at a line end without a hyphen;
  - a touch target under 48 × 48 dp (Compose's enlarged touch area counts, which is why the
    small-looking player buttons pass);
  - something clickable with no text or label for TalkBack.

  Findings go to `layout-findings.txt` next to the pictures and into the run's summary. One
  not listed in `KnownLayoutFindings.kt` (pattern and issue number) fails the test, so the
  nightly run opens its issue and a UI pull request shows a red Screenshots check. First run:
  the tab row (#51) and "Warteschl/ange" (#52), both listed; nothing else. Text-size and
  overflow numbers from Robolectric needed care: text laid out without a width limit
  reports line positions near 2^30, too coarse to compare, so only width-limited text is
  measured.
- **2026-12-05 — The nightly screenshots also go to the branch `screenshots` (owner chose this
  over allowing all of Azure's file storage).** GitHub keeps artifacts on storage hosts that
  change from run to run, which a session's exact-host network list cannot follow. Nightly
  and manual runs of `screenshots.yml` now replace the branch `screenshots` with a single
  commit: the pictures (en, de, store), `layout-findings.txt`, and a README that shows each
  screen in both languages side by side, so they can also be looked at on GitHub. Old
  pictures do not pile up, since the branch never keeps more than one commit. The job's
  token therefore has `contents: write`.
- **2026-12-05 — Queue header fits on one line (issue #52).** The two text buttons were measured
  first and left the title about 45dp, so German showed "Warteschl/ange". The clear button now
  says only "Clear" / "Leeren" (the header already names the queue); TalkBack still hears
  "Clear queue" / "Warteschlange leeren". The title stays on one line and would end in "…"
  rather than wrap, which the layout checks report. #52 is off the known-findings list, so a
  split word there fails the screenshot run again.
- **2026-12-05 — Dates in the app's text language, written for mid-line (issue #53, with
  point 3 of #60).** Lists used Android's `DateUtils`, which writes the sentence-start form
  ("184.000 Aufrufe · Vor 2 Stunden", "Gesehen Vor 0 Minuten") in the device's language,
  while numbers follow the app's text language (2026-12-02). Now `relativeAge` uses ICU's
  `RelativeDateTimeFormatter` in the text language, mid-sentence capitalisation and the
  short style, with YouTube's steps (minutes, hours, days, weeks, months, years) and "just
  now" / "gerade eben" under a minute; a time in the future reads "in 2 hr.". The short
  style is what keeps "268.000 Aufrufe · vor 20 Std." on one line in German, which has no
  short form for thousands; with the long style the view count got cut instead (checked in
  the review screenshots). Stream start times and the video page's date also use the text
  language. Under each video, the part after the last " · " (the date) is never cut; the
  view count before it shrinks first. View counts from YouTube's own text in search,
  channel and playlist rows are parsed and written like the feed's ("8.7M views",
  "8,7 Mio. Aufrufe").
- **2026-12-05 — UI changes are checked with screenshots (owner's rule).** Before a change to
  a screen starts, the open design, translation and cleanup issues for that screen are
  looked at: they are fixed first or together, or the dependency is noted, so two changes
  don't fight. Every new state or feature gets its own review screenshot, drawn in English
  and German; they are looked at for correctness and for how they read and feel, and the
  layout checks must pass. Before and after pictures go to the owner with the test build.
- **2026-12-05 — Nothing says "empty" before the data is there (issue #54).** The playlist
  page, the playlist list, Subscriptions and the feed's Streams tab started from an empty
  list, so for a moment they said "0 videos", "empty" or "No subscriptions yet" for lists
  that had content. They now start from "not loaded" and say nothing until the database
  answers, as History and the feed already did. While the first refresh runs on an empty
  feed (just after subscribing or an import), the feed says "Loading the newest videos from
  n channels…" instead of "No videos yet. Pull down to refresh.". "n channels could not be
  refreshed" has a "Show" button that opens Subscriptions, where those channels are marked.
  The look of the empty states themselves is #57.
- **2026-12-05 — Without a network the player waits (issue #81).** In airplane mode the
  player used to show the YouTube page (the browser's "no connection" page) after 15 s, and
  the same timeout counted as "the downloaded adapter does not work": two offline tries in a
  row dropped a working adapter update for good. Now a video asked for without a network,
  or still not playing at the timeout while the network is gone, puts the player in an
  Offline state: "No connection. The video starts when you're back online." with Try again,
  and only "Offline" in the mini player. It loads by itself when the network comes back,
  and the adapter is not blamed. "A network" means one with Internet capability, not a
  validated one: where Android's own connection check is blocked, YouTube may still work,
  and the player must not refuse to try.
- **2026-12-05 — Settings: order, calmer colours, switches (issues #55, #61, with #41, #47
  point 4 and #62 point 1).**
  - **Order:** Appearance, Playback, Feed, History and privacy, Your data, Links, Search,
    Updates, About. Import, the first thing a newcomer from NewPipe needs, moves up from near
    the bottom into "Your data" / "Deine Daten", where the export (#28) will go too.
  - **Colours:** section titles use a quieter green (dark `#8FCF84`; light keeps `#0D7A00`).
    Current values (None, Off, Auto) are grey like the hints, not neon. The neon stays for
    the switches, as the brand rule says (2026-11-23: neon used sparingly).
  - **Switches:** a 16dp gap keeps long German labels off the switch. The whole row is
    `toggleable` with the switch role, so TalkBack says "on/off". The feed menu's switches
    say it too. Show Shorts uses the shared row.
  - **Adapter updates:** "Last checked …" shows the result in the app's language ("aktuell",
    "Prüfung fehlgeschlagen") instead of the log's English. The check returns a typed result
    and the log keeps the English line.
  - Wording (#65) and the light theme's switch contrast (#64) stay with their issues.
- **2026-12-05 — The app keeps the screen on, not Gecko (issue #85).** Gecko held a system
  screen wake lock (`SCREEN_BRIGHT_WAKE_LOCK`) while a video played in a document it thought
  visible. The page stays active in the background for background playback, so the screen
  stayed on with the app out of sight (owner's report). Gecko's `media.video-wakelock` is now
  off, and `PlayerView` sets the window's keep-screen-on flag while the player state is
  Playing: on in the full player, the mini player and picture-in-picture, off when paused,
  and dropped by Android when the app leaves the screen.
- **2026-12-06 — The queue on the player page (issue #56).**
  - **Rows:** queue rows look like the other video lists: a small thumbnail with the
    length, the title in the shared list-title style, and the channel; "Now playing" on the
    current one.
  - **Reordering:** a drag handle reorders the queue (`ListReorder`, built on `DragOrder`,
    with scrolling near the edges). TalkBack gets "Move up" and "Move down".
  - **Length:** the page shows the playing video and the next 3, then "Show all (n)"
    (owner's choice). After "Play all" on a big playlist, Related videos had been hundreds of
    rows down.
  - The playlist page keeps its own copy of the drag code for now; merging the two belongs to
    #47.
- **2026-12-06 — Shuffle and repeat; the queue header pins (issue #77, owner's notes on #56).**
  Shuffle is a mode of the queue: on, what comes after the playing video plays in random
  order; off brings back the order the videos were added in (the queue keeps that order
  through every add, remove and edit; dragging changes only the playing order). A playlist's
  "Play all" plays in order with shuffle off and its "Shuffle" starts at a random video with
  shuffle on, so the shuffle mode itself is not remembered: the buttons say what is wanted.
  Repeat (off / whole queue / this video) is remembered across starts. "This video" starts it
  again on the same page (the adapter's play() restarts an ended video); "whole queue" goes
  from the last video to the first, also with Next. Both modes are in the notification and on
  the lock screen (Media3 buttons for its own shuffle and repeat commands); the playlist Media3
  sees is already in playing order, and SimpleBasePlayer's timeline ignores the shuffle flag.
  The queue header is now "Queue", shuffle, repeat, show all / less, and ⋮ with "Save as
  playlist" and "Clear queue": the two text buttons left no room, and Clear is no longer one
  tap away (#59 still decides between undo and a confirmation). On-states are green on a soft
  patch, as the theme's primary colour is plain ink. Showing the whole queue, the header pins
  under the video, so "Show less" is in reach in a queue of 1,000 (owner); "Related" pins
  after it, so the queue header does not stay over Related. "Show less" from deep in the list
  goes back to the queue. The player page's list now starts below the video instead of behind
  it, so dragging a row scrolls the list near the visible top (owner: it scrolled only with
  the finger behind the video). A dragged row now stays inside the list when the finger goes
  on past its edge: the list scrolls on and only lifting the finger drops it (owner's test:
  the row was lost just past the video's edge). Two causes: a row dragged out of sight is
  dropped by the LazyColumn, which ends the drag; and when the dragged row is the first one
  shown, the LazyColumn keeps that row in place as the order changes, so the list jumped
  with it. The row is held at the edge, and on each change of order the list keeps its
  position by index (`requestScrollToItem`). QueueDragTest drags from deep in a long queue
  far up over the video and holds; it fails without either part.
- **2026-12-06 — Faster drag scrolling; no full screen while dragging (issue #91).** Auto-scroll
  during a queue drag was one speed (about 14 px per frame): precise, but a queue of 1,000
  took forever (owner). Now, as in Android's own list drag (ItemTouchHelper), the speed
  grows with how deep the finger is in the edge zone, from half the old speed at its inner
  end to the old speed at the list's edge and up to 4× past it (at the top, onto the video),
  and with how long it stays there: unchanged for 0.8 s, then up to 20× over the next 4 s.
  At the bottom the zone ends at the screen's edge, so there the time does most of it.
  Moving out of the zone starts again slowly. A row not yet laid out while scrolling fast
  counts as high as the dragged one (queue rows are alike), so the dragged row cannot stop
  behind it and be lost. "Move to top / bottom" actions were offered and left for later
  (owner). Turning the phone during a drag no longer goes full screen and ends it: the
  screen-mode machine notes how the phone is held and, when the finger lifts, takes that
  position as if the phone had just been turned.
  Owner's test: past the start of the queue (dragging up over the video until the list
  stopped), the row and the finger drifted apart and stayed apart. What the finger moves
  beyond the first or last entry is now kept like what it moves beyond the list's edge: the
  row waits until the finger is back on it.
- **2026-12-06 — Hidden videos are a feed matter only; the channel sample page fixed.** Owner's
  question: videos hidden from the feed seemed missing from their channel's page. They are
  not filtered there: the channel page shows what YouTube sends, and only the feed's queries
  read the hidden list. HiddenVideosTest hides every video of the sample channel and checks
  the channel page still lists them. Writing it showed the sample channel page itself was
  empty: its Videos tab had lost its link when the page was trimmed, and since 2026-12-03 the
  parser checks that link (YouTube answers a missing tab with the Home tab), so review
  screenshot 18 showed "Nothing here." for days. The link is back, and a parser test now
  reads the page by tab, as the app does.
- **2026-12-06 — Channel pages show hidden videos dimmed, with the feed's swipes (issue #93).**
  Owner's idea: hiding stays a feed matter, but the channel page now shows it. A video hidden
  from the feed keeps its place there, dimmed like in the feed with "Show hidden videos" on,
  and its menu offers "Show in feed again". The feed's swipes work on channel rows too (left:
  hide or show again; right: watched or unwatched); the swipe row moved out of the feed into
  its own file. The hidden list stores only the video's ID, so videos the app has never stored
  (channels without a subscription) can be hidden as well. Review screenshots 38 to 40.
- **2026-12-07 — Descriptions: tappable links, selectable text (issue #95).** Owner: a video
  linked in a description could not be tapped, and nothing could be copied. Web addresses in
  video, channel and playlist descriptions are now links, in the app's green (the theme's
  primary is almost the text colour). YouTube video addresses play in Veneer, channel
  (`/channel/UC…`) and playlist addresses open their pages, `@handle` and other addresses open
  in the browser (a handle needs a lookup first). In a video's own description, times such as
  "12:34" seek. A long press selects text with Android's copy menu; a tap on the cut text
  still expands it, "Show less" shortens it. Links in the hidden part of cut text are left
  out: Compose still placed a tappable spot for them, and a long press opened a hidden channel
  link. Hashtags stay plain text for now. The layout check's "clickable without a label" for
  links inside a text is listed under #63 (screen reader).
- **2026-12-07 — The chosen quality is set before YouTube picks its first stream (issue #90).**
  Owner's report: a resumed video "restarted" right after it began. The log showed YouTube
  starting at 1080p and the app asking for the chosen 720p three seconds later; the switch
  flushes the buffer. Same idea as the audio preselect (#50): the app puts the quality it would
  ask for (choice, mobile-data cap, background step) in the page's fragment
  (`quality:hd720`). The adapter writes it to YouTube's quality memory in localStorage
  ("yt-player-quality") before the player is built, and asks for it through
  setPlaybackQualityRange as soon as the player API exists. The request once the video plays
  stays as the check; if YouTube already plays the preset quality it is not asked again. The
  diagnostics log has each step (preset-storage, preset-api, the first quality report with
  the video size). YouTube cannot be loaded from the build machines, so this is checked on
  the device. Owner's test of 0.34.1-local.1 at 480p: every start was 854×480 from the first
  frame, the check found YouTube already there, no switch.
- **2026-12-07 — The quality label follows YouTube's own changes.** Owner: after switching
  from 480p back to Auto, the button still said "480p AUTO" while full HD played. The label
  shows what YouTube plays, but it was read only once, 2.5 s after a change, and YouTube's
  Auto climbs slowly (it plays out what it has loaded first). The adapter now reports the
  playing quality again after every change of the video's size.
- **2026-12-08 — Video quality: two maximums and an Auto switch (owner's design).** Before,
  one setting was "Auto or a quality", with a limit for mobile data on top. Now there are two
  highest qualities, one for mobile data and one for all other networks, and a switch "Auto".
  Auto off: the highest quality of the network in use is played as a fixed quality and a
  change switches at once, as before. Auto on: YouTube chooses by itself up to it
  (`setPlaybackQualityRange(lowest, highest)`), so it changes without a break. The player's
  menu has the Auto switch and sets the highest quality of the network in use. Old settings
  are taken over: "Auto" stays Auto with 2160p as the highest, a fixed quality stays fixed,
  and mobile data gets the lower of the old limit and the old choice. A highest quality above
  what a video offers means the highest it offers (the adapter looks it up).
  The rules are one state machine (`QualityState`, owner's request), which replaces the flags
  spread over the player: Foreground, Away (out of sight under 30 s: nothing changes),
  Background (Auto: 144p to 240p; fixed: 144p) and Returning (back with Auto: for up to 15 s
  the quality seen before leaving is the lower limit too, so YouTube goes up at once instead
  of first playing what it loaded in low quality; the owner asked for a faster way up). Making
  it explicit showed two faults, both fixed: a change of network (Wi-Fi to mobile data) was
  only noticed at the next other quality event, and a choice made while a video was still
  loading could be lost ("automatic" and "nothing sent yet" were the same value). Not yet
  known from a device: whether the lower limit on returning causes a short break, as a fixed
  switch does; the log shows every change of place and every request.
- **2026-12-08 — Coming back from the background switches at once, with a short break
  (owner's decision; issue #9 stays open as the record).** YouTube keeps about a minute of
  video loaded ahead. After the quality dropped in the background, there are two ways back.
  A fixed quality makes YouTube drop what it loaded: the sharp picture is there after 0.2 s,
  with one short break. A span ("720p to 1080p") is only a wish: no break, but the low
  quality plays out first; in the owner's test 1080p was on screen 114 s after coming back.
  The owner chose the first. So with Auto, the return asks for the quality seen before
  leaving as a fixed quality, and goes back to Auto's span once it is on screen (or after
  15 s). It only happens after the quality really dropped (about 90 s in the background).
- **2026-12-08 — The quality label shows what is on screen.** YouTube's own answer names what
  it is loading, up to a minute ahead of the picture: the label said 1080p over a blurry
  picture. The label and the state machine now go by the size of the picture.
- **2026-12-08 — Pause and play fade the sound (owner: a crackle after each notification).**
  The adapter fades the volume out over 70 ms before a pause and in over 100 ms after a
  start, as it already did around seeks. For every pause and play sent by the app.
- **2026-12-08 — Lowering the quality in the background is a setting (owner's request).**
  "Lower video quality in the background", on by default, in Settings under Playback. Off:
  the background asks for the same as the foreground. It is a flag of the quality state
  machine. Play and pause that come from the system's side (notification, lock screen,
  headset, car) are now in the log, to find out who resumes a video the owner paused (seen
  in the car after voice typing).
- **2026-12-08 — Notifications and pausing (owner: "notifications no longer pause").** No
  change was found in the code: it has paused for a sound that takes the audio focus (a
  call, voice typing, some messengers) since 2026-11-25 and never for a sound that only asks
  others to be quieter (most notification sounds; Android lowers the volume). One gap was
  found: if Android refused the focus request, nothing paused the video until the next
  start. The request is now repeated while the video plays, and every request and change is
  in the log, so the owner's next log tells which case it is.
  The owner's log then showed the case: the notification asked only for quiet
  (`AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK`), and Android's own lowering of the volume does not
  reach Gecko's sound, so it played over the video. Such a sound now pauses like the others
  and playback goes on, 2 s earlier, when it is over.
- **2026-12-09 — Empty states lead somewhere (issue #57).** One design for every empty list
  (`EmptyState`): centred, an icon, a sentence, and a filled button where there is a way
  forward. The empty feed and the empty subscription list offer "Search for channels" and
  "Import from NewPipe or Google Takeout" (the import was only at the bottom of Settings).
  With no playlist yet, "New playlist" is in the empty state instead of far away at the top
  right. The History tab says when nothing is recorded (watch history off, or incognito)
  and has the button to change that, also above a list that already has videos; its header
  row shows the number of videos, as the subscription list does. The icons are ones the app
  already had.
- **2026-12-09 — A video paused by hand stays paused after voice typing.** The owner's log
  from the car: the video was paused in the app, voice typing took the sound for a moment,
  and 0.1 to 3.9 s after it was over a "play" came in through the system controls and
  started the video, three times out of three. A car stereo or headset sends "pause" when
  such a moment begins and "play" when it ends, whether or not anything was playing. Now a
  play from outside the app is not followed while the interruption lasts and for 10 s after
  it, if the video was paused before it began. A video the interruption itself paused
  resumes as before. A tap in the app, on the notification or on the lock screen always
  works. The cost: pressing play on the car or headset within those 10 s does nothing; a
  second press later does. The log now names the sender of every play or pause from outside.
  It is a workaround, not a fix (the play comes from the car, the app only declines it), so
  it is a switch under Settings, Playback, on by default, with a note that says what it does.
  First test in the car: the play still got through, because a media key reaches the app as
  a broadcast to itself and so read as "from the app", which was let through as a finger.
  Now only the system's notification and lock screen count as a finger; the log also names
  each media key and its device. Second test: still through, because Media3 passes a media
  key on as if the notification had sent it. The key ("KEYCODE_MEDIA_PLAY from Virtual",
  about 4 s after the sound was back) is now taken out where it arrives, before that. The
  notification's own buttons do not come as keys and keep working.
- **2026-12-09 — Likes on the video page (issue #78; owner: likes only, no dislikes).** The
  line under the title reads "184,312 views · Dec 7, 2026 · 12,408 likes". The exact number
  comes from the page's own description of the video; where that is missing, from the like
  button (its spoken label, or its short "12K"). Nothing is shown when the uploader hides
  the count. The log says where the number was read, because the page could not be looked
  at from the build machine (YouTube asks it for a captcha): the owner's first log shows
  which source YouTube fills. Dislikes are left out: YouTube gives them only to the
  video's owner, and the one outside source estimates them. The comment count was already
  on the Comments row. Later the same day, at the owner's wish: an eye and a thumb stand
  for the words "views" and "likes" (the thumb as on a comment; the eye is Material's
  "visibility", Apache 2.0). A screen reader still hears the words.
- **2026-12-09 — A row above the home tabs (issue #51, owner's design from sketches).** The
  tabs shared one row with the search, the settings and the "Incognito" chip, so "Playlists"
  was out of sight in English and cut to "Play" in German. Now a row of its own holds the
  search as a field ("Search or paste a link", which opens the search page; with large fonts
  just "Search"), incognito as an icon with a small switch (grey when off, green on a tinted
  pill when on; always there, so it can be switched on from the home page too), and the
  settings. The tabs have the full width: each as wide as its word needs, plus an equal
  share of what is left, without Material's minimum width. Where they still do not fit (large
  fonts), the row scrolls and fades out at the edge. The row slides away when the list is
  moved up and comes back when it is moved down or the tab changes. Dragging a tab to
  reorder still works. Tabs at the bottom were considered and not chosen (they would stack
  with the mini player). The incognito icon is "incognito" from Material Design Icons
  (Pictogrammers, Apache 2.0). Added the same day at the owner's wish: the top of the feed fades
  out while there is something above it, after scrolling down and when a refresh put new
  videos above the one that was first (the list stays where it was). The fade comes in over
  0.6 s, not at once.
- **2026-12-09 — A second "play" while the video loads does not restart it.** Owner's log:
  after an app update the car sent "play" twice, 2.5 s apart. The first loaded the video at
  its place (1429 s); the second found no page yet, took that for a lost page and loaded it
  again at the position known then, which is 0 while loading. Now a play during loading
  does nothing: the video is on its way and plays by itself.
- **2026-12-10 — Player page polish (issue #58; owner chose from sketches).** The player has
  an arrow at its top left: down to the mini player, or out of full screen. The channel row
  shows the channel's picture (read from the watch page, `videoOwnerRenderer`) and a strong
  name, and stays one row ("A" of the sketches; a second row with labelled Share and Save
  buttons was "B"). The Subscribe button is as wide as the longer of its two words, so the
  icons next to it keep their place. The quality button reads "Auto · 720p" while YouTube
  chooses (not a gear icon). Full screen shows the title next to the arrow and the chapter
  after the time. The seek bar now stands above the time and the buttons (owner: the buttons
  above the bar felt unnatural). The comments row ends in a chevron pointing right. The whole
  mini bar can be dragged up, not only the small picture.
- **2026-12-10 — Gestures (issue #66; the owner chose all four, without the one-time swipe
  hint).** Holding a video row opens its menu, with a short vibration. A swipe on a feed row
  ticks and changes to a strong colour (neon for "watched", light for "hide") once it is past
  the third of the width where letting go carries it out. Back on another home tab goes to
  the start tab first; Back there leaves the app. Settings → Appearance has "Start tab and
  tab order" with drag handles as in a playlist (owner's choice over arrows), next to holding
  and dragging a tab. Incognito in the History menu
  was dropped: the switch in the top bar (#51) covers it.
- **2026-12-11 — Accessibility pass (issues #62, #63, #64).**
  - *Screen reader, player:* with touch exploration on, the controls do not hide; the video
    offers "show / hide controls" and ten seconds back and forth as actions; the seek bar is a
    slider that says the position as lengths and can be set; the page under the open player
    is not in the tree, and the video is read before the page below it. The browser view is
    hidden from the screen reader, except while YouTube's own page is shown (a consent form
    needs a touch).
  - *Screen reader, lists and labels:* a video row is one sentence (title, channel, facts,
    length as a length, watched or part watched, hidden) and offers its menu as actions, which
    also stand in for the swipes. Tabs offer "move left / right". Menus, chapters and the
    subtitle button say what is selected; speed and quality say what they are; "Previous /
    Next video" instead of the German "Zurück", which was also "back". Section titles are
    headings. A comment is one stop. The drag handles keep their label: the rows they sit in
    already offer "move up / down".
  - *Contrast:* the light theme's green for switches, radio buttons and the tab line is
    #138A00 (4.3:1; #22D30A was 1.9:1); switches that are off have a grey outline and knob;
    tabs that are not selected are grey; the third line of a row is full strength in light.
    A hidden video dims only its picture, greys the title and carries a "Hidden" label
    (the whole row at 45 % was down to 1.7:1). Text over the video has a soft dark edge and
    the lower shade is stronger.
  - *Sizes:* choice dialog rows are at least 48 dp. The player's controls follow the font
    size up to 1.3 times: their one row has no room for more. The mini bar drops the channel
    line above that size.
- **2026-12-12 — No theme reload of the first video.** The first video after an app start
  restarted three to four seconds in (owner's logs): the page loaded itself again with
  `&themeRefresh=1`. YouTube's start-up code does this when the visitor has no saved theme and
  the theme the page was drawn in differs from the browser's `prefers-color-scheme`
  (`SP() && isAppDarkTheme() !== Bd()` in its main script). Every play starts in a fresh
  private cookie store, so there was never a saved theme. Telling GeckoView to prefer light did
  not reach the page (second log). The adapter's background script now sets `PREF=f6=80000`
  (flag 174, "light theme"; flag 165, `f6=400`, is dark) in the private store and on the first
  request whenever no `PREF` is there, so the comparison never runs. The cookie is discarded
  with the private session, like the others.
- **2026-12-12 — One-tap destructive actions (issue #59).** Emptying the queue ("Clear queue"
  and the mini bar's close button) stays one tap, but for about ten seconds a bar at the bottom
  offers **Undo**: the queue comes back and its video continues where it was. Undo was chosen
  over a question because closing the player is usually meant; the offer ends when something
  else is played. Ending a subscription asks first everywhere: the "Subscribed" button in the
  player and on a channel's page now shows the same question as the Subscriptions list. In
  that list "Unsubscribe" moved from a button on every row into the row's ⋮ menu. Holding a
  row there starts selecting (owner: a menu on long-press "is a little bit weird"): taps add
  or remove channels, a column of checkboxes slides in before the pictures (owner's choice
  over a tick on the picture), a bar at the top counts them and offers "Select all" and "Unsubscribe",
  which asks once for all of them. Back or ✕ ends the selection.
- **2026-12-13 — The page under the player as one state machine (issue #109).** Comments,
  description, chapters and "show whole queue" each kept their own flag, and full screen,
  turning the phone or the mini bar took the page away for a while: a flag survived or not
  depending on where it happened to live (the comments stayed open, the description and the
  chapters closed, the page scrolled back to the top). Now `ui/PlayerPageMachine.kt` holds
  them in one state, kept outside the page, with one transition function and a test per
  event. Owner's decisions: full screen, turning the phone and the mini bar change nothing on
  the page (what was open is open again, scrolled where it was, in the comments too); another
  video closes the comments, the description and the chapters and starts at the top, while
  "show whole queue" stays; Back closes the comments first.
- **2026-12-13 — A related video goes into the queue (issue #112).** Tapping a video in
  Related used to replace the whole queue, so a tap by accident lost the video that was
  playing and the rest of the queue. Now the related video is inserted right after the
  playing one and plays; the video that was playing keeps the position it was left at, so
  **Previous** goes back to it and it continues there, and the old queue follows after the
  related video. The owner chose this over an undo bar (only helps right after the tap), a
  "recently played" list (one more section) and the Back gesture (Back keeps one meaning:
  collapse, leave full screen, go back through pages). Only Related works this way: "Play"
  from a list (feed, search, channel, history, playlist) still replaces the queue, because
  there the user starts something new on purpose. The queue grows with every related video
  watched; there is no limit for now, it is visible and can be cleared (with undo, #59).
  The queue on the player page shows the video before the playing one too (owner's test:
  with only the playing video and the next ones shown, nothing showed where the old video
  went).
- **2026-12-13 — The player takes the size of the visible area (owner's log).** The half-hidden video came back after picture-in-picture. The log showed the page at its top left (no scroll), but Gecko had kept the page's window at 980x1385 while only 980x551 was visible. The player filled the window (100vw/100vh) and centred the video in it, so only the top of the video showed; turning the phone fixed it because that resized the window. The adapter now sizes the player to the visual viewport, updated on every visual-viewport or window resize and on the app's checks. The log entry `viewport` gets `misfit: true` when the player and the visible area differed.
- **2026-12-14 — The player's controls as one state machine (issue #109).** Whether the controls show and which menu is open are one state with one transition function (`ui/PlayerControlsMachine.kt`), replacing six separate flags. Kept and now written down: a tap shows or hides them, a double tap seeks and leaves them; while playing they hide after 3 s without a touch, paused, loading or ended they stay; a screen reader keeps them; one menu at a time, and none hides them while open; back from the mini player or picture-in-picture they show afresh. Owner's decisions on what was never decided: (6) a finger resting on the seek bar keeps them until it lifts; before, holding it still for 3 s hid the controls and lost the seek. (7) Another video closes an open menu, as its subtitle choices belonged to the old one. (8) Going into or out of full screen closes an open menu, shows the controls and starts the wait again. The double tap's step counting stays in `SeekTaps`, which was already explicit and tested.
- **2026-12-14 — Minimising the player with the phone lying flat keeps the screen upright (owner's report and log).** Paused and minimised with the phone flat on the table, the feed turned sideways. While the player is open outside full screen, Veneer holds the screen upright; minimising handed the orientation back to Android, whose last measurement was "sideways" from before the phone was put down (a flat phone gives no new reading). Now the screen stays upright after minimising until the sensor gives a definite reading again (the phone is picked up); from then on Android decides as before. Minimising out of sideways full screen is unchanged. New state `keepUpright` and event `PhoneFelt` in the full-screen machine.
- **2026-12-14 — Repeat that the car turned on goes back when it disconnects (owner's log and wish).** The "repeat turns itself on" reports came from the car: on connecting, its Bluetooth sent its own repeat setting (`system controls: repeat mode 2 from com.android.bluetooth`), which Veneer followed as it follows any system control. That stays, but Veneer remembers the repeat mode from before, and when Bluetooth audio goes away (car or headphones disconnected, seen through Android's audio devices, which needs no permission) repeat goes back to it. A choice in the app, or from any other control after the car's, is kept. Shuffle is not covered: no log shows the car setting it.
- **2026-12-14 — Seeking after the end of the queue loads the video again there (owner's report).** Since the queue's end closes the page (so the screen can turn off, 2026-12-06), a seek after the last video had nothing to seek in and the bar jumped back to the end. Now the seek bar, or a double tap back, loads the video again at that point and it plays from there, as Replay loads it from the beginning. A seek to the very end, or forward from it, leaves it ended with the bar at the end, and seeking back still works afterwards. While a video plays, a seek to the very end (or a double tap forward over it) ends the video as if it had played there (owner's wish): the next one starts, or the queue ends, whether or not YouTube's page reports an end after a seek. With repeat on a single video, the page starts it again itself. Seeking works as before after any video that is followed by another, as the page stays open until the next one loads.
- **2026-12-14 — What Back does, decided in one place (issue #109).** Five Back handlers were spread over the app frame, the comments and the home tabs, and the one declared last in the code won. The order is now one function with a test per step (`ui/BackMachine.kt`), from the top of the screen downwards: full screen is left first; then the open player's comments close; then the open player goes down to the mini bar; then the page on top closes; then the home tabs get their turn (back to the first tab, end a selection). In picture-in-picture the app takes no Back. Nothing changes in behaviour; the sheet's dragging stays with Compose's anchored-draggable state, which already is one state (open or mini bar).
- **2026-12-15 — Back from a page opened out of the player brings the player back up (owner's decision).** Opening a channel from the video's page lowers the player to the mini bar, and Back then only closed the channel page; the player stayed a mini bar. Now the player comes back up when that page closes, by Back or by the page's own arrow: Back leads to where one came from, as in YouTube's app. Pages opened on top of it close first, without the player. If the player is opened in between (a tap on the mini bar, or playing something), the page just closes later, as before. One state with one transition function (`PlayerReturn` in `ui/BackMachine.kt`).
- **2026-12-18 — Copy a comment with a long press (owner's request).** A long press on a comment's text copies the whole comment to the clipboard, also while it is shown shortened: never only the part on screen. No text selection. A tap still opens or closes a long comment. Android 13 and later (Veneer's minimum) shows its own note that something was copied, so Veneer shows none. Screen readers offer it as "Copy comment".
- **2026-12-18 — Swipe on a video row: two edges (owner's decision, #134).** A finger that catches a row while it slides back after a swipe holds it where it is (before, the slide back went on under the finger). A very fast swipe that jumps straight from one side armed to the other ticks again for the new side. Everything else about the swipe is unchanged; the whole of it is written down in `ui/RowSwipeMachine.kt`.
- **2026-12-20 — Import: a failed write says so (owner's decision, #140).** When writing the import to the database fails, the dialog says "Importing failed. Nothing was changed." instead of "This file could not be read": the file was read fine, and the write is one transaction, so nothing was imported. The rest of the import flow is unchanged and written down in `importer/ImportMachine.kt`.
- **2026-12-22 — Seek, pause and play during a sound fade.** Seeks and pauses fade the sound out for 70 ms first, so a second tap can arrive during the fade. A pause no longer drops the seek before it: the video jumps and pauses. Two relative seeks (double taps) in that time add up; before, the second one started from the old position. Play cancels a pause still fading, not a seek. The whole of it is written down in the `Fade` machine in `content.js`.
- **2026-12-22 — The log says what holds the screen on (owner: it stayed on again after a video).** The owner's log shows Veneer's own keep-screen-on flag cleared when the video ended, and the app still on screen almost 5 minutes later, so something else held it. When nothing plays, the app is in front, and nobody has touched it for the phone's screen timeout plus 15 s, one line now lists everything the app can see: its views and window, Gecko's wake locks, charging, "stay awake", screen attention, a call. Local log only. Gecko's Screen Wake Lock API is off as well: like Gecko's video lock (2026-12-05) it could hold the screen without the app knowing. Whether it was the cause is not known; the YouTube code looked at asks for it only in its mini games.
- **2026-12-22 — Fewer pops around seek, pause and play (owner still heard some).** Gecko's audio output applies a new volume at once, without smoothing, so every big change while sound is still playing can pop. The adapter therefore puts the volume back 0.3 s after a pause (before: at once, while the phone still played the last sound), fades in when play cancels a pause, waits for a video that loads longer than 3 s instead of going to full volume first, and fades in steps of 5 ms instead of 10 to 14 ms. The length of the fades (70 ms out, 100 ms in) is unchanged.
- **2026-12-22 — Audio focus as one state machine (issue #109).** Who has the phone's sound, whether the video goes on after an interruption, and whether a car's "play" is followed were five variables in two classes; now one state with one function (`playback/AudioFocusMachine.kt`). Two edges decided, following "a video paused by hand stays paused" (2026-12-09): (1) a video played on during an interruption belongs to the user from then on; paused again by hand, it stays paused when the interruption is over (before, it started). (2) Closing the player during an interruption ends it for Veneer, so the car's play button is not ignored afterwards. (3) Owner's decision: a video still loading when a call or notification begins waits until it is over; it is paused as it starts (a pause sent earlier could be lost). For that the sound is asked for when a video starts to load, no longer when it plays, so another app's music stops a few seconds earlier. A video opened by hand during an interruption still plays. Everything else is unchanged.
- **2026-12-22 — Bringing a video back as one state machine (issue #109).** The count of revived pages, the one retry after a bot check and the two timers (15 s for a page to start, 5 s for play to work) are now one state with one timer (`player/RecoveryMachine.kt`). Edges decided: (1) a video loaded again before it played (page died, bot check, Retry, network back) starts where it was meant to start, not from the beginning. (2) Every video gets its own retry after a bot check; before, one retry used it up for the videos after it. (3) Play, then pause before the video starts: it stays paused; before, the 5 s timer loaded it again and it played. (4) Retry by hand also resets the limit of two revived pages. (5) A stream at its live edge comes back at the live edge.
- **2026-12-22 — Taps on the video as one state machine (issue #109).** Single tap, double tap and the seconds added up were a class, four variables and a timer; now one state (`ui/SeekTapsMachine.kt`). Edges decided: (1) seconds tapped on one video are never skipped in the next one, when the video changes within the 0.7 s before the skip. (2) Going to the mini player or picture-in-picture in that time still does the skip; before, it was lost.
- **2026-12-25 — Channel and YouTube playlist pages: explicit machines (issue #109).** `RemotePlaylistState` and `ChannelPageState`. One further part loads at a time: before, "Play all" and scrolling could load the same playlist at once and the slower answer replaced the longer list. "Play all" now joins a part already loading; if one fails it plays what is there, and the list offers Retry. A channel's tab goes on loading when another is chosen, instead of starting over on return.
- **2026-12-25 — Export of everything (issue #28).** Settings → Your data → "Export everything" writes one ZIP with one JSON file to a place chosen in the system's dialog: every table with every column, and the stored settings. JSON instead of a copy of the database file, so it can be merged, read and imported by later versions. The columns are read from the database and a test compares the tables with the schema, so nothing can be left out by mistake. The feed's cached videos are in it ("everything"); left out are the log, the downloaded adapter and the notes about it. Not encrypted, and the app says so. Reading it back in is the next step.
- **2026-12-25 — Comments: an explicit machine (issue #109).** `CommentsState`: the list and each open thread are "parts" that load on their own, one step at a time. An answer to an earlier start (sorted differently since, or a thread closed and opened again) is ignored. Drag to reorder stays as it is: its one state is "dragging or not", and where a row goes is already in the tested `DragOrder`.
- **2026-12-25 — Import of a Veneer backup (issue #28).** The same Import as for NewPipe recognises the file. It merges: nothing is removed, importing twice changes nothing, the later date and the higher count win, and into an empty app the result is exactly what was exported. Playlists match by name and creation time, else by name with one that was there before; two of one name in the backup stay two. The settings are the one thing that is replaced, so only when ticked; a setting missing from the backup was at its default and goes back to it. Never taken over: the consent to adapter updates. A backup of a newer format is refused. No "replace everything" for now.
- **2026-12-26 — Full screen turns to the side the phone is held (owner's report).** Turned to the right, the screen first turned left and then around. Veneer asked for "landscape, side by sensor" after 0.3 s, before Android's own detection knew the side, and Android then takes the left. The app now names the side it has measured. With the full-screen button and the phone upright there is no side to name, so Android chooses as before.
- **2026-12-26 — Network back while a video loads: the load starts again (issue #83).** The 15 s for a page to start kept running while the network was gone. If the network came back shortly before they ended, the half-loaded YouTube page was shown. Now the load starts again at the same place with a fresh 15 s, as from the Offline state. Not counted as a revived page. A video that already started is left alone: YouTube's player goes on by itself.
- **2026-12-27 — Search without Shorts (owner's request).** Shelves of Shorts were always left out of the results, but some searches list Shorts as normal results: for "nails" about 19 of 20 per page. A "Hide Shorts" chip above the results leaves them out; it is off at first, is remembered, and is part of the backup. Hiding them in the app would have meant loading page after page for a few videos, so Veneer asks YouTube with its own "Videos" filter (`sp=EgIQAQ==`), which had no Shorts in about 1,100 results. That filter also drops channels, so these are taken from the normal search, asked for at the same time; if that fails, the videos still show. The nightly smoke test checks the filter.
- **2026-12-27 — Small correctness fixes (issue #44).** A channel or playlist page keeps its tab and place while another page is on top of it, but starts afresh when it is opened again after it was left; before, every page visited kept them until the app was closed. The search keeps its place with its results. The comments' requests end with their video. The app language row no longer crashes on a phone without Android's page for it. Media errors (with the browser's code and message) and three adapter messages that were dropped silently are now in the log.
- **2026-12-29 — Test builds are release builds again (owner: "slow, laggy even, scrolling is stuttering").** Since the test builds come from GitHub's CI they were debug builds: debuggable, 48 MB of unoptimised code and no compile profile, which Compose suffers from most. The decision of 2026-11-27 had test APKs as release builds for this reason, but only the local builds followed it. CI now builds pull requests like releases (R8 included, so its problems show up while testing) and fails if a test APK is debuggable. Veneer's own code also got a baseline profile (`app/src/main/baseline-prof.txt`); before, only the libraries had one.
- **2026-12-29 — The diagnostics log is written in the background and has a limit (issue #43).** Every line was a write to storage on the thread that logged it, often the one that draws the screen; lines logged by several threads at once could get lost or mixed; and the file grew until "Clear log". Now one background thread owns the file (`diagnostics/LogFile.kt`). Above 2 MB the oldest lines go and the newest 1 MB stays: the owner's log of 2026-12-14 was 1.7 MB, so a rare problem still has its history. A crash waits up to a second for its own lines to be written.
- **2026-12-30 — Dead adapter code removed (issue #45).** Left over from the spike: the codec filter, the `meta` command, the consent switch, and what the page sent although nothing read it (audio and video format lists, the ad count, the names of the page's cookies, browser and window facts). `firstRequestCookies` stays: it shows in the log that a play starts without cookies from an earlier one. The adapter protocol stays 1, as older apps never read these either.
- **2026-12-30 — Duplicate code merged, first part (issue #47).** One reader for YouTube addresses (`player/YouTubeUrl.kt`) instead of four with their own host lists: links opened, shared, typed into the search and in descriptions. A channel or playlist link is now also found when text or a full stop surrounds it, as a video link was before. The times of the last look at a channel's lists and Live tab share one class (`CheckTimes`; the stored text is unchanged).
- **2026-12-30 — Videos nothing refers to are removed (issue #49).** The `videos` table only grew: videos that dropped out of the feed, of channels no longer subscribed, or taken out of the history and playlists stayed for good, also in the backup. After each feed refresh they are now deleted. Kept is everything in the feed, the history, a playlist or the hidden videos, and everything with a resume position; also the streams of subscribed channels, because they decide how often a channel's Live tab is looked at.
- **2026-12-30 — Diagnostics tidied (issue #48; owner's decisions).** The switch "Keep drawing the video in the background" is gone: it was there to compare CPU use for issue #7, and not drawing stays the only behaviour. "Share log" is gone too; copying and saving the log cover it, and with it goes the app's only file provider. Diagnostics is now a page like the others (`Route.Diagnostics`): same header, the mini player stays, Back and links need no special handling. Its German texts say "Protokoll" throughout (issue #65).
- **2026-12-30 — Lists in dialogs show that they go on (owner's report).** In "Add to playlist" nothing said that there were more playlists below. Such a list now fades out at the end where there is more, and a scroll bar stands beside it as long as not everything fits (`ScrollHints.kt`); also in the choices of the settings (languages, qualities). In the same dialog, from issue #60: playlist names in the normal text colour instead of the dimmed one, and a "+" at "New playlist".
- **2026-12-30 — Lists look the same everywhere (issue #60).** One left margin of 16 dp for every list and what stands above it (`LIST_MARGIN`; rows had 12, headers 16). One style for the name of anything in a list (`ListTitleStyle`, 14 sp medium): video titles were 13 sp, channel and playlist names 16 sp and so looked more important. Subscribers in the search are written short ("25.8M subscribers"), like views. In an own playlist the pictures stand closer to the handles and the rows show the views; own playlists have a heading; the search field has one line below it, not two. With large fonts the feed's Videos, Shorts and Streams scroll sideways instead of pushing the menu out.
- **2026-12-31 — Duplicate code merged, last part (issue #47).** What several pages share is in `ui/Common.kt`: `PageHeader` (back arrow, title, line; it was written out on five pages), `SectionTitle`, `Load`, `LoadMoreFooter`, `Avatar`, `SubscribeButton`, `formatTime` and `queueItem`. The fades for scrolling rows and lists are in `ui/ScrollHints.kt`. Nothing looks different; "Live now" is now a heading for screen readers, like the other section titles.
- **2026-12-31 — Wording sweep, English and German (issue #65, texts approved by the owner).** "Not interested" ("Kein Interesse") is what a video's menu and the swipe say; "Hide from feed" sounded like "Hide watched videos", which is something else. The badge and the menu switch keep "Hidden". Users read "YouTube compatibility updates" ("Kompatibilitäts-Updates"); the word "adapter" is only in the explanation before they are turned on. German uses one word per thing: Audiospur and Originalton, Wiedergabeposition, Updates, "anzeigen". Texts use curly quotes and apostrophes; German has a space before "…", English none. **Tone (owner):** professional, not colloquial, in both languages: full and neutral sentences, no contractions, no guesses such as "that often works", and what to do next as a clear instruction. German addresses the user with "Sie" (owner's choice; it was "du" before). Not taken over: "Data saver" for the mobile data limit, because that setting was renamed after the issue was written and has no "Off".
- **2027-01-01 — Findings of the January UI review (issue #171).** A view count that does not
  fit beside the date is left out instead of cut ("18…" misleads); the date still always
  shows. Swipes have their own short labels ("Show again", "Not watched"), as only about a
  third of the row shows them; the menus keep the long ones. Notes in the quality menu are
  plain text, not disabled items. The export summary counts fully watched videos like the
  import does. Playlists kept from YouTube are "saved" everywhere in English. Checkboxes share
  one colour (`veneerCheckboxColors`).
- **2027-01-01 — The nightly smoke test asks a second machine before it reports (issue #113).**
  Of its two nightly failures in December one was YouTube refusing a single GitHub machine. A
  failed run now repeats on a fresh machine; only a second failure fails the run and opens an
  issue. Nothing is hidden: a real change fails on both. Comments may have no text, as YouTube
  lets people post a picture or GIF alone.
- **2027-01-01 — GIFs in comments (issue #174, owner's OK).** YouTube's comments can carry a
  GIF (all 162 seen were animated WebP from `i.ytimg.com`, none a still picture), with or
  without text. Shown below the text, at most 240 x 160 dp, in their own shape from the start
  so the list does not jump; a tap shows one large, another tap or Back closes it. They load
  only when scrolled to, like thumbnails. With Android's animations switched off they stand
  still. Only `https` addresses are loaded.
- **2027-01-01 — An About page (issue #34).** Settings → About Veneer: version, adapter in use,
  source link, the licences and Diagnostics (which was a row of its own in the settings).
  - The texts are the repository's own `LICENSE` and `NOTICE`, copied into the assets by the
    build, and uBlock Origin's `LICENSE.txt`; there is no second copy to keep in step.
  - GeckoView's licences are the engine's own page, `about:license`, which Mozilla builds in
    with the licences of everything inside it. Links on it open in the browser.
  - `NOTICE` names the exact versions of uBlock Origin and GeckoView and links their exact
    source. A test compares them with `libs.versions.toml`, so a version bump has to update
    `NOTICE`. GeckoView's revision is `SOURCE_REVISION_URL` in `modules/AppConstants.sys.mjs`
    of the AAR's `assets/omni.ja`.
  - Added to `NOTICE`: Okio, Accompanist, Guava, JSpecify, Compose Multiplatform, SQLite and
    the Public Suffix List that OkHttp contains (MPL 2.0).
- **2027-01-01 — GeckoView 162 and uBlock Origin 1.78.2 (issue #39).** From 161.0.20261118180411
  and 1.77.0. Engine updates carry Mozilla's security fixes; the older 161 build the issue named
  was superseded by then.
  - Compared with 161: same manifest and permissions, same dependencies (play-services-fido stays
    excluded), no change to an engine setting that matters here (WebRTC and form autofill only).
    No change to Veneer's code was needed.
  - uBO 1.78 needs Gecko 128 or newer, no longer uses WebAssembly, and contains one security fix
    (an untainted `postMessage` in its scriptlets). 1.78.3 is still a release candidate.
  - GeckoView's exact source revision for `NOTICE` is also the `<tag>` in its POM, which is
    easier to read than `omni.ja`.
- **2026-11-28 — Player controls (owner: "not very pretty"; grabbing the seek bar at its start
  went "back").** The Material slider is replaced by a slim seek bar: a thin neon line that
  thickens while dragged, a small dot as thumb, tap or drag anywhere; set in from the screen
  edges and excluded from Android's back gesture (`systemGestureExclusion`). Gradients at the
  top and bottom replace the grey wash; previous / play / next sit on translucent circles; the
  time sits above the bar with subtitles, quality, speed and full screen.
- **2026-11-28 — End of the queue (owner: the screen did not turn off after the last video,
  especially in full screen).** Veneer itself keeps no screen-on flag; the page did, through
  Gecko, while it stayed open. At the end of the queue the page's session is now closed (Replay
  loads the video again) and full screen is left (a phone still held sideways stays out of full
  screen until turned upright and back, as after the button).
- **2026-11-28 — Subtitles (issue #8, pulled forward from 1.1 by the owner).** YouTube's player
  draws them (its caption area is on the isolation allow-list), so they scale with the mini
  player and full screen. The adapter lists the tracks from the player data and switches them
  with the player API (`loadModule`/`unloadModule("captions")`, `setOption("captions", "track")`,
  retried while the track list fills). Player: a CC button (neon while on) with Off and the
  video's tracks; Settings: a subtitle language turned on for every video that has it (tracks
  made by people first, generated ones if allowed; default off).
- **2026-11-28 — Seek-bar previews (issue #9).** While the seek bar is dragged, the frame at that
  point and its time appear above the thumb. Frames come from YouTube's storyboards (the
  player data's `storyboards.playerStoryboardSpecRenderer.spec`: sprite sheets on
  `i.ytimg.com`); the level up to 180 px wide is used, and the tile is cut out of the sheet
  using the sheet's own size, so other resolutions and the shorter last sheet work. Sheets are
  loaded without cookies and kept in memory only. Live streams have no storyboard: time only.
  Neither could be checked against a real watch page from the build container (bot check);
  the parsers are tested with data in YouTube's format.
- **2026-11-28 — Video rows (owner's request: durations, smaller titles, more order).** Every
  list row is now title (13 sp, medium, up to 3 lines), then the channel on its own line, then
  one line of details (age; views and age; "Watched …"; "Starts …"), each line cut instead of
  wrapped. Feed durations: the RSS feeds have none, so a refresh loads a channel's video page
  (newest 30 videos with lengths) when some of its newest videos lack a length, once per
  video and for at most 25 channels per refresh; the same request fills a missing channel
  picture. Ended streams get their length from the stream check.
- **2026-11-27 — First catch of the smoke test:** for a channel's name, YouTube sometimes
  puts a large "official channel" card (`officialCardViewModel`) on top of the search results
  instead of the usual channel item, so the searched channel was missing in Veneer's results.
  The card has a channel-page header (name, picture, handle, subscribers; the ID in its
  subscribe button) and is now read as a channel; its shelf of videos is left out. Seen from
  GitHub's machines and, with `gl=DE`, from the build container (fixture from 2026-11-27).
- **2026-11-27 — Blocks are recognised:** a redirect to Google's unusual-traffic page (or HTTP
  429) now raises a "blocked by YouTube" error before the redirect is followed, so the app
  does not load Google's page and the smoke test can tell a block from a broken page.
- **2026-11-27 — Live streams in the feed (owner's choice: labels and placement).** Before, a
  scheduled stream sat in the feed under the date it was *scheduled* (RSS dates it so: a
  stream for 29 Nov showed under 23 Nov), had no label, did not move when it went live, and
  stayed there after it ended. Now:
  - *Finding streams:* the channel feed lists every upload, the videos list (`UULF…`) leaves
    streams out; a non-Short in the first and not in the second is a stream (or premiere).
  - *Their state* comes from each one's video page (`liveBroadcastDetails`: start, live now,
    end; `scheduledStartTime` for upcoming ones), checked once for new ones, on every refresh
    while live, and from an hour before the start for upcoming ones; at most 30 pages per
    refresh, and none after a bot check. The channel's "Live" tab was looked at first; it
    only has localised text ("Scheduled for 11/29/26, 7:25 AM"), no times.
  - *Feed:* "Live now" on top of the Videos feed (neon LIVE label) while something is on air;
    an ended stream sits in the feed at its actual start. Scheduled streams have their own
    tab next to Videos and Shorts ("Upcoming (n)", soonest first, with the start time in the
    device's time zone); owner's choice after trying a group above the feed. The tab can be
    switched off ("Show upcoming streams" in the feed menu and Settings, default on).
  - Schema 3 adds `videos.live_status` and `videos.live_start_at` (auto-migration, tested
    from schema 2). Not covered: long-running 24/7 streams beyond the channel feed's newest
    15 uploads; they are not in the feed at all.
- **2026-11-27 — Fixed: "LIVE" on ended streams.** The player stored "was ever a stream"
  (`isLiveContent`) as "live now"; it now uses `isLive`.
- **2026-11-26 — Search suggestions** come from YouTube's suggestion service
  (`suggestqueries-clients6.youtube.com`, what the web client uses), 250 ms after typing
  stops; it receives the typed text and the language, no cookies. Earlier searches from the
  local search history are listed first and can be removed one by one. A setting to switch
  off remote suggestions comes with the settings step.
- **2026-11-26 — Durations from pages:** videos listed on a search or channel page fill in the
  missing durations of stored videos (the RSS feed has none). Nothing else is overwritten:
  page titles may be translated into the page language, stored titles stay as published.
- **2026-11-26 — Navigation** is a plain back stack (home, search, channel); each page keeps
  its scroll position under another page, and search keeps its results. Channel links opened
  with or shared to Veneer open the channel page. Tapping a subscription, the channel name
  under the player or "Open channel" in a video's menu opens the channel page.
- **2026-11-26 — Bot check seen from a data-centre address:** a plain watch-page request from
  the build container was answered with Google's "sorry" page (search and channel pages were
  not). Phones on home or mobile networks have not seen this (Phase 1: 0 in 60+). Relevant
  for the nightly smoke test (step 8), which runs on GitHub's data-centre machines.
- **2026-11-26 — v0.3.0 has no GitHub release:** its release run used the old workflow and
  failed on the full artifact storage; v0.4.0 (released) contains all of 0.3.0. This session
  may not create releases by hand.

## Open items

- Going public: the fresh repository is ready (see 2026-12-02); it is switched to public when
  the owner says so.

## APK size breakdown

Measured 2026-11-24 on the arm64-v8a APK (GeckoView 160.0.20261116130455).

| Part | Debug (239 MB) | Release (229 MB) | What it is |
|---|---|---|---|
| `libxul.so` | 154.6 MB | 154.6 MB | The Gecko engine. Already stripped: 105 MB machine code, 28 MB read-only data, 15 MB unwind tables, no debug symbols. |
| `assets/omni.ja` | 14.7 MB | 14.6 MB | Gecko's own JavaScript, UI resources and built-in extensions. |
| Other Gecko libraries | 12.9 MB | 12.9 MB | Media codecs (7.9 MB), NSS crypto (4.1 MB), loader and helpers. |
| Crash reporter libraries | 9.5 MB | 9.5 MB | `libcrashtools.so`, `libcrashhelper.so`. Shipped inside GeckoView; crash reporting is off. |
| Dex (Kotlin/Java code) | 44.6 MB | 34.4 MB | Compose 8.5 MB, Media3 2.6 MB, Guava 1.3 MB, Kotlin 1.7 MB, GeckoView's Java side 0.7 MB, and more; nothing is shrunk yet. |
| Room's bundled SQLite | 1.3 MB | 1.3 MB | `libsqliteJni.so`. |
| Resources and the rest | 1.0 MB | 1.0 MB | |

Gecko is 192 MB of the 229 MB, and it comes prebuilt from Mozilla, so it cannot be trimmed
without building GeckoView ourselves.

What can be saved:

- **R8 shrinking (on since 0.17.0, measured 2026-11-28 on 0.16.0):** release dex 39 MB ->
  7 MB without renaming; the arm64 release APK 240 MB -> 207 MB. Debug builds stay
  unshrunk; pull-request APKs are release builds since 2026-12-29.
- **Compressing native libraries (measured 2026-11-28, with R8):** the arm64 release APK is
  105 MB instead of 207 MB to download. Android then extracts the 179 MB of libraries at
  install, so the app takes about 284 MB on the phone instead of about 207 MB. On in all
  builds since 0.17.0.
- **Crash reporter libraries, 9.5 MB:** unused, but whether Gecko starts without them is
  untested. Candidate for a later spike.
- A custom GeckoView build could drop unused engine features. It is a heavy build and is the
  same work F-Droid inclusion needs, so it belongs to that step.

## Spike results

Numbers come from the debug screen on the owner's Pixel 9a (GrapheneOS, Android 17); the
build sandbox has no device and cannot reach YouTube.

Known from uBlock Origin's design, to be confirmed on the device: the bundled uBO updates
its **filter lists** by itself, on its own schedule, from the list servers. Its **code**,
including the scriptlets YouTube ad blocking depends on, only changes when Veneer ships a
newer uBO, because GeckoView does not update built-in extensions.

### Run 1 — 2026-11-24, build 0.1.0-dev.4

Location seen by YouTube: Germany (EU consent rules apply).

- **uBO did not install** ("Extension is invalid"). Cause: AGP's default asset filter drops
  folders starting with `_`, so uBO's `_locales` folder was missing from the APK. Fixed in
  dev.5 by setting `ignoreAssetsPatterns`; all 672 files of the XPI are now in the APK.
  Everything below therefore ran **without** an ad blocker.
- **Adapter extension:** installs and runs, also in private sessions. Desktop Firefox 160 UA
  confirmed; desktop viewport 980x552.
- **Consent:** no consent page or dialog in 9 plays, with the "reject all" header preset.
  Not yet shown that the page would appear without the preset (dev.5 has a switch for it).
- **Isolation between plays (private mode):** every play got a different YouTube visitor ID
  (9 of 9), and 0 cookies were left in any store after closing. Context mode not yet run.
- **Player control:** play, pause, seek, speed 1.5x/2x work; isolation CSS shows the player only.
- **Page data:** title, channel, channel ID, length, description, chapters and 20 related
  videos read from `ytInitialPlayerResponse` / `ytInitialData` on every play. Chapters were
  listed twice (the page holds them twice); de-duplicated in dev.5.
- **Start-up time** (session opened → video playing), 9 plays: min 3.9 s, median 5.7 s,
  max 7.0 s. Opening the session alone took about 1.1 s in most plays (up to 2.6 s), so
  pre-opening the next session should save about a second.
- **Bot checks:** 0 of 9 plays (all `playabilityStatus` OK).
- **Ads:** the player response announced ads for 3 of the 6 videos (`adPlacements` 1), but
  none was detected playing in the first seconds. To be re-checked with uBO on and off.
- **Background audio** with screen off, **notification and lock-screen controls**, and
  **picture-in-picture** work (owner's test).
- **Two crashes, cause unknown yet:** (1) YouTube's own autoplay moved to the next video
  after the countdown and the app died about 3 s later; (2) switching quality to `tiny`
  (144p). Both change the video stream inside a running page, which points at the video
  decoder, but there is no stack trace yet. dev.5 records the Android exit reason (including
  native crashes) on the next start, and adds a codec filter (no AV1 / H.264 only) and more
  quality steps to narrow it down.
- **YouTube autoplay** was still on. dev.5 switches it off on every page and, as a safety net,
  stops playback and closes the session if YouTube moves to another video anyway.

### Run 2 — 2026-11-24, build 0.1.0-dev.5

- **uBO installs and runs** (status line shows 1.77.0; its dashboard opens).
- **YouTube autoplay is off:** the video stops at the end and nothing else happens; no crash.
- **Consent preset proven:** with the preset switched off, YouTube shows its consent form
  and playback stops. The form is hidden while the player-only CSS is on, so the real app
  must fall back to showing the full page when the player does not start (brainstorm Q12,
  graceful degradation).
- **Quality changes still crash the app:** `tiny`, `small` and `medium` all crash it at once,
  also with AV1 or everything but H.264 hidden, and also with GrapheneOS's exploit protection
  compatibility mode on. Root cause found in run 3 (below).
- **Ads:** none seen so far, but no video was watched for long.

### Run 3 — 2026-11-24, build 0.1.0-dev.5 (log shared from dev.6)

- **Crash cause found: GeckoView, not the decoder.** Every crash (quality change, and the
  earlier autoplay one) is the same Java exception in the main thread:
  `NullPointerException ... EventCallback.sendError` in `WebExtension$Port.portMessage`.
  GeckoView 160 converts each port message to `org.json`, which rejects `NaN` and `Infinity`;
  its error path then calls a callback that is null for port messages, and the app dies.
  During a stream switch the video's duration is briefly not finite, and our time updates
  carried it. Fix in dev.7: every message from the adapter goes through a JSON round trip,
  which turns non-finite numbers into `null`. Worth reporting to Mozilla (owner's call).
- **Start-time test, 20 plays each**, uBO on, YouTube seeing Germany:

  | Mode | Played | Start min / median / max | Bot checks | Consent pages | Leftover cookies | Distinct visitors |
  |---|---|---|---|---|---|---|
  | Private | 20/20 | 3.8 / 4.5 / 6.8 s | 0 | 0 | 0 | 20 |
  | Context | 20/20 | 4.0 / 4.5 / 8.2 s | 0 | 0 | 0 | 20 |

  Each play holds 8 cookies while open and 0 after closing; the first request of every play
  carried no cookies at all. With uBO on, the median start is about 1.2 s faster than run 1
  (5.7 s without uBO).
- **Private vs. context:** both isolate fully, but in context mode the cookies sit in Gecko's
  normal (on-disk) cookie store until the session's data is cleared, so a crash mid-play
  would leave them behind. Private sessions keep everything in memory. **Recommendation:
  private sessions**, plus clearing all site data at app start as a safety net.
- **Consent preset proven:** without it, YouTube shows its consent dialog (detected in 2 of 2
  plays) and returns no visitor ID; playback starts and is paused by the dialog, again
  after every attempt to resume. With the preset, never.
- **Ads with uBO on:** 0 of 40 plays (8 s each). Not yet a long-viewing test.
- **Resolution:** the first frame is often 320x240; YouTube then moves to 1080p or 1440p
  within 2.5–5 s (codec not yet read; the stats after a quality change will show it).

### Run 4 — 2026-11-24, build 0.1.0-dev.8

- **Quality changes work** (`tiny`, `small`, `medium`); the NaN fix holds.
- **Audio stays at full quality when video drops (hard requirement): confirmed.** The
  playing audio is itag 251 (Opus, about 130–150 kbps, the best track the web player uses)
  at 144p and 240p, with AV1 (itag 395), VP9 (278) and H.264 (160, 133, 134) video. The
  video quality request only ever changes the video track.
- **Ads:** none played in any test, also with uBO switched off (Despacito; a 3-hour talk
  show watched for 10 minutes). The player response announced ads (`adPlacements` 1) for 3 of
  14 loads. YouTube apparently serves few or no video ads to fresh visitors who rejected
  consent; uBO stays in as the protection when that changes. A sponsored tile was visible on
  the YouTube home page with uBO off.
- **Touching the page breaks isolation:** dragging the video starts YouTube's own desktop
  miniplayer, which moves the page to the home feed while the video keeps playing in a
  corner. dev.9 puts a touch shield over the player (tap = play/pause, drags are taken by the
  app) and hides YouTube's miniplayer; the shield is where the app's own controls go
  (NewPipe-style drag-down to minimize: Phase 2).
- **Audio language:** a German video started with an English track. YouTube picks the track
  from the browser language (`hl=en_US` here, from the phone's locale) and can choose an
  automatic dub. Requirement from the owner: a setting "always prefer the original audio
  track", plus an optional preferred language for other users. dev.9 tries the player API
  (`getAvailableAudioTracks` / `setAudioTrack`) and marks tracks as original or dub from the
  format's `xtags` (`acont`).
- **Private sessions overlap:** loading a new video while one is open opens the new private
  session before the old one is gone, so Gecko does not purge the old private cookies at once
  (8 still counted right after the close). The new session's first request still carried no
  cookies. Phase 2: open the next session only after the previous one is fully closed and
  check the first request, as the spike does.

### Run 5 — 2026-11-24, build 0.1.0-dev.10

- **Touch shield works:** dragging no longer moves the page; a tap plays/pauses; drags arrive
  in the app (dy logged), ready for drag-down-to-minimize.
- **Audio tracks are readable:** for `QxMuH1bjMwo` the player lists `en.3` ("English",
  `acont=dubbed`, YouTube's default for an English browser) and `de.4` ("German original",
  `acont=original`). The per-track language info comes from `getLanguageInfo()`.
- **Switching did not stick:** `setAudioTrack` was called while the player still reported a
  placeholder track (`und`); about 2 s later YouTube applied its own choice (English). The
  `de` choice also matched the wrong track (the search hit "de" in the caption list). dev.11
  waits for real playback, matches on the language ID only, verifies after 2 s and retries up
  to 3 times.

### Run 6 — 2026-11-24, build 0.1.0-dev.11

- **Audio language works:** `original` and `de` switch `QxMuH1bjMwo` from the English dub
  (`en.3`) to the German original (`de.4`) with one `setAudioTrack` call once playback runs;
  `en` keeps `en.3`. The first 1–2 s still play in the dubbed language; choosing the track
  before playback is tracked in issue #4.

## Phase 1 summary (2026-11-24)

| Spike | Result |
|---|---|
| 1. GeckoView + bundled uBO | Works (after keeping `_locales`). uBO 1.77.0 installs as a built-in extension, also in private sessions. Lists update on uBO's own schedule; its code only with app updates. No video ads were seen in any test, **also with uBO off**, so its effect on YouTube ads is not yet shown. |
| 2. Private session per play, consent preset | Works. Consent never shown with the preset (shown without it). 0 cookies after closing; no cookie on the first request of any play; a new visitor ID every play. Private sessions preferred over context IDs (nothing on disk). |
| 3. Desktop page, isolation, control, page data | Works. Desktop Firefox 160 UA; player-only CSS; play/pause/seek/speed/quality from JS; title, channel, description, chapters, 20 related videos and audio tracks from the page data. Touch shield needed (done). |
| 4. Background audio | Works: screen off, notification and lock-screen controls via Media3. **Audio stays at itag 251 (Opus, best web track) when video drops to 144p/240p**, with AV1, VP9 and H.264. |
| 5. Start-up and bot checks | Median 4.5 s from opening a session to playing (min 3.8, max 6.8; 20 plays, uBO on); 5.7 s without uBO. **0 bot checks in 60+ fresh-session plays.** |
| 6. Picture-in-picture | Works, including auto-enter when leaving the app while playing. |

Problems found and fixed in the spike: uBO's `_locales` dropped by AGP; GeckoView crashes the
app on `NaN`/`Infinity` in extension messages (adapter sends JSON-clean messages); YouTube's
autoplay (switched off); YouTube's miniplayer on drag (touch shield); audio dub (track switch).

Open: rotation (#3), audio track before playback (#4), GeckoView `NaN` bug (report to Mozilla
is the owner's call), consent/bot-check fallback UI, uBO list-update timing not observed,
APK size (R8 not yet on), GeckoView 161 not yet on Maven.

### Recommended changes to the plan

1. **Private sessions, never two at once.** Gecko shares one cookie jar between all open
   private sessions and purges it only when the last one closes. So the next play starts
   only after the previous session is fully closed, and preloading the next video (brainstorm
   Q6) would share a visitor between two plays; keep preload off unless that is acceptable.
   Also clear all site data at app start.
2. **Fallback when the player does not start** within a few seconds (consent dialog, bot
   check, layout change): show the full page in the player area instead of a black box.
3. **Own player controls over a touch shield** are required, not optional: any touch on the
   page can trigger YouTube's own features.
4. **Audio-language setting in 1.0:** "prefer original audio" (default on) and an optional
   preferred language (owner's requirement).
5. **Adapter rules:** every message JSON-clean; all selectors, page-data paths and player-API
   calls stay in the adapter bundle (they already broke twice during the spike).

