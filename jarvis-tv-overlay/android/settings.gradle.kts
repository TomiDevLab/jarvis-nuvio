// Jarvis: upstream settings plus the OpenTune (Music) modules. The modules
// are not in this overlay: CI copies them from the repo's opentune/ subtree
// (kept current by the upstream-sync workflow) into android/opentune/ and
// adapts them with tools/opentune.py before Gradle runs. Building without
// that copy step fails on the missing module dirs, on purpose.
pluginManagement {
    repositories {
        google()
        // Google's copy of Maven Central first: Maven Central turns busy CI
        // machines away with 429s and Gradle does not fall through on that.
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2")
        mavenCentral()
        // OpenTune: NewPipeExtractor and InnerTubeX are published via JitPack.
        maven("https://jitpack.io")
    }
}
rootProject.name = "nuvio-android"
include(":app")
// Music: complete OpenTune. :opentune-app is the phone UI (portrait, touch),
// :opentune-tv the TV UI (landscape, D-pad; converted from application to
// library by tools/opentune.py), :core/:shared keep their upstream names
// because the module build files reference each other by them.
include(":opentune-app")
project(":opentune-app").projectDir = file("opentune/app")
include(":opentune-tv")
project(":opentune-tv").projectDir = file("opentune/tv")
include(":core")
project(":core").projectDir = file("opentune/core")
include(":shared")
project(":shared").projectDir = file("opentune/shared")
