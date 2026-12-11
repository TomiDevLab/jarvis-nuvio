package com.nuvio.tv.jarvis.voice

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceCommandParserTest {
    @Test fun slovakPlayback() {
        assertEquals(VoiceCommand.Play, VoiceCommandParser.parse("pusti"))
        assertEquals(VoiceCommand.Pause, VoiceCommandParser.parse("pauza"))
        assertEquals(VoiceCommand.Resume, VoiceCommandParser.parse("pokračuj"))
        assertEquals(VoiceCommand.Next, VoiceCommandParser.parse("ďalší"))
        assertEquals(VoiceCommand.SeekBack, VoiceCommandParser.parse("späť o 10 sekúnd"))
        assertEquals(VoiceCommand.VolumeUp, VoiceCommandParser.parse("hlasnejšie"))
        assertEquals(VoiceCommand.Back, VoiceCommandParser.parse("späť"))
    }
    @Test fun czechNavigationAndSearch() {
        assertEquals(VoiceCommand.Navigate(VoiceDestination.SETTINGS), VoiceCommandParser.parse("otevři nastavení"))
        assertEquals(VoiceCommand.Search("Matrix"), VoiceCommandParser.parse("najdi Matrix"))
    }
    @Test fun germanAndEnglish() {
        assertEquals(VoiceCommand.Pause, VoiceCommandParser.parse("Pause"))
        assertEquals(VoiceCommand.Search("Dune"), VoiceCommandParser.parse("suche Dune"))
        assertEquals(VoiceCommand.Navigate(VoiceDestination.LIVE_TV), VoiceCommandParser.parse("open Live TV"))
        assertEquals(VoiceCommand.MuteToggle, VoiceCommandParser.parse("mute"))
    }
    @Test fun unknown() {
        assertEquals(VoiceCommand.Unknown("blah blah"), VoiceCommandParser.parse("blah blah"))
    }
}
