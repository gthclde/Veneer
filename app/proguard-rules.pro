# R8 rules for Veneer's release builds. The libraries bring their own rules (GeckoView, Room,
# WorkManager, Media3, OkHttp, Coil, Compose); Veneer itself uses reflection
# in one place (ScreenWatch, below).

# Shrink and optimise, but keep class and method names: the in-app log (Settings ->
# Diagnostics, "Copy log") then shows readable stack traces. Renaming saves little in an app
# whose size is almost all Gecko, and the code is meant to be open anyway.
-dontobfuscate

# Keep file names and line numbers in stack traces, for the same reason.
-keepattributes SourceFile,LineNumberTable

# GeckoView refers to Google Play Services' FIDO API for WebAuthn; the library is excluded from
# the build (app/build.gradle.kts) and that code path is never reached in Veneer.
-dontwarn com.google.android.gms.**

# ScreenWatch reads the names of Gecko's wake locks for the local log.
-keepclassmembers class org.mozilla.gecko.GeckoAppShell {
    static ** sWakeLocks;
}
