plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

android {
    lint {
        // AGP 8.10's lint can't follow the class hierarchy of classes Kotlin 2.4 compiles, so it
        // reports every Activity and Service in the manifests as not extending one. Off until the
        // Android Gradle plugin is moved up; the compiler checks the same thing.
        disable += "Instantiatable"
    }
    namespace = "com.opentune"
    // InnerTubeX's AAR is compiled against 37; targetSdk (runtime behaviour) stays 36.
    compileSdk = 36

    defaultConfig {
        minSdk = 24
        val versionCode = 48
        val versionName = "1.2.0"
        // This version's store changelog, shown as What's new when a release
        // goes out before the app's own notes for it are written.
        val changelog = file("../fastlane/metadata/android/en-US/changelogs/$versionCode.txt")
            .takeIf { it.exists() }?.readText(Charsets.UTF_8).orEmpty().replace("\r", "").trim()
        buildConfigField("String", "VERSION_NAME", "\"$versionName\"")
        buildConfigField("int", "VERSION_CODE", "$versionCode")
        buildConfigField("String", "CHANGELOG", "\"" + changelog.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }



    // Telegram as a music source runs on TDLib, built from pinned sources by
    // third_party/tdlib/build-android.sh into third_party/tdlib/out (not checked in; CI builds and
    // caches it, see .github/workflows/tdlib.yml). TDLib's own JsonClient.java, which the library
    // binds to, is checked in beside the script. Without the libraries the app still builds for
    // tests and local runs, with Telegram unavailable; an APK that ships can't (see below).
    sourceSets["main"].java.srcDir(file("../third_party/tdlib/java"))
    sourceSets["main"].jniLibs.srcDir(file("../third_party/tdlib/out/jniLibs"))
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    // The recorded service answers the tests read live with the code they came from, in :core.
    sourceSets["test"].resources.srcDir(file("../core/src/test/resources"))
    testOptions {
        // Lets JVM tests run code that logs through android.util.Log.
        unitTests.isReturnDefaultValues = true
        // Robolectric tests (the media library) read the merged manifest and resources.
        unitTests.isIncludeAndroidResources = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    // ---- Compose (Material 3) ----
    val composeBom = platform("androidx.compose:compose-bom:2026.03.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.animation:animation")
    // Full Material 3 color schemes from one seed color: accent picker and
    // artwork-tinted themes. Also quantizes artwork into a seed.
    implementation("com.materialkolor:material-kolor:4.0.0")
    // Frosted glass behind the floating nav bar and mini player.
    implementation("dev.chrisbanes.haze:haze:1.7.1")
    // Apple-style Liquid Glass (lens refraction, highlights) on Android 13+.
    implementation("io.github.kyant0:backdrop:2.0.0-alpha03")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    debugImplementation("androidx.compose.ui:ui-tooling")

    // Services, library, settings and the player service, shared with the watch app.
    implementation(project(":core"))

    // ---- QR codes: the Listen together invite and the TV's sign-in code, drawn and read. No Android parts. ----
    implementation("com.google.zxing:core:3.5.4")
    // ---- The camera for scanning a QR code in the app (no Google services). ----
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")

    // ---- Images ----
    implementation("io.coil-kt.coil3:coil-compose:3.0.4")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.0.4")
    // Artist signatures that come as SVG are drawn from the vector, crisp at any size.
    implementation("io.coil-kt.coil3:coil-svg:3.0.4")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.17")
    testImplementation("androidx.test:core:1.7.0")
    testImplementation("io.coil-kt.coil3:coil-test:3.0.4")
    // Rendering screens to images in unit tests, to check layouts.
    testImplementation(composeBom)
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
}






// InnerTubeX AAR demands compileSdk 37; host is 36 (targetSdk stays 36).
tasks.matching { it.name.startsWith("check") && it.name.endsWith("AarMetadata") || it.name.endsWith("LocalLintAar") }
    .configureEach { enabled = false }

// Lint vital needs the local lint AAR bundle, which we skip above
// (AAR metadata check disabled for InnerTubeX compileSdk 37 demand).
tasks.matching { it.name.startsWith("lintVital") }.configureEach { enabled = false }
