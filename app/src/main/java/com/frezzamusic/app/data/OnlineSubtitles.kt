package com.frezzamusic.app.data

import com.frezzamusic.app.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.TimeUnit

// These Drive files were previously labeled en. Keep their existing local timing keys after the language correction.
private val originalSubtitlesPreviouslyLabeledEnglish = setOf(
    "12P7gcOABkhqRYH2qxrO_Kaj7pkGI0ydV",
    "1hP773kou4gIwSV8HG6o0o3rZU5xEGdjz",
    "1EPK4_q_FEz_Nkg9gYLiJME11JPL_ATm9",
    "1s892OgGjCsw1KD5KtqGfVNSNMWR-y2x7",
    "1L-R5j53RF6Gh3BpmhfWHg_KV1gTLFcvM",
    "17gZcnTiHtwLEgUOwEcaHJkLU5jK18ty3",
    "1638KSgA1MVVEyEaznmrT7KsNs_tcVt95",
    "1FHZti_q9I74x6RnOvfRkIlCe1xkiPSUC",
    "19hcJn963VqQYUxiKBssbcx7gQHhEEGUq",
    "13cAVEXw_gSWYVkAqWPNgCuZ1kEWorQZL",
    "1F8R4Sy7ITQE4Rk9gWTGfVBcB682KC0md",
    "1yL7RNkkci5lGD2OQKGRVqb9AviE6llRU",
    "1S6o5vFzwm9LX018SL4SLPNlebVkuDAOT"
)

internal data class SubtitleCue(val startMs: Long, val endMs: Long, val text: String)
internal data class OnlineSubtitle(val id: String, val language: String, val original: Boolean = false) {
    val timingLanguage: String get() = if (id in originalSubtitlesPreviouslyLabeledEnglish) "en" else language
    val label: String get() = Locale.forLanguageTag(language).getDisplayName(Locale("pt", "BR")).replaceFirstChar { it.titlecase() }
}
internal object SubtitleFormat {
    private val stamp = Regex("(\\d{1,3}):(\\d{2}):(\\d{2})[,.](\\d{1,3})")
    fun parse(srt: String): List<SubtitleCue> = srt.removePrefix("\uFEFF").replace("\r\n", "\n").replace('\r', '\n')
        .split(Regex("\n[ \\t]*\n")).mapNotNull { block ->
            val lines = block.lines()
            val index = lines.indexOfFirst { "-->" in it }
            if (index < 0) return@mapNotNull null
            val times = stamp.findAll(lines[index]).toList()
            if (times.size != 2) return@mapNotNull null
            fun ms(i: Int): Long = times[i].groupValues.let { (it[1].toLong()*3600 + it[2].toLong()*60 + it[3].toLong())*1000 + it[4].padEnd(3, '0').toLong() }
            val text = lines.drop(index + 1).joinToString("\n").replace(Regex("<[^>]+>"), "").trim()
            val start = ms(0); val end = ms(1)
            if (end <= start || text.isEmpty()) null else SubtitleCue(start, end, text)
        }.sortedBy { it.startMs }
    fun current(cues: List<SubtitleCue>, position: Long) = cues.indexOfLast { position >= it.startMs && position < it.endMs }
    fun key(name: String): String = Normalizer.normalize(DriveFolderParser.displayTitle(name), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT).replace(Regex("[^\\p{L}\\p{N}]"), "")
    fun identify(name: String, title: String, id: String): OnlineSubtitle? {
        match(name, title)?.let { return OnlineSubtitle(id, it) }
        val originalName = name.replace(Regex("(?i)[_. -]original(?=[_. -][a-z]{2,3}(?:[-_][a-z]{2})?\\.srt$)"), "")
        if (originalName == name) return null
        return match(originalName, title)?.let { OnlineSubtitle(id, it, original = true) }
    }
    private val languageTag = Regex("(?i)[a-z]{2,3}(?:[-_][a-z]{2})?")

    fun match(name: String, title: String): String? {
        if (!name.endsWith(".srt", ignoreCase = true)) return null
        val stem = name.dropLast(4)
        val trackKey = key(title)
        return stem.indices.asSequence()
            .filter { stem[it] in "_. -–—" }
            .mapNotNull { separator ->
                val language = stem.substring(separator + 1)
                if (languageTag.matches(language) && key(stem.substring(0, separator)) == trackKey) {
                    language.replace('_', '-').lowercase(Locale.ROOT).let { if (it == "in") "hi" else it }
                } else null
            }.firstOrNull()
    }
}

/** Resolve on each song opening so newly added languages and albums appear without an APK update. */
internal object OnlineSubtitles {
    private val roots = mapOf("solasias" to "1kyt6f3sMsG9oPCpxG-mNDVcp8V4jlNHm")
    private val client = OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(25, TimeUnit.SECONDS).callTimeout(30, TimeUnit.SECONDS).build()
    private fun read(url: String, limit: Long): String {
        client.newCall(Request.Builder().url(url).header("Cache-Control", "no-cache").build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Não foi possível carregar as legendas.")
            val bytes = response.body?.byteStream()?.use { input ->
                val output = java.io.ByteArrayOutputStream()
                val buffer = ByteArray(8192)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    output.write(buffer, 0, count)
                    if (output.size() > limit) throw IOException("Arquivo de legendas grande demais.")
                }
                output.toByteArray() } ?: throw IOException("Resposta vazia.")
            if (bytes.size > limit) throw IOException("Arquivo de legendas grande demais.")
            val text = bytes.toString(Charsets.UTF_8)
            if (text.trimStart().startsWith("<!DOCTYPE", true) || text.trimStart().startsWith("<html", true)) {
                if (!url.contains("embeddedfolderview")) throw IOException("A legenda não está disponível publicamente.")
            }
            return text
        }
    }
    private fun list(id: String, requireCompleteListing: Boolean = true) = DriveFolderParser.parse(
        read("https://drive.google.com/embeddedfolderview?id=$id&hl=pt-BR", 2*1024*1024L),
        requireCompleteListing = requireCompleteListing
    )
    suspend fun available(track: Track): List<OnlineSubtitle> = withContext(Dispatchers.IO) {
        val folderId = if (track.artist.equals("theFrezza", ignoreCase = true)) {
            val albumId = track.folder?.takeIf { it.matches(Regex("[A-Za-z0-9_-]+")) }
                ?: return@withContext emptyList()
            DriveFolderParser.subfolder(list(albumId), "Legendas")?.id
                ?: return@withContext emptyList()
        } else {
            val root = roots[track.artist.lowercase(Locale.ROOT)] ?: return@withContext emptyList()
            val folders = list(root).filter { it.folder && SubtitleFormat.key(it.name) == SubtitleFormat.key(track.album) }
            folders.singleOrNull()?.id ?: return@withContext emptyList()
        }
        list(folderId, requireCompleteListing = false).filter { !it.folder }
            .mapNotNull { file -> SubtitleFormat.identify(file.name, track.title, file.id) }
            .sortedWith(compareByDescending<OnlineSubtitle> { it.original }.thenBy { it.label }).distinctBy { it.language }
    }
    suspend fun load(subtitle: OnlineSubtitle): List<SubtitleCue> = withContext(Dispatchers.IO) {
        SubtitleFormat.parse(read("https://drive.google.com/uc?export=download&id=${subtitle.id}", 1024*1024L)).also {
            if (it.isEmpty()) throw IOException("A legenda não contém marcações SRT válidas.")
        }
    }
}
