package com.nuvio.tv.ui.screens.detail

/**
 * What a hero Play tap must do. A tap is never a silent no-op: it either
 * opens the shuffle picker, opens the source search (which itself shows
 * loading, then sources or a clear empty/error state with retry), or
 * surfaces an explicit "playback unavailable" error.
 */
internal enum class HeroPlayAction {
    OpenShufflePicker,
    OpenSources,
    ShowUnavailableError
}

/**
 * @param shufflePoolEmpty shuffle is on for this title but no episode is
 *   left in the pool, so Play normally reopens the shuffle picker.
 * @param shufflePickerAvailable the picker will actually be composed
 *   (random-episode button visible). When it is not, diverting Play to it
 *   used to swallow the tap with nothing on screen.
 * @param hasPlayableTarget there is a non-blank video/title id (and title)
 *   to build the stream route from. Source/addon availability is
 *   deliberately NOT part of this: with no matching addon the source
 *   search still opens and explains itself instead of Play doing nothing.
 */
internal fun resolveHeroPlayAction(
    shufflePoolEmpty: Boolean,
    shufflePickerAvailable: Boolean,
    hasPlayableTarget: Boolean
): HeroPlayAction = when {
    shufflePoolEmpty && shufflePickerAvailable -> HeroPlayAction.OpenShufflePicker
    hasPlayableTarget -> HeroPlayAction.OpenSources
    else -> HeroPlayAction.ShowUnavailableError
}

/**
 * Click/long-press state machine for the hero Play button.
 *
 * Touch long-press is handled by foundation `combinedClickable`, which
 * never fires a click after a long-press. A remote long-press (held
 * OK/Enter or MENU) is detected from key events, and the key release that
 * follows must not also fire a click. That release is normally consumed
 * by the button's preview key handler, but if the long-press opened a
 * dialog, focus moves and the release can be delivered elsewhere. The
 * previous plain Boolean then stayed armed and silently swallowed the
 * next tap. Suppression here is therefore time-boxed: it only covers the
 * click belonging to the same press, never a later tap.
 */
internal class PlayClickGate(
    private val suppressWindowMs: Long = DEFAULT_SUPPRESS_WINDOW_MS
) {
    private var longPressAtMs: Long? = null

    /** A fresh select-key press starts a new press; drop stale suppression. */
    fun onSelectKeyDown() {
        longPressAtMs = null
    }

    fun onLongPress(nowMs: Long) {
        longPressAtMs = nowMs
    }

    /**
     * The select/menu key was released after a long-press: consume the
     * release (so it cannot become a click) and disarm suppression.
     * Returns true when the release belongs to a long-press.
     */
    fun onKeyUpAfterLongPress(): Boolean {
        val wasLongPress = longPressAtMs != null
        longPressAtMs = null
        return wasLongPress
    }

    /**
     * Whether a click delivered now should fire. A click arriving inside
     * the suppression window is the tail of the long-press and is dropped;
     * a later click is a new tap and always fires.
     */
    fun shouldFireClick(nowMs: Long): Boolean {
        val longPressAt = longPressAtMs ?: return true
        longPressAtMs = null
        return nowMs - longPressAt > suppressWindowMs
    }

    companion object {
        const val DEFAULT_SUPPRESS_WINDOW_MS = 1_500L
    }
}
