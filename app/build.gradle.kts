import java.net.URI
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipInputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

// The app version lives in exactly one place: version.properties in the repo root.
val appVersion: String = providers.fileContents(rootProject.layout.projectDirectory.file("version.properties"))
    .asText.map { text -> Properties().apply { load(text.reader()) }.getProperty("version").trim() }.get()
val versionParts = Regex("""(\d+)\.(\d+)\.(\d+)""").matchEntire(appVersion)?.destructured
    ?: error("version.properties: '$appVersion' is not major.minor.patch")
val appVersionCode = versionParts.let { (major, minor, patch) ->
    require(minor.toInt() < 100 && patch.toInt() < 100) { "minor and patch must stay below 100" }
    major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt()
}

// Signing key comes from the environment (CI secrets). Without it, builds use the
// default debug key so a fresh checkout still builds.
val keystorePath = providers.environmentVariable("VENEER_KEYSTORE_FILE").orNull
val hasSigningKey = keystorePath != null && file(keystorePath).isFile

android {
    namespace = "io.github.gthclde.veneer"
    // Minor SDK 37.2: required by GeckoView 160 (37.2) and Compose UI 1.13 (37.1).
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.gthclde.veneer"
        minSdk = 33
        targetSdk = 37
        versionCode = appVersionCode
        versionName = providers.environmentVariable("VENEER_VERSION_NAME").orElse(appVersion).get()
    }

    signingConfigs {
        if (hasSigningKey) {
            create("veneer") {
                storeFile = file(keystorePath!!)
                storePassword = providers.environmentVariable("VENEER_KEYSTORE_PASSWORD").get()
                keyAlias = providers.environmentVariable("VENEER_KEY_ALIAS").get()
                keyPassword = providers.environmentVariable("VENEER_KEY_PASSWORD").get()
            }
        }
    }

    buildTypes {
        debug {
            if (hasSigningKey) signingConfig = signingConfigs.getByName("veneer")
        }
        release {
            // R8: removes unused code and resources (dex 39 MB -> 7 MB). Pull-request APKs are
            // release builds too. Rules: app/proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (hasSigningKey) "veneer" else "debug")
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    androidResources {
        generateLocaleConfig = true
        // AGP's default also drops every asset folder whose name starts with "_", which
        // removes uBlock Origin's _locales folder and makes Gecko reject the extension.
        ignoreAssetsPatterns.clear()
        ignoreAssetsPatterns.addAll(listOf("!.svn", "!.git", "!.ds_store", "!*.scc", "!CVS", "!thumbs.db", "!picasa.ini", "!*~"))
    }

    lint {
        warningsAsErrors = true
        abortOnError = true
        checkDependencies = true
        // Versions are bumped deliberately after checking vendor sites (docs/decisions.md);
        // these checks would otherwise break CI the day any dependency publishes a release.
        disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion")
    }
}

/**
 * Downloads the official uBlock Origin Firefox build from its GitHub release, checks its
 * SHA-256 and unpacks it as a built-in GeckoView extension under assets/extensions/ublock.
 */
abstract class FetchUblock : DefaultTask() {
    @get:Input abstract val url: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun fetch() {
        // GitHub's download servers fail now and then (a release build once died on an
        // "HTTP 618"); a few tries with a pause keep one bad answer from failing the build.
        var bytes: ByteArray? = null
        for (attempt in 1..4) {
            try {
                bytes = URI(url.get()).toURL().openStream().use { it.readBytes() }
                break
            } catch (e: java.io.IOException) {
                if (attempt == 4) throw e
                logger.warn("uBlock Origin download failed (try $attempt of 4): ${e.message}")
                Thread.sleep(5_000L * attempt)
            }
        }
        checkNotNull(bytes)
        val actual = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        check(actual == sha256.get()) { "uBlock Origin checksum mismatch: expected ${sha256.get()}, got $actual" }
        val target = outputDir.get().asFile.resolve("extensions/ublock")
        target.deleteRecursively()
        ZipInputStream(bytes.inputStream()).use { zip ->
            generateSequence { zip.nextEntry }.forEach { entry ->
                val out = target.resolve(entry.name)
                check(out.canonicalPath.startsWith(target.canonicalPath)) { "Unsafe zip entry ${entry.name}" }
                if (entry.isDirectory) out.mkdirs() else {
                    out.parentFile.mkdirs()
                    out.outputStream().use { zip.copyTo(it) }
                }
            }
        }
    }
}

val ublockVersion = libs.versions.ublock.get()
val fetchUblock = tasks.register<FetchUblock>("fetchUblock") {
    url = "https://github.com/gorhill/uBlock/releases/download/$ublockVersion/uBlock0_$ublockVersion.firefox.signed.xpi"
    sha256 = "894ea48dedd26a637ab98ba627ae70b7ed94798eabfd4b089f5e5e73524a24eb"
    outputDir = layout.buildDirectory.dir("generated/ublock")
}

/** Puts the app's own licence and the list of included software into the app, for its About page. */
abstract class CopyLicences : DefaultTask() {
    @get:InputFiles @get:PathSensitive(PathSensitivity.NAME_ONLY) abstract val texts: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun copy() {
        val target = outputDir.get().asFile.resolve("licences")
        target.deleteRecursively()
        texts.forEach { it.copyTo(target.resolve(it.name)) }
    }
}

val copyLicences = tasks.register<CopyLicences>("copyLicences") {
    texts.from(rootProject.file("LICENSE"), rootProject.file("NOTICE"))
    outputDir = layout.buildDirectory.dir("generated/licences")
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(copyLicences, CopyLicences::outputDir)
        variant.sources.assets?.addGeneratedSourceDirectory(fetchUblock, FetchUblock::outputDir)
        // Gecko's native libraries are compressed in every build: the arm64 release APK is
        // 105 MB to download instead of 207 MB, and every Gecko update is a full download.
        // Android extracts them at install, so the app takes about 284 MB on the phone
        // instead of about 207 MB (owner's choice, docs/decisions.md).
        variant.packaging.jniLibs.useLegacyPackaging.set(true)
    }
}

// Smoke tests against live YouTube (app/src/test/.../smoke) run only when asked for:
// ./gradlew :app:testDebugUnitTest --tests 'io.github.gthclde.veneer.smoke.*' -Pveneer.smoke=true --rerun
val smoke = providers.gradleProperty("veneer.smoke").orElse("false")
val screenshotRun = providers.gradleProperty("veneer.screenshots").orNull == "true"
tasks.withType<Test>().configureEach {
    systemProperty("veneer.smoke", smoke.get())
    if (screenshotRun) {
        systemProperty("roborazzi.test.record", "true")
        // Robolectric draws with Android's real graphics code, needed for screenshots, and
        // fetches its Android jars from the same mirror as in settings.gradle.kts.
        systemProperty("robolectric.graphicsMode", "NATIVE")
        systemProperty("robolectric.pixelCopyRenderMode", "hardware")
        systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/")
        systemProperty("robolectric.dependency.repo.id", "maven-central-google-mirror")
        systemProperty("veneer.screenshotDir", rootProject.layout.projectDirectory.dir("fastlane/metadata/android").asFile.absolutePath)
        systemProperty("veneer.reviewDir", layout.buildDirectory.dir("review-screenshots").get().asFile.absolutePath)
        // The layout checks append to this report (issue #73): start each run with an empty one.
        val layoutFindings = layout.buildDirectory.file("review-screenshots/layout-findings.txt")
        doFirst { layoutFindings.get().asFile.delete() }
    }
    // In smoke runs, every check's result (and why one was skipped) goes to the log.
    if (smoke.get() == "true") {
        testLogging {
            events("passed", "skipped", "failed")
            exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        }
    }
}

composeCompiler {
    // Room entities and page items are immutable; see the file for why this matters.
    stabilityConfigurationFiles.add(rootProject.layout.projectDirectory.file("app/compose-stability.conf"))
}

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

// No Google Play Services or Firebase in any build (owner's rule; F-Droid). GeckoView's Maven
// release depends on play-services-fido for WebAuthn (passkey sign-in on websites), which
// Veneer never uses; without this, all of play-services-base/-basement/-tasks ended up in the
// APK. Excluding the groups everywhere also keeps any later dependency from bringing them in.
configurations.configureEach {
    exclude(group = "com.google.android.gms")
    exclude(group = "com.google.firebase")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(project(":data"))

    implementation(libs.media3.common)
    implementation(libs.media3.session)

    implementation(libs.geckoview)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation(libs.coil.gif)
    implementation(libs.coil.network.okhttp)
    implementation(libs.work.runtime)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}

// Screenshots of the app's screens with sample data (app/src/screenshotTest), drawn on the JVM
// by Robolectric and Roborazzi. Only in screenshot runs, so ordinary builds and F-Droid never
// download these test tools (CI uses them in its "Screen behaviour tests" step and in
// screenshots.yml):
// ./gradlew :app:testDebugUnitTest --tests '*Screenshots*' -Pveneer.screenshots=true
if (screenshotRun) {
    android.sourceSets.getByName("test").kotlin.directories.add("src/screenshotTest/kotlin")
    android.testOptions.unitTests.isIncludeAndroidResources = true
    dependencies {
        testImplementation(platform(libs.compose.bom))
        testImplementation(libs.compose.ui.test.junit4)
        testImplementation(libs.robolectric)
        testImplementation(libs.roborazzi)
        testImplementation(libs.roborazzi.compose)
        // Android's own SQLite (Robolectric's), for the sample database.
        testImplementation(libs.sqlite.framework)
        debugImplementation(libs.compose.ui.test.manifest)
    }
}
