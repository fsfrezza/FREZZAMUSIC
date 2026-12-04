package com.frezzamusic.app.data

import org.jsoup.Jsoup
import java.io.IOException
import java.util.Locale

internal data class DriveEntry(val id: String, val name: String, val folder: Boolean)

/** Public folder listing only; never treats a login/error page as an empty catalog. */
internal object DriveFolderParser {
    fun parse(html: String, requireCompleteListing: Boolean = true): List<DriveEntry> {
        val doc = Jsoup.parse(html)
        if (doc.selectFirst("body.flip-embedded #flip-contents .flip-entries") == null) {
            throw IOException("A pasta não forneceu uma listagem pública válida.")
        }
        val rows = doc.select(".flip-entry")
        // Embedded views do not expose a documented pagination contract.
        if (requireCompleteListing && rows.size >= 100) throw IOException("Pasta grande demais para confirmar a listagem completa.")
        return rows.map { row ->
            val id = row.id().removePrefix("entry-")
            val name = row.selectFirst(".flip-entry-title")?.text().orEmpty()
            val href = row.selectFirst(".flip-entry-info a")?.attr("href").orEmpty()
            if (!id.matches(Regex("[A-Za-z0-9_-]+")) || name.isBlank() ||
                !href.startsWith("https://drive.google.com/")) throw IOException("Item inválido na pasta pública.")
            DriveEntry(id, name, href.contains("/drive/folders/"))
        }.distinctBy { it.id }.sortedWith(compareBy<DriveEntry> { number(it.name) }.thenBy { it.name.lowercase(Locale.ROOT) })
    }

    private fun number(name: String) = Regex("^\\s*(\\d+)").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: Int.MAX_VALUE
    private val datePrefix = Regex("^\\s*([0-9]{8})\\s*[-–—]\\s+\\S")

    fun albumDate(name: String): String? {
        val digits = datePrefix.find(name)?.groupValues?.get(1) ?: return null
        return runCatching {
            java.time.LocalDate.parse(digits, java.time.format.DateTimeFormatter.BASIC_ISO_DATE)
                .takeIf { it.year > 0 }?.toString()
        }.getOrNull()
    }

    fun displayTitle(name: String) = name.replace(Regex("^\\s*\\d+\\s*(?:[-.–—]\\s*|\\s+)"), "").trim()

    fun subfolder(entries: List<DriveEntry>, name: String): DriveEntry? {
        val matches = entries.filter { it.folder && it.name.trim().equals(name, ignoreCase = true) }
        if (matches.size > 1) throw IOException("Pasta duplicada: $name")
        return matches.singleOrNull()
    }

    fun album(folder: DriveEntry, files: List<DriveEntry>, previous: RawAlbum?): RawAlbum {
        val tracks = files.filter { !it.folder && it.name.endsWith(".mp3", ignoreCase = true) }
        val images = files.filter { !it.folder && it.name.substringAfterLast('.', "").lowercase(Locale.ROOT) in setOf("png", "jpg", "jpeg", "webp") }
        val pngs = images.filter { it.name.endsWith(".png", ignoreCase = true) }
        val candidates = pngs.ifEmpty { images }
        val cover = images.firstOrNull { Regex("(?iu)\\s[-–—]\\scapa\\.[^.]+$").containsMatchIn(it.name) }
            ?: candidates.firstOrNull { it.name.contains("capa", true) || it.name.contains("cover", true) || it.name.contains("front", true) }
            ?: candidates.firstOrNull()
        return RawAlbum(previous?.id ?: "drive:${folder.id}", displayTitle(folder.name), folder.id, cover?.id, tracks.map { it.id to it.name }, folderDate = albumDate(folder.name))
    }
}
