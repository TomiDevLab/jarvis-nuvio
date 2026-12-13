package com.nuvio.tv.ui.screens.detail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayTapPolicyTest {

    // --- resolveHeroPlayAction: a Play tap is never a silent no-op ---

    @Test
    fun `normal play opens the source search`() {
        assertEquals(
            HeroPlayAction.OpenSources,
            resolveHeroPlayAction(
                shufflePoolEmpty = false,
                shufflePickerAvailable = false,
                hasPlayableTarget = true
            )
        )
    }

    @Test
    fun `play opens sources even when no addon matches`() {
        // Addon/source availability is not an input: the source search
        // itself shows loading, then sources or empty/error with retry.
        assertEquals(
            HeroPlayAction.OpenSources,
            resolveHeroPlayAction(
                shufflePoolEmpty = false,
                shufflePickerAvailable = true,
                hasPlayableTarget = true
            )
        )
    }

    @Test
    fun `empty shuffle pool reopens the picker when it will be composed`() {
        assertEquals(
            HeroPlayAction.OpenShufflePicker,
            resolveHeroPlayAction(
                shufflePoolEmpty = true,
                shufflePickerAvailable = true,
                hasPlayableTarget = true
            )
        )
    }

    @Test
    fun `empty shuffle pool does not swallow the tap when the picker is unavailable`() {
        // Regression: Play diverted to a shuffle overlay that was gated
        // off (showRandomEpisodeButton == false), so the tap did nothing.
        assertEquals(
            HeroPlayAction.OpenSources,
            resolveHeroPlayAction(
                shufflePoolEmpty = true,
                shufflePickerAvailable = false,
                hasPlayableTarget = true
            )
        )
    }

    @Test
    fun `no playable target shows an explicit error instead of navigating`() {
        assertEquals(
            HeroPlayAction.ShowUnavailableError,
            resolveHeroPlayAction(
                shufflePoolEmpty = false,
                shufflePickerAvailable = false,
                hasPlayableTarget = false
            )
        )
        assertEquals(
            HeroPlayAction.ShowUnavailableError,
            resolveHeroPlayAction(
                shufflePoolEmpty = true,
                shufflePickerAvailable = false,
                hasPlayableTarget = false
            )
        )
    }

    // --- PlayClickGate: click vs long-press state machine ---

    @Test
    fun `plain tap or remote OK click fires`() {
        val gate = PlayClickGate()
        gate.onSelectKeyDown()
        assertTrue(gate.shouldFireClick(nowMs = 100L))
        // A second, separate tap also fires.
        assertTrue(gate.shouldFireClick(nowMs = 5_000L))
    }

    @Test
    fun `click tail of a remote long-press is suppressed`() {
        val gate = PlayClickGate()
        gate.onSelectKeyDown()
        gate.onLongPress(nowMs = 500L)
        assertFalse(gate.shouldFireClick(nowMs = 700L))
    }

    @Test
    fun `key release after long-press is consumed and disarms suppression`() {
        val gate = PlayClickGate()
        gate.onSelectKeyDown()
        gate.onLongPress(nowMs = 500L)
        assertTrue(gate.onKeyUpAfterLongPress())
        // Next press is a fresh click.
        gate.onSelectKeyDown()
        assertTrue(gate.shouldFireClick(nowMs = 900L))
    }

    @Test
    fun `stale long-press suppression never swallows a later tap`() {
        // Regression: the long-press opened a dialog, focus moved, the key
        // release went elsewhere and the old Boolean stayed armed, eating
        // the next finger tap on Play.
        val gate = PlayClickGate()
        gate.onLongPress(nowMs = 500L)
        assertTrue(
            gate.shouldFireClick(nowMs = 500L + PlayClickGate.DEFAULT_SUPPRESS_WINDOW_MS + 1L)
        )
    }

    @Test
    fun `new select key down clears stale suppression`() {
        val gate = PlayClickGate()
        gate.onLongPress(nowMs = 500L)
        gate.onSelectKeyDown()
        assertTrue(gate.shouldFireClick(nowMs = 600L))
    }

    @Test
    fun `key release without long-press is not consumed`() {
        val gate = PlayClickGate()
        gate.onSelectKeyDown()
        assertFalse(gate.onKeyUpAfterLongPress())
    }
}
