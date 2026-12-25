package de.carnager.biker

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.semantics.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

@Composable
fun AddressField(title: String, value: String?, color: Color, saved: Boolean, edit: () -> Unit, onClick: () -> Unit) {
    Surface(onClick = onClick, color = bikerColors.surfaceContainer, shape = RoundedCornerShape(0.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Glyph(if(title=="Start") Symbol.Start else Symbol.Pin,21.dp,color)
            Spacer(Modifier.width(12.dp))
            Text(value ?: if(title=="Start") "Start wählen" else "Ziel eingeben", Modifier.weight(1f), maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            if (value != null) {
                IconButton(onClick = edit, modifier = Modifier.semantics {
                    contentDescription = if (saved) "Lesezeichen bearbeiten" else "$title als Lesezeichen speichern"
                }) { Glyph(Symbol.Bookmark,20.dp,accent,saved) }
            }
        }
    }
}

@Composable
fun AddressSearch(title: String, initial: String, index: Lazy<Addresses>, towns: Towns?, favorites: List<Place>, library: Library, slot: Shortcut?, near: Position?, preview: ((Place)->Unit)?, extend: ()->Unit, dismiss: () -> Unit, choose: (Place) -> Unit) {
    var input by rememberSaveable { mutableStateOf(initial) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Address>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var cities by remember { mutableStateOf<List<Town>>(emptyList()) }
    LaunchedEffect(input, category, towns, index) {
        results = null
        failed = false
        cities = emptyList()
        if (input.trim().length < 2 && category==null) return@LaunchedEffect
        delay(120)
        val query = input
        val filter=category
        if(filter==null) cities = withContext(Dispatchers.Default) { towns?.search(query).orEmpty() }
        val found = withContext(Dispatchers.IO) { runCatching { index.value.search(query,near,filter) { coroutineContext.ensureActive() } } }
        failed = found.isFailure
        results = found.getOrNull()
    }
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) { focus.requestFocus() }
        Surface(Modifier.fillMaxSize(), color = bikerColors.surface) {
            Column(Modifier.systemBarsPadding().imePadding().padding(horizontal = 18.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("$title wählen", Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
                    TextButton(onClick = dismiss) { Text("Abbrechen") }
                }
                OutlinedTextField(
                    value = input,
                    shape=RoundedCornerShape(18.dp),
                    leadingIcon={ Glyph(Symbol.Search) },
                    trailingIcon={
                        if(input.isNotEmpty()) IconButton(onClick={ input=""; results=null; failed=false; focus.requestFocus() },
                            modifier=Modifier.semantics { contentDescription="Suche löschen" }) { Glyph(Symbol.Close) }
                    },
                    onValueChange = { input = it; results = null; failed = false },
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    label = { Text("Ort, Adresse oder POI") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() })
                )
                if (input.isBlank() && category==null) CurrentPosition { choose(Place(it, "Mein Standort")) }
                if (slot != null && slot in library.shortcuts) {
                    TextButton(onClick = { library.assign(slot, null); dismiss() }) {
                        Text("${slot.title} entfernen")
                    }
                }
                val pinned = if (slot == null) library.shortcuts.map { (key, value) ->
                    Place(value.position, key.title)
                } else emptyList()
                val matching = if(category!=null) emptyList() else (pinned + favorites).filter { it.name.contains(input.trim(), ignoreCase = true) }
                val recent = if(category!=null) emptyList() else library.history.filter { item ->
                    item.name.contains(input.trim(), ignoreCase = true) && matching.none { it.position == item.position }
                }
                val hint = when {
                    failed -> "Suchdaten konnten nicht geladen werden."
                    input.trim().length < 2 && category==null -> "Orte weltweit · Adressen und POIs in geladenen Karten"
                    results == null -> "Suche läuft …"
                    cities.isNotEmpty() || matching.isNotEmpty() || recent.isNotEmpty() -> null
                    results.isNullOrEmpty() -> "Kein Treffer. Die Offline-Karte deckt möglicherweise nur einen Teil der Stadt ab."
                    else -> null
                }
                if (hint != null) Text(hint, Modifier.padding(vertical = 12.dp),color=bikerColors.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
                PoiFilters(category) {
                    category=it
                    keyboard?.hide()
                }
                if (results != null && !failed) {
                    TextButton(onClick={ keyboard?.hide(); extend() }) {
                        Glyph(Symbol.Map,18.dp,accent)
                        Spacer(Modifier.width(8.dp))
                        Text("Suchgebiet erweitern")
                    }
                }
                key(input,category) {
                    LazyColumn {
                        items(matching) { place ->
                            ListItem(headlineContent = { Text(place.name) }, leadingContent={ Glyph(Symbol.Bookmark,tint=accent) },
                                modifier = Modifier.clickable { choose(place) })
                        }
                        if (recent.isNotEmpty()) item {
                            Text("Letzte Ziele", Modifier.padding(12.dp), style = MaterialTheme.typography.titleSmall)
                        }
                        items(recent.take(5)) { place ->
                            ListItem(headlineContent = { Text(place.name) }, leadingContent={ Glyph(Symbol.Clock,tint=accent) },
                                supportingContent = { Text(place.position.coordinates()) },
                                modifier = Modifier.clickable { choose(place) })
                        }
                        fun LazyListScope.cityRows(rows: List<Town>) = items(rows) { city ->
                            ListItem(headlineContent = { Text(city.name) }, leadingContent={ Glyph(Symbol.Map,tint=accent) },
                                supportingContent = { Text("Ort · ${city.country}") },
                                modifier = Modifier.clickable { choose(Place(city.point,city.name)) })
                        }
                        val (exact,other) = cities.partition { normalize(it.name)==normalize(input) }
                        cityRows(exact)
                        fun LazyListScope.resultRows(rows: List<Address>) = items(rows) { entry ->
                            ListItem(
                                headlineContent = { Text(entry.label) }, leadingContent={ Glyph(Symbol.Pin,tint=accent) },
                                supportingContent = { Text(if (entry.category==null) entry.detail else
                                    entry.poiDetail(near," zur Kartenmitte")) },
                                trailingContent = {
                                    if(preview!=null && entry.category!=null) IconButton(
                                        onClick={ preview(entry.asPlace()) },
                                        modifier=Modifier.semantics { contentDescription="Auf Karte ansehen" }
                                    ) { Glyph(Symbol.Map,21.dp,accent) }
                                },
                                modifier = Modifier.clickable { choose(entry.asPlace()) }
                            )
                        }
                        val hits=results.orEmpty()
                        resultRows(hits.take(5))
                        cityRows(other)
                        resultRows(hits.drop(5))
                    }
                }
            }
        }
    }
}
