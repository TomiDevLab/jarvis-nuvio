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

    @Test fun navigationAllScreens() {
        assertEquals(VoiceCommand.Navigate(VoiceDestination.YOUTUBE), VoiceCommandParser.parse("otvor YouTube"))
        assertEquals("youtube_module", VoiceDestination.YOUTUBE.route)
        assertEquals(VoiceCommand.Navigate(VoiceDestination.MUSIC), VoiceCommandParser.parse("otvor hudbu"))
        assertEquals(VoiceCommand.Navigate(VoiceDestination.LIVE_TV), VoiceCommandParser.parse("zapni televíziu"))
        assertEquals(VoiceCommand.Navigate(VoiceDestination.STATISTICS), VoiceCommandParser.parse("štatistika"))
        assertEquals(VoiceCommand.Navigate(VoiceDestination.DOWNLOADS), VoiceCommandParser.parse("stiahnuté"))
        assertEquals(VoiceCommand.Navigate(VoiceDestination.SETTINGS), VoiceCommandParser.parse("Jarvis, otvor nastavenia prosím"))
    }
    @Test fun scopedSearchAndChannel() {
        assertEquals(VoiceCommand.Search("Duna", SearchScope.FILM), VoiceCommandParser.parse("hľadaj film Duna"))
        assertEquals(VoiceCommand.Search("mačky", SearchScope.YOUTUBE), VoiceCommandParser.parse("hľadaj na YouTube mačky"))
        assertEquals(VoiceCommand.Search("Elán", SearchScope.MUSIC), VoiceCommandParser.parse("hľadaj v hudbe Elán"))
        assertEquals(VoiceCommand.LiveTvChannel("Markíza"), VoiceCommandParser.parse("pusti kanál Markíza"))
        assertEquals(VoiceCommand.ChannelUp, VoiceCommandParser.parse("kanál hore"))
    }
    @Test fun moodHelpToggles() {
        assertEquals(VoiceCommand.Search("comedy"), VoiceCommandParser.parse("daj komédiu"))
        assertEquals(VoiceCommand.Help, VoiceCommandParser.parse("pomoc"))
        assertEquals(VoiceCommand.Help, VoiceCommandParser.parse("čo vieš"))
        assertEquals(VoiceCommand.ToggleSubtitles, VoiceCommandParser.parse("zapni titulky"))
        assertEquals(VoiceCommand.ToggleAudioTrack, VoiceCommandParser.parse("dabing"))
    }
    @Test fun slovakSpeechErrorTolerance() {
        assertEquals(VoiceCommand.Navigate(VoiceDestination.YOUTUBE), VoiceCommandParser.parse("otvor jutub"))
        assertEquals(VoiceCommand.Pause, VoiceCommandParser.parse("pavza"))
        assertEquals(VoiceCommand.Navigate(VoiceDestination.SETTINGS), VoiceCommandParser.parse("nastaveniaa"))
        assertEquals(VoiceCommand.Navigate(VoiceDestination.MUSIC), VoiceCommandParser.parse("musik"))
    }
}
