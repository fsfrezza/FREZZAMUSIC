package com.frezzamusic.app.data

import org.junit.Assert.*
import org.junit.Test

class SubtitleFormatTest {
    @Test fun parsesBomCrLfMultilineAndEndTimes() {
        val cues = SubtitleFormat.parse("\uFEFF1\r\n00:00:01,250 --> 00:00:03,000\r\n<b>Olá</b>\r\nMundo\r\n\r\n2\r\n00:00:04.500 --> 00:00:06.000\r\nFim")
        assertEquals(2, cues.size)
        assertEquals("Olá\nMundo", cues[0].text)
        assertEquals(-1, SubtitleFormat.current(cues, 1249))
        assertEquals(0, SubtitleFormat.current(cues, 1250))
        assertEquals(-1, SubtitleFormat.current(cues, 3000))
        assertEquals(1, SubtitleFormat.current(cues, 5000))
        assertEquals(0, SubtitleFormat.current(cues, 2000)) // seek backwards
        assertEquals(-1, SubtitleFormat.current(cues, 6000))
    }
    @Test fun matchesNumberedTitlesWithoutConfusingBonusVersions() {
        assertEquals("en", SubtitleFormat.match("11 - Três, Três, Quatro. Vai!_en.srt", "Três, Três, Quatro. Vai!"))
        assertEquals("pt-br", SubtitleFormat.match("01 - Song_pt-BR.srt", "Song"))
        assertNull(SubtitleFormat.match("13 - Frezza (Bônus - versão brasileira)_en.srt", "Frezza"))
        assertEquals(SubtitleFormat.key("01 - Frezza"), SubtitleFormat.key("Frezza"))
        assertEquals(SubtitleFormat.key("07 - Свод небесный"), SubtitleFormat.key("Свод небесный"))
    }
    @Test fun preservesShortFinalWordsAndUnderscoreLocales() {
        assertEquals("zh", SubtitleFormat.match("07 - Use The Day_zh.srt", "Use The Day"))
        assertEquals("en", SubtitleFormat.match("8. Those Who Came Among Us_en.srt", "Those Who Came Among Us"))
        assertEquals("pt-br", SubtitleFormat.match("Song_pt_BR.srt", "Song"))
        assertEquals("hi", SubtitleFormat.match("Song_in.srt", "Song"))
        assertNull(SubtitleFormat.match("EggHead_en.srt", "Another Track"))
    }

    @Test fun recognizesAnExplicitOriginalWithoutGuessingFromTheLanguage() {
        assertEquals(OnlineSubtitle("1", "en", original = true),
            SubtitleFormat.identify("01 - Song_original_en.srt", "Song", "1"))
        assertEquals(OnlineSubtitle("2", "pt-br"),
            SubtitleFormat.identify("01 - Song_pt-BR.srt", "Song", "2"))
        assertNull(SubtitleFormat.identify("Song (Bônus)_original_en.srt", "Song", "3"))
    }

    @Test fun alignsStartAndEndIndependentlyWithoutCrossingNextLine() {
        val cues = listOf(SubtitleCue(1000, 2300, "First"), SubtitleCue(2500, 4100, "Second"))
        val sections = listOf(SungSection(1050, 1700), SungSection(1920, 2200), SungSection(2610, 3980))
        assertEquals(listOf(SubtitleCue(1050, 2200, "First"), SubtitleCue(2610, 3980, "Second")),
            SungSections.align(cues, sections, 0))
    }
    @Test fun findsOriginalLyricsInLargeAlbumListing() {
        val rows = (1..144).joinToString("") { index ->
            val name = if (index == 122) "02 - Dead Guy (They Called Him Dead)_original_en.srt" else "Other_$index.srt"
            "<div id='entry-$index' class='flip-entry'><div class='flip-entry-info'>" +
                "<a href='https://drive.google.com/file/d/$index/view'><div class='flip-entry-title'>$name</div></a></div></div>"
        }
        val html = "<body class='flip-embedded'><div id='flip-contents'><div class='flip-entries'>$rows</div></div></body>"
        val matches = DriveFolderParser.parse(html, requireCompleteListing = false).mapNotNull {
            SubtitleFormat.identify(it.name, "Dead Guy (They Called Him Dead)", it.id)
        }
        assertEquals(listOf(OnlineSubtitle("122", "en", original = true)), matches)
    }

    @Test fun ignoresInvalidCues() {
        assertTrue(SubtitleFormat.parse("1\n00:00:04,000 --> 00:00:02,000\nInvalid").isEmpty())
        assertTrue(SubtitleFormat.parse("<html>Sign in</html>").isEmpty())
    }
}
