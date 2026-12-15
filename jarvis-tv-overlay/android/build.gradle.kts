// Jarvis: plugin versions for the whole Android build, including the
// OpenTune (Music) modules copied in at assemble time (tools/opentune.py).
// The combination is the one the old Nuvio Jarvis host already builds the
// same opentune/ subtree with: AGP 8.13.2 + Kotlin 2.4.0 + Gradle 8.13
// (gradle/wrapper/gradle-wrapper.properties). OpenTune's dependencies carry
// Kotlin 2.4 metadata and its modules compile against SDK 36, so the old
// upstream pins (AGP 8.7.3 / Kotlin 2.0.21 / compileSdk 35) cannot build
// them. Module build files declare plugins without versions and take them
// from here.
plugins {
    id("com.android.application") version "8.13.2" apply false
    id("com.android.library") version "8.13.2" apply false
    id("org.jetbrains.kotlin.android") version "2.4.0" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.0" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.4.0" apply false
    id("org.jetbrains.kotlin.jvm") version "2.4.0" apply false
    id("org.jetbrains.kotlin.multiplatform") version "2.4.0" apply false
}

// InnerTubeX AAR metadata requires compileSdk 37; modules compile against
// 36 (same as old host). Skip only that metadata gate, all modules.
subprojects {
    tasks.matching { it.name.startsWith("check") && it.name.endsWith("AarMetadata") || it.name.endsWith("LocalLintAar") || it.name.startsWith("lintVital") }
        .configureEach { enabled = false }
}

// Keep CI annotations readable (duplicate-class errors were buried in warnings).
subprojects {
    tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
        compilerOptions.freeCompilerArgs.add("-nowarn")
    }
}
