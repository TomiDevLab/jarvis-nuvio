package com.nuvio.tv.core.player

import com.nuvio.tv.data.local.PlayerSettings
import com.nuvio.tv.data.local.StreamAutoPlayMode

object StreamAutoPlayPolicy {
    /**
     * Play always auto-picks a stream (CZ/SK best quality); the stream panel
     * is only for the explicit manual/Zdroje action. A stored MANUAL mode or
     * an unconfigured regex used to make Play open the panel and even hid the
     * manual option, so it no longer disables auto-pick.
     */
    fun isEffectivelyEnabled(playerSettings: PlayerSettings): Boolean = true

    /** Mode a Play auto-pick actually uses; manual selection keeps the stored mode. */
    fun effectiveMode(playerSettings: PlayerSettings, manualSelection: Boolean): StreamAutoPlayMode =
        when {
            manualSelection -> playerSettings.streamAutoPlayMode
            playerSettings.streamAutoPlayMode == StreamAutoPlayMode.MANUAL ->
                StreamAutoPlayMode.QUALITY_RANK
            playerSettings.streamAutoPlayMode == StreamAutoPlayMode.REGEX_MATCH &&
                !isRegexSelectionConfigured(playerSettings.streamAutoPlayRegex) ->
                StreamAutoPlayMode.QUALITY_RANK
            else -> playerSettings.streamAutoPlayMode
        }

    fun isRegexSelectionConfigured(regexPattern: String): Boolean {
        val pattern = regexPattern.trim()
        if (pattern.isEmpty() || !pattern.any { it.isLetterOrDigit() }) return false
        return runCatching { Regex(pattern, RegexOption.IGNORE_CASE) }.isSuccess
    }
}
