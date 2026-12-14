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
    @Test fun musicCommands() {
        assertEquals(
            VoiceCommand.PlayQuery("Elán", SearchScope.MUSIC),
            VoiceCommandParser.parse("pusti pesničku Elán")
        )
        assertEquals(
            VoiceCommand.PlayQuery("Elánu", SearchScope.MUSIC),
            VoiceCommandParser.parse("zahraj od Elánu")
        )
        assertEquals(
            VoiceCommand.PlayQuery("Elán", SearchScope.MUSIC),
            VoiceCommandParser.parse("zahraj Elán")
        )
        assertEquals(
            VoiceCommand.Search("Elán", SearchScope.MUSIC),
            VoiceCommandParser.parse("hľadaj pesničku Elán")
        )
        assertEquals(VoiceCommand.Next, VoiceCommandParser.parse("ďalšia pesnička"))
        assertEquals(VoiceCommand.Previous, VoiceCommandParser.parse("predchádzajúca pesnička"))
        assertEquals(VoiceCommand.Pause, VoiceCommandParser.parse("pozastav hudbu"))
        // Inside Music, plain search/play mean the song.
        assertEquals(
            VoiceCommand.Search("Elán", SearchScope.MUSIC),
            VoiceCommandParser.parse("hľadaj Elán", AssistantContext.MUSIC)
        )
        assertEquals(
            VoiceCommand.PlayQuery("Elán", SearchScope.MUSIC),
            VoiceCommandParser.parse("pusti Elán", AssistantContext.MUSIC)
        )
        assertEquals(
            VoiceCommand.Play,
            VoiceCommandParser.parse("pusti hudbu", AssistantContext.MUSIC)
        )
        assertEquals(
            VoiceCommand.Navigate(VoiceDestination.MUSIC),
            VoiceCommandParser.parse("pusti hudbu")
        )
    }

    @Test fun youtubeCommands() {
        assertEquals(
            VoiceCommand.PlayQuery("mačky", SearchScope.YOUTUBE),
            VoiceCommandParser.parse("pusti video mačky")
        )
        assertEquals(
            VoiceCommand.PlayQuery("mačky", SearchScope.YOUTUBE),
            VoiceCommandParser.parse("pusti na YouTube mačky")
        )
        assertEquals(VoiceCommand.Next, VoiceCommandParser.parse("ďalšie video"))
        assertEquals(VoiceCommand.Previous, VoiceCommandParser.parse("predchádzajúce video"))
        // Inside YouTube, plain search/play mean the video.
        assertEquals(
            VoiceCommand.Search("mačky", SearchScope.YOUTUBE),
            VoiceCommandParser.parse("hľadaj mačky", AssistantContext.YOUTUBE)
        )
        assertEquals(
            VoiceCommand.PlayQuery("mačky", SearchScope.YOUTUBE),
            VoiceCommandParser.parse("pusti mačky", AssistantContext.YOUTUBE)
        )
    }

    @Test fun recommendationsAndMoods() {
        assertEquals(
            VoiceCommand.Recommend(SearchScope.MUSIC, "relax music"),
            VoiceCommandParser.parse("odporuč hudbu na relax")
        )
        assertEquals(
            VoiceCommand.Recommend(SearchScope.MUSIC, "workout music"),
            VoiceCommandParser.parse("daj hudbu na cvičenie")
        )
        assertEquals(
            VoiceCommand.Recommend(SearchScope.MUSIC),
            VoiceCommandParser.parse("daj niečo na počúvanie")
        )
        assertEquals(
            VoiceCommand.Recommend(SearchScope.YOUTUBE),
            VoiceCommandParser.parse("odporuč video")
        )
        assertEquals(
            VoiceCommand.Recommend(SearchScope.MUSIC),
            VoiceCommandParser.parse("odporuč niečo", AssistantContext.MUSIC)
        )
        assertEquals(
            VoiceCommand.Recommend(SearchScope.YOUTUBE),
            VoiceCommandParser.parse("pusti niečo", AssistantContext.YOUTUBE)
        )
        // In the app, "odporuč niečo" still opens Discover.
        assertEquals(
            VoiceCommand.Navigate(VoiceDestination.DISCOVER),
            VoiceCommandParser.parse("odporuč niečo")
        )
        // Bare single-word mood only counts inside Music.
        assertEquals(
            VoiceCommand.Recommend(SearchScope.MUSIC, "relax music"),
            VoiceCommandParser.parse("relax", AssistantContext.MUSIC)
        )
    }

    @Test fun playVerbWithTitleInAppSearches() {
        assertEquals(VoiceCommand.Search("Dunu"), VoiceCommandParser.parse("pusti Dunu"))
        assertEquals(VoiceCommand.Play, VoiceCommandParser.parse("pusti to"))
        assertEquals(
            VoiceCommand.Navigate(VoiceDestination.YOUTUBE),
            VoiceCommandParser.parse("pusti youtube")
        )
    }

    @Test fun slovakSpeechErrorTolerance() {
        assertEquals(VoiceCommand.Navigate(VoiceDestination.YOUTUBE), VoiceCommandParser.parse("otvor jutub"))
        assertEquals(VoiceCommand.Pause, VoiceCommandParser.parse("pavza"))
        assertEquals(VoiceCommand.Navigate(VoiceDestination.SETTINGS), VoiceCommandParser.parse("nastaveniaa"))
        assertEquals(VoiceCommand.Navigate(VoiceDestination.MUSIC), VoiceCommandParser.parse("musik"))
    }
}
