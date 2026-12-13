package com.nuvio.tv.jarvis.extras

import com.nuvio.tv.domain.model.AppTheme
import com.nuvio.tv.jarvis.voice.VoiceCommand
import com.nuvio.tv.jarvis.voice.VoiceCommandParser
import com.nuvio.tv.jarvis.voice.VoiceDestination
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExtrasLogicTest {
    @Test fun dayNightWindow() {
        assertTrue(DayNight.isDay(7, 7, 19))
        assertTrue(DayNight.isDay(18, 7, 19))
        assertFalse(DayNight.isDay(19, 7, 19))
        assertFalse(DayNight.isDay(3, 7, 19))
        // Wrapped window (night shift): day 22:00–06:00.
        assertTrue(DayNight.isDay(23, 22, 6))
        assertTrue(DayNight.isDay(5, 22, 6))
        assertFalse(DayNight.isDay(12, 22, 6))
        assertEquals(
            AppTheme.OCEAN,
            DayNight.themeFor(21, 7, 19, AppTheme.WHITE, AppTheme.OCEAN)
        )
    }

    @Test fun backupNeverExportsCredentials() {
        assertTrue(ExtrasBackup.isExportableKey("simple_menu"))
        assertTrue(ExtrasBackup.isExportableKey("kids_mode"))
        assertFalse(ExtrasBackup.isExportableKey("remote_code"))
        assertFalse(ExtrasBackup.isExportableKey("api_key"))
        assertFalse(ExtrasBackup.isExportableKey("auth_token"))
        assertFalse(ExtrasBackup.isExportableKey("user_password"))
        assertFalse(ExtrasBackup.allowedFiles.contains("jarvis_ai_assistant"))
    }

    @Test fun kidsAvatarsAreLocal() {
        val item = KidsAvatars.catalogItems.first()
        assertTrue(KidsAvatars.isLocalId(item.id))
        assertEquals("kids", item.category)
        assertEquals(item.imageUrl, KidsAvatars.imageUrlFor(item.id))
        assertTrue(KidsAvatars.emojiOf(item.imageUrl)!!.isNotBlank())
        assertNull(KidsAvatars.emojiOf("https://example.com/a.png"))
        assertFalse(KidsAvatars.isLocalId("server-avatar-1"))
    }

    @Test fun simpleMenuKeepsEssentials() {
        assertTrue(SimpleMenu.keep("home"))
        assertTrue(SimpleMenu.keep("module/music"))
        assertTrue(SimpleMenu.keep("settings"))
        assertFalse(SimpleMenu.keep("sports"))
        assertFalse(SimpleMenu.keep("module/youtube"))
    }

    @Test fun voiceCoversWholeMenu() {
        assertEquals(
            VoiceCommand.Navigate(VoiceDestination.APPS),
            VoiceCommandParser.parse("otvor aplikácie")
        )
        assertEquals(
            VoiceCommand.Navigate(VoiceDestination.COLLECTIONS),
            VoiceCommandParser.parse("open collections")
        )
        assertEquals(
            VoiceCommand.Navigate(VoiceDestination.PROFILES),
            VoiceCommandParser.parse("profily")
        )
        assertEquals(
            VoiceCommand.Navigate(VoiceDestination.PODCASTS),
            VoiceCommandParser.parse("podcasty")
        )
        assertEquals(
            VoiceCommand.Navigate(VoiceDestination.EXTRAS),
            VoiceCommandParser.parse("otvor jarvis doplnky")
        )
    }

    @Test fun storageLabel() {
        assertEquals("512 B", StorageUsage.label(512))
        assertEquals("1.0 KB", StorageUsage.label(1024))
        assertEquals("1.5 GB", StorageUsage.label(1610612736L))
    }
}
