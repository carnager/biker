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
    var progress by remember { mutableStateOf(str(R.string.download_running)) }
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
            Text(str(R.string.map_missing), style = MaterialTheme.typography.titleMedium)
            Text(towns?.label(area.tile).orEmpty().ifBlank { area.title }, style = MaterialTheme.typography.bodyMedium)
            val size = listOf(area).typicalMegabytes()
            Text(when {
                failed -> str(R.string.download_error_check)
                loading -> progress
                else -> str(R.string.map_size,size)
            }, style = MaterialTheme.typography.bodySmall)
            if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = dismiss) { Text(if (loading) str(R.string.cancel) else str(R.string.later)) }
                if (!loading) Button(onClick = { failed = false; loading = true }) {
                    Text(if (failed) str(R.string.retry) else str(R.string.download))
                }
            }
        }
    }
}

