package com.frezzamusic.app.data

import java.io.File
import java.util.zip.ZipFile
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

    @Test fun archiveContainsEveryLanguageWithIdenticalTimecodesDespiteDifferentLineBreaks() {
        val original = listOf(SubtitleCue(1000, 2000, "First"), SubtitleCue(3000, 4000, "Second"))
        val edited = listOf(SubtitleCue(500, 2500, "First"), SubtitleCue(3900, 5000, "Second"))
        val translations = mapOf(
            "Faixa_original_en.srt" to edited,
            "Faixa_pt.srt" to listOf(SubtitleCue(1000, 4000, "Primeira e segunda")),
            "Faixa_es.srt" to listOf(
                SubtitleCue(1000, 1450, "Pri"), SubtitleCue(1450, 2000, "mera"),
                SubtitleCue(3000, 4000, "Segunda")
            )
        )
        val file = File.createTempFile("subtitle-correction", ".zip")
        try {
            SubtitleCorrection.writeArchive(file, translations.mapValues { (_, cues) ->
                SubtitleCorrection.forExport(original, edited, 750, cues)
            })
            ZipFile(file).use { zip ->
                assertEquals(translations.keys, zip.entries().asSequence().map { it.name }.toSet())
                val exported = translations.keys.associateWith { name ->
                    zip.getInputStream(zip.getEntry(name)).bufferedReader(Charsets.UTF_8).use {
                        SubtitleFormat.parse(it.readText())
                    }
                }
                for (cues in exported.values) {
                    assertEquals(listOf(0L to 1750L, 3150L to 4250L), cues.map { it.startMs to it.endMs })
                }
                assertEquals(listOf("Primeira e segunda", "Primeira e segunda"), exported.getValue("Faixa_pt.srt").map { it.text })
                assertEquals(listOf("Pri\nmera", "Segunda"), exported.getValue("Faixa_es.srt").map { it.text })
            }
        } finally {
            file.delete()
        }
    }
}
