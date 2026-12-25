package de.carnager.biker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.layout.size
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.platform.LocalContext
import androidx.core.location.LocationListenerCompat
import androidx.core.content.edit
import kotlinx.coroutines.delay

data class Place(val position: Position, val name: String) : java.io.Serializable

class Places(context: Context) {
    private val prefs = context.getSharedPreferences("places", Context.MODE_PRIVATE)
    private fun key(point: Position) = "${point.lon},${point.lat}"
    fun load(): List<Place> = prefs.all.mapNotNull { (key, name) ->
        val coords = key.split(',')
        if (coords.size != 2 || name !is String) return@mapNotNull null
        val point = Position(coords[0].toDoubleOrNull() ?: return@mapNotNull null,
            coords[1].toDoubleOrNull() ?: return@mapNotNull null)
        Place(point, name).takeIf { point.lat in -85.051128..85.051128 && point.lon in -180.0..180.0 }
    }.sortedBy { it.name.lowercase() }

    fun save(point: Position, name: String?) {
        prefs.edit { putString(key(point), name) }
    }
}

@Composable
fun EditPlace(place: Place, saved: Boolean, dismiss: () -> Unit, save: (String?) -> Unit) {
    var name by rememberSaveable { mutableStateOf(place.name) }
    AlertDialog(onDismissRequest = dismiss,
        title = { Text(if (saved) "Lesezeichen bearbeiten" else "Lesezeichen speichern") },
        text = {
            androidx.compose.foundation.layout.Column {
                OutlinedTextField(name, { name = it.take(80) }, singleLine = true,
                    label = { Text("Name") })
                if (saved) TextButton(onClick = { save(null) }) { Text("Lesezeichen entfernen") }
            }
        },
        confirmButton = {
            TextButton(onClick = { save(name.trim()) }, enabled = name.isNotBlank()) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text("Abbrechen") } })
}

@Composable
fun CurrentPosition(iconOnly:Boolean=false, automatic:Boolean=false, choose: (Position) -> Unit) {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(LocationManager::class.java) }
    var waiting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            message = "Genauer Standort fehlt. Wähle eine Adresse oder einen Kartenpunkt."
        else if (!manager.isProviderEnabled(LocationManager.GPS_PROVIDER))
            message = "Bitte GPS aktivieren."
        else waiting = true
    }
    val latestChoose by rememberUpdatedState(choose)
    // Only use an existing grant automatically, and only after destination selection.
    LaunchedEffect(Unit) {
        if (automatic && context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED &&
            manager.isProviderEnabled(LocationManager.GPS_PROVIDER)) waiting=true
    }
    if (waiting) {
        LaunchedEffect(Unit) {
            delay(20000)
            waiting = false
            message = "Kein genauer GPS-Empfang. Versuche es im Freien."
        }
        DisposableEffect(Unit) {
            val listener = LocationListenerCompat { location ->
                if (!waiting || !location.hasAccuracy() || location.accuracy > 40 ||
                    SystemClock.elapsedRealtime() - location.elapsedRealtimeNanos / 1_000_000 > 5000)
                    return@LocationListenerCompat
                waiting = false
                val point = Position(location.longitude, location.latitude)
                if (point.lat in -85.051128..85.051128) latestChoose(point)
                else message = "Dein Standort liegt außerhalb der Kartenprojektion."
            }
            if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                try {
                    manager.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { listener.onLocationChanged(it) }
                    if (waiting) manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener)
                } catch (_: SecurityException) {
                    waiting=false
                    message="Standort nicht verfügbar. Bitte Start wählen."
                }
            }
            onDispose { manager.removeUpdates(listener) }
        }
    }
    val locate:()->Unit = {
        message = null
        if (waiting) waiting = false else permission.launch(arrayOf(
            Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }
    if(iconOnly) {
        IconButton(onClick=locate,modifier=Modifier.semantics {
            contentDescription=if(waiting) "Standortsuche abbrechen" else "Auf meinen Standort zentrieren"
        }) {
            if(waiting) CircularProgressIndicator(Modifier.size(21.dp),strokeWidth=2.dp)
            else Glyph(Symbol.Locate,23.dp,forest)
        }
        LaunchedEffect(message) {
            message?.let { android.widget.Toast.makeText(context,it,android.widget.Toast.LENGTH_LONG).show() }
        }
        return
    }
    TextButton(onClick=locate) {
        if(!waiting) Glyph(Symbol.Start)
        Text(if (waiting) "GPS wird gesucht · Abbrechen" else "  Mein Standort")
    }
    message?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
}
