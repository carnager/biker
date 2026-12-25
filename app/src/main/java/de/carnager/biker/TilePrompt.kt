package de.carnager.biker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException

@Composable
fun TilePrompt(area: Area, towns: Towns?, modifier: Modifier, dismiss: () -> Unit,
               install: suspend ((String) -> Unit) -> Unit) {
    var loading by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("Download läuft …") }
    if (loading) LaunchedEffect(Unit) {
        try {
            install { progress = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("Biker", "Kartendownload fehlgeschlagen", e)
            failed = true
            loading = false
        }
    }
    Surface(modifier, shape = RoundedCornerShape(18.dp), color = bikerColors.surface, contentColor = bikerColors.onSurface, shadowElevation = 6.dp) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
            Text("Offline-Karte fehlt", style = MaterialTheme.typography.titleMedium)
            Text(towns?.label(area.tile).orEmpty().ifBlank { area.title }, style = MaterialTheme.typography.bodyMedium)
            val size = listOf(area).typicalMegabytes()
            Text(when {
                failed -> "Download fehlgeschlagen. Verbindung und Speicher prüfen."
                loading -> progress
                else -> "Etwa $size MB · danach ohne Netz nutzbar"
            }, style = MaterialTheme.typography.bodySmall)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = dismiss) { Text(if (loading) "Abbrechen" else "Später") }
                if (!loading) Button(onClick = { failed = false; loading = true }) {
                    Text(if (failed) "Erneut versuchen" else "Herunterladen")
                }
            }
        }
    }
}

