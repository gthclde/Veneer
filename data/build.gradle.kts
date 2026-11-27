plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
}

// The data layer is a Kotlin Multiplatform module with two targets: Android for the app, and
// JVM so the database and repository tests run on the host with the same bundled SQLite
// (Google's recommendation for Room 3 instead of Robolectric).
kotlin {
    jvmToolchain(21)

    android {
        namespace = "io.github.gthclde.veneer.data"
        compileSdk = 37
        minSdk = 33
    }
    jvm()

    compilerOptions {
        allWarningsAsErrors = true
        // Room's generated database constructor is an expect/actual object (Beta in Kotlin).
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.room.runtime)
            implementation(libs.sqlite.bundled)
            implementation(libs.kotlinx.coroutines.core)
            // Reads NewPipe's subscription export (JSON) in the importer.
            implementation(libs.kotlinx.serialization.json)
        }
        jvmTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

dependencies {
    add("kspAndroid", libs.room.compiler)
    add("kspJvm", libs.room.compiler)
}

room3 {
    schemaDirectory("$projectDir/schemas")
}
