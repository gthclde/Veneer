pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

// Screenshot runs only (-Pveneer.screenshots=true, see app/build.gradle.kts): Robolectric's
// jars are very large, and Maven Central refuses an address after a few downloads of them
// (HTTP 429). Google's official mirror of Maven Central serves the same files (owner's OK).
val screenshotRun = providers.gradleProperty("veneer.screenshots").orNull == "true"

dependencyResolutionManagement {
    repositoriesMode = RepositoriesMode.FAIL_ON_PROJECT_REPOS
    repositories {
        google()
        if (screenshotRun) {
            maven {
                name = "MavenCentralGoogleMirror"
                url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
                content { includeGroup("org.robolectric") }
            }
        }
        mavenCentral()
        maven {
            name = "Mozilla"
            url = uri("https://maven.mozilla.org/maven2/")
            content { includeGroup("org.mozilla.geckoview") }
        }
    }
}

rootProject.name = "Veneer"
include(":app", ":data")
