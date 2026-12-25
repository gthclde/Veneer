# Veneer

An Android app for YouTube, in the spirit of NewPipe: subscriptions, feed, history, playlists
and the queue are kept on the phone, with no account. Playback does not extract streams.
YouTube's own web player runs in a hidden GeckoView with a bundled
[uBlock Origin](https://github.com/gorhill/uBlock), and Veneer shows only the video, under
its own controls. When YouTube changes its pages, the player keeps working as long as the
website does.

<p>
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1_feed.png" width="24%" alt="Feed with the mini player">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2_player.png" width="24%" alt="Player with chapters and the queue">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3_subscriptions.png" width="24%" alt="Subscriptions">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4_playlists.png" width="24%" alt="Local playlists">
</p>

<sub>Screens of the app drawn with made-up sample content (see
<code>app/src/screenshotTest</code>).</sub>

## Features

- **Subscriptions and feed** from YouTube's RSS feeds: Videos, Shorts and Upcoming tabs, live
  streams on top, watched and hidden videos, background refresh.
- **Search** with suggestions, **channel pages**, the **video page** with description,
  chapters and related videos.
- **Player:** queue, background play with notification and lock-screen controls,
  picture-in-picture, full screen, speed, quality, subtitles, seek-bar previews, original
  audio track preferred over automatic dubs.
- **History** with resume positions, **local playlists**, incognito mode.
- **Import** from NewPipe (backup ZIP or subscriptions JSON) and Google Takeout.
- **Backup**: export everything to one file, and import it again.
- **Privacy:** no account, no analytics, no crash reporting, no Google Play Services. Every
  video plays in a fresh private browser session; cookies are cleared between plays and
  YouTube's consent banner is answered with "reject all".

English and German. Android 13 or newer.

## Install

Signed APKs are on the [releases page](https://github.com/gthclde/Veneer/releases), one per
processor type; most phones need `arm64-v8a`.

## Build

Needs JDK 21 and the Android SDK (platform 37.2, build-tools 37.0.0).

```bash
./gradlew assembleDebug testDebugUnitTest :data:jvmTest lintDebug
```

The data layer lives in the `:data` module (Room 3, Kotlin Multiplatform with Android and JVM
targets); its tests run on the JVM with `:data:jvmTest`. Everything that knows about YouTube's
pages (CSS, scripts, page data) is in the adapter extension under
`app/src/main/assets/extensions/veneer/`. A nightly smoke test checks the parsers against
live YouTube.

APKs are split per ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`) under `app/build/outputs/apk/`.

- Decisions, spike results and verified versions: [docs/decisions.md](docs/decisions.md)
- Version: `version.properties` (the only place it is defined)

## Licence

Veneer is licensed under the [Apache License 2.0](LICENSE). The APK also contains software
under other licences; see [NOTICE](NOTICE).
