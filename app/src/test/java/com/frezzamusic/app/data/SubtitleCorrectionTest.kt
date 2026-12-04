package com.frezzamusic.app.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SubtitleCorrectionTest {
    @Test fun translatedLinesUseExactlyTheOriginalEditedBoundaries() {
        val original = listOf(SubtitleCue(1000, 2000, "Original"))
        val edited = listOf(SubtitleCue(1300, 2450, "Original"))
        val translation = listOf(SubtitleCue(1100, 1900, "Tradução"))
        assertEquals(listOf(SubtitleCue(1300, 2450, "Tradução")),
            SubtitleCorrection.followReference(original, edited, 0, translation))
    }

    @Test fun retimingKeepsTranslatedTextAndSupportsDifferentCueSegments() {
        val original = listOf(SubtitleCue(1000, 2000, "Original"), SubtitleCue(3000, 4000, "Next"))
        val edited = listOf(SubtitleCue(1500, 2500, "Original"), SubtitleCue(4000, 5000, "Next"))
        val translation = listOf(SubtitleCue(1000, 4000, "Tradução com os dois versos"))
        val revised = SubtitleCorrection.corrected(original, edited, 250, translation)
        assertEquals(listOf(SubtitleCue(1250, 4750, translation[0].text)), revised)
        assertEquals(revised, SubtitleFormat.parse(SubtitleCorrection.srt(revised)))
    }
}
