# Veneer

A browser-backed YouTube client for Android. Native screens for subscriptions, history,
playlists and the queue; playback happens in a hidden GeckoView that loads the desktop
youtube.com page with a bundled uBlock Origin.

Status: project setup. Nothing plays yet.

- Decisions, spike results and verified versions: [docs/decisions.md](docs/decisions.md)
- Version: `version.properties` (the only place it is defined)

## Build

Needs JDK 21 and the Android SDK (platform 37.2, build-tools 37.0.0).

```bash
./gradlew assembleDebug testDebugUnitTest :data:jvmTest lintDebug
```

The data layer lives in the `:data` module (Room 3, Kotlin Multiplatform with Android and JVM
targets); its tests run on the JVM with `:data:jvmTest`.

APKs are split per ABI (`arm64-v8a`, `armeabi-v7a`, `x86_64`) under `app/build/outputs/apk/`.
