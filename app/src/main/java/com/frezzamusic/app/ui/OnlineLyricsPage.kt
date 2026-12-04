package com.frezzamusic.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.ui.Alignment
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.frezzamusic.app.data.OnlineSubtitle
import com.frezzamusic.app.data.OnlineSubtitles
import com.frezzamusic.app.data.SubtitleCue
import com.frezzamusic.app.data.SubtitleFormat
import com.frezzamusic.app.data.SubtitleCorrection
import com.frezzamusic.app.model.Track
import kotlinx.coroutines.CancellationException
import java.util.Locale

@Composable internal fun LyricsPage(track: Track?, pos: Long, audioUri: suspend (Track) -> String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("subtitle_language", 0) }
    var languages by remember(track?.id) { mutableStateOf<List<OnlineSubtitle>>(emptyList()) }
    var selected by remember(track?.id) { mutableStateOf<OnlineSubtitle?>(null) }
    var cues by remember(track?.id, selected?.id) { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    val original = languages.firstOrNull { it.original }
    val reference = original ?: languages.firstOrNull()
    var referenceCues by remember(track?.id, reference?.id) { mutableStateOf<List<SubtitleCue>>(emptyList()) }
    var loadingReference by remember(track?.id, reference?.id) { mutableStateOf(false) }
    var errorReference by remember(track?.id, reference?.id) { mutableStateOf<String?>(null) }
    var loading by remember(track?.id) { mutableStateOf(false) }
    var error by remember(track?.id) { mutableStateOf<String?>(null) }
    var retry by remember(track?.id) { mutableIntStateOf(0) }
    var menu by remember { mutableStateOf(false) }
    LaunchedEffect(track?.id, retry) {
        val t = track ?: return@LaunchedEffect
        loading = true; error = null
        try {
            languages = OnlineSubtitles.available(t)
            val preferred = prefs.getString("language", null)
            selected = languages.firstOrNull { it.language == preferred }
                ?: languages.firstOrNull { it.original }
                ?: languages.firstOrNull { it.language.substringBefore('-') == (preferred ?: Locale.getDefault().language).substringBefore('-') }
                ?: languages.firstOrNull { it.language == "pt" } ?: languages.firstOrNull()
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Não foi possível consultar as legendas no Drive." }
        finally { loading = false }
    }
    LaunchedEffect(track?.id, selected?.id, retry) {
        val subtitle = selected ?: return@LaunchedEffect
        loading = true; error = null; cues = emptyList()
        try { cues = OnlineSubtitles.load(subtitle) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { error = "Não foi possível carregar esta legenda. Tente novamente." }
        finally { loading = false }
    }
    LaunchedEffect(track?.id, reference?.id, retry) {
        val source = reference ?: return@LaunchedEffect
        loadingReference = true
        errorReference = null
        try { referenceCues = OnlineSubtitles.load(source) }
        catch (error: CancellationException) { throw error }
        catch (_: Exception) { errorReference = "Não foi possível carregar a letra de referência." }
        finally { loadingReference = false }
    }
    fun label(subtitle: OnlineSubtitle): String = when {
        subtitle.original -> "Original · ${subtitle.label}"
        languages.any { it.original } -> "Tradução · ${subtitle.label}"
        else -> subtitle.label
    }
    Column(Modifier.fillMaxSize()) {
        if (languages.isNotEmpty()) Box(Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 4.dp), contentAlignment = Alignment.CenterEnd) {
          Box {
            OutlinedButton(onClick = { menu = true }, shape = RoundedCornerShape(50), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                Icon(Icons.Default.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text(selected?.let(::label).orEmpty(), style = MaterialTheme.typography.labelLarge)
                Icon(Icons.Default.ArrowDropDown, contentDescription = "Escolher idioma", modifier = Modifier.size(18.dp))
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                languages.forEach { language -> DropdownMenuItem(text = { Text(label(language)) }, onClick = {
                    selected = language; menu = false; prefs.edit().putString("language", language.language).apply()
                }) }
            }
        }
        }
        if (loading || loadingReference) LinearProgressIndicator(Modifier.fillMaxWidth())
        val message = error ?: errorReference
        if (message != null) {
            Text(message, Modifier.padding(16.dp))
            TextButton(onClick = { retry++ }) { Text("Tentar novamente") }
        }
        val subtitle = selected
        if (track != null && subtitle != null && cues.isNotEmpty()) {
            if (reference != null && referenceCues.isNotEmpty()) {
                LyricsPlaybackPosition(track, reference.timingLanguage, pos, referenceCues, audioUri, sendCorrection = { edited, offset ->
                    val email = SubtitleCorrection.email(context, track, languages, reference, referenceCues, edited, offset)
                    context.startActivity(android.content.Intent.createChooser(email, "Enviar correção por e-mail"))
                }) { activeCues, adjustedPosition, edit ->
                    TextButton(onClick = edit, modifier = Modifier.align(Alignment.End)) { Text("Sincronizar letra") }
                    val displayed = remember(activeCues, referenceCues, cues, reference.id, subtitle.id) {
                        when {
                            reference.id == subtitle.id -> activeCues
                            activeCues == referenceCues -> cues
                            else -> SubtitleCorrection.followReference(referenceCues, activeCues, 0L, cues)
                        }
                    }
                    val current = SubtitleFormat.current(displayed, adjustedPosition)
                    val focus = if (current >= 0) current else displayed.indexOfLast { it.startMs <= adjustedPosition }.coerceAtLeast(0)
                    key(track.id, subtitle.id) {
                        Box(Modifier.weight(1f)) { SyncedLyricsView(displayed.map { it.text }, current, focus) }
                    }
                }
            } else {
                val current = SubtitleFormat.current(cues, pos)
                Box(Modifier.weight(1f)) { SyncedLyricsView(cues.map { it.text }, current) }
            }
        } else if (!loading && (message == null || !track?.lrc.isNullOrBlank() || !track?.lyrics.isNullOrBlank())) Box(Modifier.weight(1f)) { LocalLyricsPage(track, pos, audioUri) }
    }
}
