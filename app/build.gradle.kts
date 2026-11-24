import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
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
            isMinifyEnabled = false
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

kotlin {
    jvmToolchain(21)
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17
        allWarningsAsErrors = true
    }
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.ui.tooling)

    implementation(libs.room.runtime)
    implementation(libs.sqlite.bundled)
    ksp(libs.room.compiler)

    implementation(libs.media3.common)
    implementation(libs.media3.session)

    implementation(libs.geckoview)

    testImplementation(libs.junit)
}
