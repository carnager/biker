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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.json.JSONArray
import java.util.Locale
import androidx.annotation.StringRes

enum class Shortcut(@param:StringRes private val label: Int, @param:StringRes private val editing: Int, @param:StringRes private val removing: Int) {
    HOME(R.string.home,R.string.edit_home,R.string.remove_home), WORK(R.string.work,R.string.edit_work,R.string.remove_work);
    val title get() = str(label)
    val edit get() = str(editing)
    val remove get() = str(removing)
}
data class Journey(val start: Place, val end: Place, val profile: Profile, val stops: List<Place> = emptyList()) {
    val label get() = (listOf(start)+stops+end).joinToString(" → ") { it.title }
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
        if (enabled && place.name != MY_LOCATION) updateHistory(history.withRecent(place))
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
    library: Library, favorites: List<Place>, towns: Towns?, dismiss: () -> Unit,
    select: (Place) -> Unit, edit: (Place) -> Unit, configure: (Shortcut) -> Unit,
    restore: (Journey) -> Unit, add: () -> Unit
) {
    var page by rememberSaveable { mutableIntStateOf(0) }
    var clear by remember { mutableStateOf(false) }
    Page(str(R.string.my_places),dismiss) {
        PrimaryTabRow(selectedTabIndex = page,containerColor=bikerColors.surface) {
            listOf(str(R.string.places), str(R.string.routes), str(R.string.history)).forEachIndexed { index, text ->
                Tab(selected = page == index, onClick = { page = index }, text = { Text(text) })
            }
        }
        key(page) {
            LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(vertical=8.dp)) {
                when (page) {
                    0 -> {
                        items(Shortcut.entries) { slot ->
                            val place = library.shortcuts[slot]
                            Entry(slot.title,place?.title ?: str(R.string.not_set),if(slot==Shortcut.HOME) Symbol.Home else Symbol.Work,
                                click={ if (place == null) configure(slot) else select(place) }) {
                                if(place==null) TextButton(onClick = { configure(slot) }) { Text(str(R.string.set)) }
                                else IconAction(Symbol.Edit,slot.edit) { configure(slot) }
                            }
                        }
                        item {
                            Row(Modifier.fillMaxWidth().padding(start = 20.dp,end=8.dp,top=10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Heading(str(R.string.bookmarks), Modifier.weight(1f))
                                TextButton(onClick = add) { Glyph(Symbol.Plus,17.dp); Spacer(Modifier.width(6.dp)); Text(str(R.string.add_place)) }
                            }
                        }
                        if(favorites.isEmpty()) item {
                            Text(str(R.string.bookmarks_hint),
                                Modifier.padding(horizontal=20.dp,vertical=6.dp),fontSize=14.sp,lineHeight=20.sp,color=bikerColors.onSurfaceVariant)
                        }
                        items(favorites) { place ->
                            Entry(place.title,remember(place,towns) { towns.describe(place) },Symbol.Bookmark,click={ select(place) }) {
                                IconAction(Symbol.Edit,str(R.string.edit_item,place.title)) { edit(place) }
                            }
                        }
                    }
                    1 -> {
                        if (library.routes.isEmpty()) item {
                            Empty(Symbol.Route,str(R.string.no_routes),str(R.string.no_routes_hint))
                        }
                        items(library.routes) { journey ->
                            Entry(journey.label,journey.profile.title,Symbol.Route,click={ restore(journey) }) {
                                IconAction(Symbol.Trash,str(R.string.remove_route),bikerColors.onSurfaceVariant) { library.toggleRoute(journey) }
                            }
                        }
                    }
                    2 -> {
                        item {
                            Entry(str(R.string.keep_history),str(R.string.keep_history_hint),Symbol.Clock,click={ library.toggleHistory() }) {
                                Switch(library.enabled, null, Modifier.padding(end=12.dp))
                            }
                        }
                        if (library.history.isEmpty()) item {
                            Text(str(R.string.no_history),Modifier.padding(20.dp),color=bikerColors.onSurfaceVariant)
                        } else item {
                            Row(Modifier.fillMaxWidth().padding(start = 20.dp,end=8.dp,top=10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Heading(str(R.string.recent), Modifier.weight(1f))
                                TextButton(onClick = { clear = true }) { Text(str(R.string.delete_all)) }
                            }
                        }
                        items(library.history) { place ->
                            Entry(place.title,remember(place,towns) { towns.describe(place) },Symbol.Pin,click={ select(place) }) {
                                IconAction(Symbol.Close,str(R.string.remove_from_history,place.title),bikerColors.onSurfaceVariant) { library.updateHistory(library.history - place) }
                            }
                        }
                    }
                }
            }
        }
        if (clear) Confirm(str(R.string.clear_history_title),str(R.string.clear_history_text),str(R.string.delete),{ clear=false }) {
            library.updateHistory(emptyList()); clear = false
        }
    }
}
