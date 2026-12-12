package com.opentune.playback.nativeout

import com.opentune.data.settings.BitPerfectOutput
import java.io.File

/**
 * Nuvio Jarvis: the host app's Media3 is 1.8, which has no AudioOutput /
 * AudioOutputProvider API (added in Media3 1.9), so OpenTune's exclusive
 * bit-perfect outputs (NativeOutputs.kt, ExclusiveUsbOutput.kt) are excluded
 * from the build and music plays through Android's usual output. These stubs
 * keep the settings wiring compiling; the mode is recorded but never opens a
 * native output.
 */
object NativeOutputProvider {
    @Volatile var mode: BitPerfectOutput = BitPerfectOutput.OFF
}

internal object AAudioGuard {
    const val TRUSTED_SECONDS = 3L
    val usable: Boolean get() = false
    fun start(dir: File, onCrashFound: () -> Unit) = Unit
    fun opening() = Unit
    fun settled() = Unit
}
