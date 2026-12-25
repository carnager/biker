package de.carnager.biker

import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.core.content.edit
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import java.util.Locale

enum class Shortcut(val title: String) { HOME("Zuhause"), WORK("Arbeit") }
data class Journey(val start: Place, val end: Place, val profile: Profile, val stops: List<Place> = emptyList()) {
    val label get() = (listOf(start)+stops+end).joinToString(" → ") { it.name }
    fun sameAs(other: Journey) = start.position == other.start.position &&
        end.position == other.end.position && profile == other.profile &&
        stops.map { it.position } == other.stops.map { it.position }
}

fun List<Place>.withRecent(place: Place) =
    (listOf(place) + filterNot { it.position == place.position }).take(30)

private fun Place.json() = JSONArray().put(position.lon).put(position.lat).put(name)
private fun JSONArray.place() = Place(Position(getDouble(0), getDouble(1)), getString(2))

class Library(context: Context) {
    private val prefs = context.getSharedPreferences("library", Context.MODE_PRIVATE)
    private fun <T> read(key: String, decode: (JSONArray) -> T): List<T> {
        val array = JSONArray(prefs.getString(key, "[]")!!)
        return List(array.length()) { decode(array.getJSONArray(it)) }
    }

    private fun points(key: String) = read(key) { Position(it.getDouble(0),it.getDouble(1)) }
    private fun encode(points: List<Position>) =
        JSONArray(points.map { JSONArray().put(it.lon).put(it.lat) }).toString()

    var preferences by mutableStateOf(Preferences(prefs.getBoolean("flat",false),
        prefs.getBoolean("smooth",false),prefs.getBoolean("quiet",false),points("preferred"),points("avoided"),
        sections=read("sections") { it.section() },
        bike=runCatching { Bike.valueOf(prefs.getString("bike","CITY")!!) }.getOrDefault(Bike.CITY),
        noSteps=prefs.getBoolean("noSteps",true)))
        private set
    var defaultProfile by mutableStateOf(Profile.valueOf(prefs.getString("profile","EVERYDAY")!!))
        private set

    fun configure(profile: Profile, value: Preferences) {
        preferences = value
        defaultProfile = profile
        prefs.edit {
            putString("profile",profile.name)
            putBoolean("flat",value.flat)
            putBoolean("smooth",value.smooth)
            putBoolean("quiet",value.quiet)
            putBoolean("noSteps",value.noSteps)
            putString("bike",value.bike.name)
            putString("sections",JSONArray(value.sections.map { it.json() }).toString())
            putString("preferred",encode(value.preferred))
            putString("avoided",encode(value.avoided))
        }
    }

    var shortcuts by mutableStateOf(Shortcut.entries.mapNotNull { slot ->
        prefs.getString(slot.name, null)?.let { slot to JSONArray(it).place() }
    }.toMap())
        private set
    var history by mutableStateOf(read("history") { it.place() })
        private set
    var enabled by mutableStateOf(prefs.getBoolean("historyEnabled", true))
        private set
    var routes by mutableStateOf(read("routes") {
        Journey(it.getJSONArray(0).place(), it.getJSONArray(1).place(), Profile.valueOf(it.getString(2)),
            it.optJSONArray(3)?.let { list -> List(list.length()) { i -> list.getJSONArray(i).place() } }.orEmpty())
    })
        private set

    fun assign(slot: Shortcut, place: Place?) {
        shortcuts = if (place == null) shortcuts - slot else shortcuts + (slot to place)
        prefs.edit { putString(slot.name, place?.json()?.toString()) }
    }

    fun toggleHistory() {
        enabled = !enabled
        prefs.edit { putBoolean("historyEnabled", enabled) }
    }

    fun rememberDestination(place: Place) {
        if (enabled && place.name != "Mein Standort") updateHistory(history.withRecent(place))
    }

    fun updateHistory(value: List<Place>) {
        history = value
        prefs.edit { putString("history", JSONArray(value.map { it.json() }).toString()) }
    }

    fun toggleRoute(route: Journey) {
        routes = if (routes.any { it.sameAs(route) }) routes.filterNot { it.sameAs(route) }
            else listOf(route) + routes
        val data = JSONArray()
        routes.forEach { data.put(JSONArray().put(it.start.json()).put(it.end.json()).put(it.profile.name).put(JSONArray(it.stops.map { stop -> stop.json() }))) }
        prefs.edit { putString("routes", data.toString()) }
    }
}

fun Position.coordinates() = String.format(Locale.ROOT, "%.5f, %.5f", lat, lon)

@Composable
@OptIn(ExperimentalMaterial3Api::class)
fun LibraryScreen(
    library: Library, favorites: List<Place>, dismiss: () -> Unit,
    select: (Place) -> Unit, edit: (Place) -> Unit, configure: (Shortcut) -> Unit,
    restore: (Journey) -> Unit, add: () -> Unit
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var clear by remember { mutableStateOf(false) }
    Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = bikerColors.surface) {
            Column(Modifier.systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Meine Orte", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
                    TextButton(onClick = dismiss) { Text("Schließen") }
                }
                PrimaryTabRow(selectedTabIndex = page) {
                    listOf("Orte", "Strecken", "Verlauf").forEachIndexed { index, text ->
                        Tab(selected = page == index, onClick = { page = index }, text = { Text(text) })
                    }
                }
                key(page) {
                    LazyColumn {
                        when (page) {
                            0 -> {
                                items(Shortcut.entries) { slot ->
                                    val place = library.shortcuts[slot]
                                    ListItem(leadingContent={ Glyph(if(slot==Shortcut.HOME) Symbol.Home else Symbol.Work,tint=accent) }, headlineContent = { Text(slot.title) },
                                        supportingContent = { Text(place?.name ?: "Ort festlegen") },
                                        modifier = Modifier.clickable { if (place == null) configure(slot) else select(place) },
                                        trailingContent = { TextButton(onClick = { configure(slot) }) {
                                            Text(if (place == null) "Festlegen" else "Ändern")
                                        } })
                                }
                                item {
                                    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text("Lesezeichen", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                                        TextButton(onClick = add) { Text("+ Ort speichern") }
                                    }
                                }
                                items(favorites) { place ->
                                    ListItem(leadingContent={ Glyph(Symbol.Bookmark,tint=accent) }, headlineContent = { Text(place.name) },
                                        supportingContent = { Text(place.position.coordinates()) },
                                        modifier = Modifier.clickable { select(place) },
                                        trailingContent = { TextButton(onClick = { edit(place) }) { Text("Bearbeiten") } })
                                }
                            }
                            1 -> {
                                if (library.routes.isEmpty()) item {
                                    Text("Plane eine Route und tippe auf „Strecke merken“. Start, Ziel und Profil werden gespeichert.",
                                        Modifier.padding(20.dp))
                                }
                                items(library.routes) { journey ->
                                    ListItem(leadingContent={ Glyph(Symbol.Route,tint=accent) }, headlineContent = { Text(journey.label) },
                                        supportingContent = { Text(journey.profile.title) },
                                        modifier = Modifier.clickable { restore(journey) },
                                        trailingContent = { TextButton(onClick = { library.toggleRoute(journey) }) { Text("Entfernen") } })
                                }
                            }
                            2 -> {
                                item {
                                    ListItem(headlineContent = { Text("Letzte Ziele speichern") },
                                        supportingContent = { Text("Bis zu 30 Ziele auf diesem Gerät") },
                                        trailingContent = { Switch(library.enabled, { library.toggleHistory() }) })
                                }
                                if (library.history.isEmpty()) item { Text("Keine letzten Ziele", Modifier.padding(20.dp)) }
                                else item { TextButton(onClick = { clear = true }) { Text("Verlauf löschen") } }
                                items(library.history) { place ->
                                    ListItem(leadingContent={ Glyph(Symbol.Clock,tint=accent) }, headlineContent = { Text(place.name) },
                                        supportingContent = { Text(place.position.coordinates()) },
                                        modifier = Modifier.clickable { select(place) },
                                        trailingContent = {
                                            TextButton(onClick = { library.updateHistory(library.history - place) }) { Text("Entfernen") }
                                        })
                                }
                            }
                        }
                    }
                }
            }
        }
        if (clear) AlertDialog(onDismissRequest = { clear = false },
            title = { Text("Alle letzten Ziele löschen?") },
            text = { Text("Lesezeichen und gespeicherte Strecken bleiben erhalten.") },
            confirmButton = { TextButton(onClick = { library.updateHistory(emptyList()); clear = false }) { Text("Löschen") } },
            dismissButton = { TextButton(onClick = { clear = false }) { Text("Abbrechen") } })
    }
}
