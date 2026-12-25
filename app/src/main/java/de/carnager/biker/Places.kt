package de.carnager.biker

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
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
    Prompt(if (saved) "Lesezeichen bearbeiten" else "Lesezeichen speichern",dismiss,
        confirm = { Button(onClick = { save(name.trim()) }, enabled = name.isNotBlank()) { Text("Speichern") } },
        cancel = {
            if (saved) TextButton(onClick = { save(null) },colors=ButtonDefaults.textButtonColors(contentColor=bikerColors.error)) { Text("Löschen") }
            TextButton(onClick = dismiss) { Text("Abbrechen") }
        }) {
        OutlinedTextField(name, { name = it.take(80) }, singleLine = true, shape = RoundedCornerShape(16.dp),
            label = { Text("Name") })
    }
}

private fun LocationManager.sources()=buildList {
    if(Build.VERSION.SDK_INT>=31) add(LocationManager.FUSED_PROVIDER)
    add(LocationManager.GPS_PROVIDER)
    add(LocationManager.NETWORK_PROVIDER)
}.filter { it in allProviders && isProviderEnabled(it) }

@Composable
fun CurrentPosition(iconOnly:Boolean=false, automatic:Boolean=false, choose: (Position) -> Unit) {
    val context = LocalContext.current
    val manager = remember { context.getSystemService(LocationManager::class.java) }
    var waiting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var best by remember { mutableStateOf<Location?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            message = "Genauer Standort fehlt. Wähle eine Adresse oder einen Kartenpunkt."
        else if (manager.sources().isEmpty())
            message = "Bitte Standort in den Einstellungen aktivieren."
        else waiting = true
    }
    val latestChoose by rememberUpdatedState(choose)
    // Only use an existing grant automatically, and only after destination selection.
    LaunchedEffect(Unit) {
        if (automatic && context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED &&
            manager.sources().isNotEmpty()) waiting=true
    }
    if (waiting) {
        LaunchedEffect(Unit) {
            // Good enough to plan indoors. Navigation still insists on accurate GPS.
            delay(6000)
            for(round in 0..13) {
                val fallback=best
                if(fallback!=null) {
                    waiting=false
                    message="Ungefährer Standort · ±${fallback.accuracy.toInt()} m"
                    latestChoose(Position(fallback.longitude,fallback.latitude))
                    return@LaunchedEffect
                }
                delay(1000)
            }
            waiting = false
            message = "Kein Standort gefunden. Adresse eingeben oder lange auf die Karte drücken."
        }
        DisposableEffect(Unit) {
            val listener = LocationListenerCompat { location ->
                val age=SystemClock.elapsedRealtime() - location.elapsedRealtimeNanos / 1_000_000
                if (!waiting || !location.hasAccuracy() || age>120_000) return@LocationListenerCompat
                if (location.accuracy > 40 || age>15_000) {
                    if(location.accuracy<=300 && location.latitude in -85.0..85.0 &&
                        best?.let { it.accuracy<=location.accuracy }!=true) best=location
                    return@LocationListenerCompat
                }
                waiting = false
                val point = Position(location.longitude, location.latitude)
                if (point.lat in -85.051128..85.051128) latestChoose(point)
                else message = "Dein Standort liegt außerhalb der Kartenprojektion."
            }
            if (context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                try {
                    best=null
                    val sources=manager.sources()
                    for(source in sources) manager.getLastKnownLocation(source)?.let { listener.onLocationChanged(it) }
                    if (waiting) for(source in sources) manager.requestLocationUpdates(source, 1000L, 0f, listener)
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
            else Glyph(Symbol.Locate,23.dp,accent)
        }
        LaunchedEffect(message) {
            message?.let { android.widget.Toast.makeText(context,it,android.widget.Toast.LENGTH_LONG).show() }
        }
        return
    }
    TextButton(onClick=locate) {
        if(waiting) CircularProgressIndicator(Modifier.size(18.dp),strokeWidth=2.dp) else Glyph(Symbol.Start)
        Spacer(Modifier.width(10.dp))
        Text(if (waiting) "GPS wird gesucht · Abbrechen" else "Mein Standort")
    }
    message?.let { Text(it, Modifier.padding(horizontal=12.dp), style = MaterialTheme.typography.bodySmall) }
}
