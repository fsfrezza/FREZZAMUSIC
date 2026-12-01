package com.frezzamusic.app.ui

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
import com.frezzamusic.app.model.Track
import java.util.Locale

@Composable
internal fun LyricsPlaybackPosition(
    track: Track,
    language: String,
    position: Long,
    currentLine: (Long) -> String?,
    content: @Composable (Long, () -> Unit) -> Unit
) {
    val context = LocalContext.current
    val preferences = remember(context) { context.getSharedPreferences("lyrics_timing", 0) }
    val key = listOf(track.source.name, track.remoteFileId ?: track.uri, track.durationMs, language)
        .joinToString("|")
    var savedOffset by remember(key) { mutableLongStateOf(preferences.getLong(key, 0)) }
    var editing by remember(key) { mutableStateOf(false) }
    var draftOffset by remember(key) { mutableLongStateOf(0) }

    val adjustedPosition = position + if (editing) draftOffset else savedOffset
    content(adjustedPosition) {
        draftOffset = savedOffset
        editing = true
    }
    if (editing) AlertDialog(
        onDismissRequest = { editing = false },
        title = { Text("Sincronizar letra") },
        text = {
            Column {
                Text(currentLine(adjustedPosition).orEmpty().ifBlank { "Aguardando o próximo verso…" })
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { draftOffset -= 250 }, enabled = draftOffset > -30_000) {
                        Text("Atrasar")
                    }
                    Text(String.format(Locale.forLanguageTag("pt-BR"), "%+.2f s", draftOffset / 1000.0))
                    TextButton(onClick = { draftOffset += 250 }, enabled = draftOffset < 30_000) {
                        Text("Adiantar")
                    }
                }
                TextButton(onClick = { draftOffset = 0 }) {
                    Text(if (language == "embedded") "Usar tempos originais" else "Usar tempos do Drive")
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                savedOffset = draftOffset
                preferences.edit().apply {
                    if (savedOffset == 0L) remove(key) else putLong(key, savedOffset)
                }.apply()
                editing = false
            }) { Text("Salvar neste dispositivo") }
        },
        dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancelar") } }
    )
}
