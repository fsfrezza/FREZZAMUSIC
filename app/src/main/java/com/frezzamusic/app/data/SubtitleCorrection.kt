package com.frezzamusic.app.data

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.frezzamusic.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToLong

internal object SubtitleCorrection {
    fun corrected(
        original: List<SubtitleCue>,
        edited: List<SubtitleCue>,
        offset: Long,
        translated: List<SubtitleCue>
    ): List<SubtitleCue> {
        require(original.size == edited.size && original.isNotEmpty())
        val points = original.zip(edited).flatMap { (before, after) ->
            listOf(before.startMs to (after.startMs - offset), before.endMs to (after.endMs - offset))
        }.sortedBy { it.first }
        val anchors = mutableListOf<Pair<Long, Long>>()
        for (point in points) {
            val previous = anchors.lastOrNull()
            if (previous == null || point.first > previous.first && point.second >= previous.second) {
                anchors += point
            }
        }
        fun map(time: Long): Long {
            val nextIndex = anchors.binarySearchBy(time) { it.first }
            if (nextIndex >= 0) return anchors[nextIndex].second
            val right = -nextIndex - 1
            if (right == 0 || right == anchors.size) {
                val nearest = if (right == 0) anchors.first() else anchors.last()
                return time + nearest.second - nearest.first
            }
            val (x0, y0) = anchors[right - 1]
            val (x1, y1) = anchors[right]
            return y0 + ((time - x0).toDouble() / (x1 - x0) * (y1 - y0)).roundToLong()
        }
        return translated.map { cue ->
            val start = map(cue.startMs).coerceAtLeast(0)
            cue.copy(startMs = start, endMs = map(cue.endMs).coerceAtLeast(start + 1))
        }
    }

    fun followReference(
        original: List<SubtitleCue>,
        edited: List<SubtitleCue>,
        offset: Long,
        translation: List<SubtitleCue>
    ): List<SubtitleCue> {
        if (translation.size != edited.size) return corrected(original, edited, offset, translation)
        return translation.zip(edited) { cue, timing ->
            val start = (timing.startMs - offset).coerceAtLeast(0)
            cue.copy(startMs = start, endMs = (timing.endMs - offset).coerceAtLeast(start + 1))
        }
    }

    fun forExport(
        original: List<SubtitleCue>,
        edited: List<SubtitleCue>,
        offset: Long,
        translation: List<SubtitleCue>
    ): List<SubtitleCue> {
        require(original.size == edited.size && original.isNotEmpty() && translation.isNotEmpty())
        if (translation.size == edited.size) return followReference(original, edited, offset, translation)

        // Use the unedited times to match translations with different line breaks.
        fun distance(first: SubtitleCue, second: SubtitleCue): Long {
            val overlap = minOf(first.endMs, second.endMs) - maxOf(first.startMs, second.startMs)
            return -overlap
        }

        val grouped = List(original.size) { mutableListOf<String>() }
        for (cue in translation) {
            val index = original.indices.minBy { distance(original[it], cue) }
            grouped[index] += cue.text
        }
        val aligned = original.mapIndexed { index, cue ->
            val text = grouped[index].joinToString("\n").ifEmpty {
                translation.minBy { distance(cue, it) }.text
            }
            cue.copy(text = text)
        }
        return followReference(original, edited, offset, aligned)
    }

    fun writeArchive(file: File, subtitles: Map<String, List<SubtitleCue>>) {
        ZipOutputStream(file.outputStream().buffered()).use { zip ->
            for ((filename, cues) in subtitles) {
                zip.putNextEntry(ZipEntry(filename))
                zip.write(srt(cues).toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
    }

    private fun stamp(ms: Long) = String.format(Locale.ROOT, "%02d:%02d:%02d,%03d",
        ms / 3_600_000, ms / 60_000 % 60, ms / 1000 % 60, ms % 1000)

    fun srt(cues: List<SubtitleCue>) = cues.mapIndexed { index, cue ->
        "${index + 1}\n${stamp(cue.startMs)} --> ${stamp(cue.endMs)}\n${cue.text}\n"
    }.joinToString("\n")

    suspend fun email(
        context: Context, track: Track, subtitles: List<OnlineSubtitle>, selected: OnlineSubtitle,
        original: List<SubtitleCue>, edited: List<SubtitleCue>, offset: Long
    ): Intent = withContext(Dispatchers.IO) {
        val latest = OnlineSubtitles.available(track)
        val languages = (latest + subtitles).distinctBy { it.language }
        check(languages.any { it.language == selected.language })
        val root = File(context.cacheDir, "subtitle-corrections")
        val now = System.currentTimeMillis()
        root.listFiles()?.filter { now - it.lastModified() > 7 * 86_400_000L }?.forEach { it.deleteRecursively() }
        val directory = File(root, UUID.randomUUID().toString())
        check(directory.mkdirs())
        try {
            val title = track.title.replace(Regex("[^\\p{L}\\p{N} .()_-]"), "_").take(140)
            val entries = languages.associate { subtitle ->
                val target = if (subtitle.language == selected.language) edited else OnlineSubtitles.load(subtitle)
                val revised = forExport(original, edited, offset, target)
                val marker = if (subtitle.original) "_original_" else "_"
                "$title$marker${subtitle.language}.srt" to revised
            }
            val archive = File(directory, "${title}_legendas.zip")
            writeArchive(archive, entries)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", archive)
            Intent(Intent.ACTION_SEND).apply {
                type = "application/zip"
                putExtra(Intent.EXTRA_EMAIL, arrayOf("bandasolasias@gmail.com"))
                putExtra(Intent.EXTRA_SUBJECT, "Correção de sincronização: ${track.title}")
                putExtra(Intent.EXTRA_TEXT, "${track.artist} — ${track.album}\nFaixa: ${track.title}\nLegendas SRT no ZIP anexo para revisão.")
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newUri(context.contentResolver, "Legendas SRT", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } catch (error: Exception) {
            directory.deleteRecursively()
            throw error
        }
    }
}
