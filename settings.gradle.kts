pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "0.10.0"
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        maven("https://jitpack.io")
    }
}

rootProject.name = "My Application"
include(":app")
include(":baselineprofile")
include(":ffmpeg-decoder-downmix")
include(":vpn-core")
include(":vpn-android")
// OpenTune (Music module, subtree in opentune/): its app module builds as a
// library inside Nuvio Jarvis; :core/:shared keep their upstream names.
include(":opentune-app")
project(":opentune-app").projectDir = file("opentune/app")
include(":core")
project(":core").projectDir = file("opentune/core")
include(":shared")
project(":shared").projectDir = file("opentune/shared")
