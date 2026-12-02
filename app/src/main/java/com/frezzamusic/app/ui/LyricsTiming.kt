package com.frezzamusic.app.ui

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.frezzamusic.app.data.SubtitleCue
import com.frezzamusic.app.data.SubtitleFormat
import com.frezzamusic.app.data.SungSections
import com.frezzamusic.app.model.Track
import androidx.compose.material3.LinearProgressIndicator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.security.MessageDigest
import java.util.Locale

@Composable
internal fun LyricsPlaybackPosition(
    track: Track,
    language: String,
    position: Long,
    cues: List<SubtitleCue>,
    audioUri: suspend (Track) -> String,
    sendCorrection: (suspend (List<SubtitleCue>, Long) -> Unit)? = null,
    content: @Composable (List<SubtitleCue>, Long, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("lyrics_timing", 0) }
    val key = listOf(track.source.name, track.remoteFileId ?: track.uri, track.durationMs, language)
        .joinToString("|")
    var savedOffset by remember(key) { mutableLongStateOf(preferences.getLong(key, 0)) }
    val timingKey = remember(key, cues) {
        val digest = MessageDigest.getInstance("SHA-256")
        for (cue in cues) {
            val bytes = cue.text.toByteArray()
            digest.update(java.nio.ByteBuffer.allocate(4).putInt(bytes.size).array())
            digest.update(bytes)
        }
        "$key|verses|" + digest.digest().joinToString("") { "%02x".format(it) }
    }
    var savedCues by remember(timingKey, cues) {
        mutableStateOf(preferences.getString(timingKey, null)?.let { saved ->
            val times = saved.split(",").mapNotNull(String::toLongOrNull)
            if (times.size != cues.size * 2) null else cues.mapIndexed { index, cue ->
                cue.copy(startMs = times[index * 2], endMs = times[index * 2 + 1])
            }
        })
    }
    var draftCues by remember(timingKey, cues) { mutableStateOf<List<SubtitleCue>?>(null) }
    var selectedVerse by remember(timingKey) { mutableIntStateOf(0) }
    var analyzing by remember(timingKey) { mutableStateOf(false) }
    var status by remember(timingKey) { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    var analysisJob by remember(timingKey, cues) { mutableStateOf<Job?>(null) }
    DisposableEffect(timingKey, cues) {
        onDispose { analysisJob?.cancel() }
    }
    var editing by remember(key) { mutableStateOf(false) }
    var draftOffset by remember(key) { mutableLongStateOf(0) }

    val adjustedPosition = position + if (editing) draftOffset else savedOffset
    val activeCues = (if (editing) draftCues else savedCues) ?: cues
    content(activeCues, adjustedPosition) {
        draftCues = savedCues
        status = null
        selectedVerse = SubtitleFormat.current(activeCues, adjustedPosition).coerceAtLeast(0)
        draftOffset = savedOffset
        editing = true
    }
    if (editing) AlertDialog(
        onDismissRequest = { if (!analyzing) editing = false },
        title = { Text("Sincronizar letra") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(activeCues.getOrNull(SubtitleFormat.current(activeCues, adjustedPosition))?.text
                    .orEmpty().ifBlank { "Aguardando o próximo verso…" })
                TextButton(enabled = !analyzing && cues.any { it.text.isNotBlank() }, onClick = {
                    analyzing = true
                    status = null
                    val offset = draftOffset
                    val baseline = activeCues
                    analysisJob = scope.launch {
                        try {
                            val sections = SungSections.detect(context, audioUri(track))
                            val suggestion = SungSections.align(baseline, sections, offset)
                            if (suggestion != null) draftCues = suggestion
                            status = if (suggestion == null) "Poucas pausas compatíveis. Os tempos foram mantidos."
                                else "Sugestão pronta. Ouça a prévia e ajuste os versos se precisar."
                        } catch (error: CancellationException) {
                            throw error
                        } catch (_: Exception) {
                            status = "Não foi possível analisar o áudio desta faixa."
                        } finally {
                            analyzing = false
                        }
                    }
                }) { Text("Sincronizar parte cantada (por pausas)") }
                if (analyzing) LinearProgressIndicator(Modifier.fillMaxWidth())
                status?.let { Text(it) }
                if (sendCorrection != null) TextButton(
                    enabled = !analyzing && (activeCues != cues || draftOffset != 0L),
                    onClick = {
                        analyzing = true
                        status = "Preparando os SRTs de todos os idiomas…"
                        val offset = draftOffset
                        analysisJob = scope.launch {
                            try {
                                sendCorrection(activeCues, offset)
                                status = "Confira os anexos e confirme o envio no aplicativo de e-mail."
                            } catch (error: CancellationException) {
                                throw error
                            } catch (_: Exception) {
                                status = "Não foi possível preparar todos os SRTs. Tente novamente."
                            } finally {
                                analyzing = false
                            }
                        }
                    }
                ) { Text("Enviar correção para FREZZAMUSIC") }
                if (draftCues != null && activeCues.isNotEmpty()) {
                    val verse = selectedVerse.coerceIn(activeCues.indices)
                    val cue = activeCues[verse]
                    Text("${verse + 1}/${activeCues.size} · ${cue.text}", maxLines = 2)
                    Row {
                        TextButton(enabled = !analyzing && verse > 0, onClick = { selectedVerse-- }) { Text("Anterior") }
                        TextButton(enabled = !analyzing && verse < activeCues.lastIndex, onClick = { selectedVerse++ }) { Text("Próximo") }
                    }
                    Row {
                        for (delta in listOf(-250L, 250L)) {
                            TextButton(enabled = !analyzing, onClick = {
                                val minimum = activeCues.getOrNull(verse - 1)?.startMs?.plus(1) ?: 0
                                val maximum = activeCues.getOrNull(verse + 1)?.startMs?.minus(1) ?: Long.MAX_VALUE
                                if (minimum <= maximum) {
                                    val start = (cue.startMs + delta).coerceIn(minimum, maximum)
                                    val end = if (cue.endMs == Long.MAX_VALUE) cue.endMs else cue.endMs + start - cue.startMs
                                    draftCues = activeCues.toMutableList().apply { this[verse] = cue.copy(startMs = start, endMs = end) }
                                }
                            }) { Text(if (delta < 0) "Verso −0,25 s" else "Verso +0,25 s") }
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { draftOffset -= 250 }, enabled = !analyzing && draftOffset > -30_000) {
                        Text("Atrasar")
                    }
                    Text(String.format(Locale.forLanguageTag("pt-BR"), "%+.2f s", draftOffset / 1000.0))
                    TextButton(onClick = { draftOffset += 250 }, enabled = !analyzing && draftOffset < 30_000) {
                        Text("Adiantar")
                    }
                }
                TextButton(enabled = !analyzing, onClick = { draftOffset = 0; draftCues = null }) {
                    Text(if (language == "embedded") "Usar tempos originais" else "Usar tempos do Drive")
                }
            }
        },
        confirmButton = {
            TextButton(enabled = !analyzing, onClick = {
                savedCues = draftCues
                savedOffset = draftOffset
                preferences.edit().apply {
                    val revised = savedCues
                    if (revised == null) remove(timingKey)
                    else putString(timingKey, revised.joinToString(",") { "${it.startMs},${it.endMs}" })
                    if (savedOffset == 0L) remove(key) else putLong(key, savedOffset)
                }.apply()
                editing = false
            }) { Text("Salvar neste dispositivo") }
        },
        dismissButton = { TextButton(onClick = { analysisJob?.cancel(); editing = false }) { Text("Cancelar") } }
    )
}
