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
fun AddressField(field: Field, value: String?, color: Color, saved: Boolean, edit: () -> Unit, onClick: () -> Unit) {
    Surface(onClick = onClick, color = bikerColors.surfaceContainer, shape = RoundedCornerShape(0.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Glyph(if(field==Field.START) Symbol.Start else Symbol.Pin,21.dp,color)
            Spacer(Modifier.width(12.dp))
            Text(value?.let(::shownName) ?: if(field==Field.START) str(R.string.choose_start) else str(R.string.enter_destination), Modifier.weight(1f), maxLines = 1,
                overflow = TextOverflow.Ellipsis, color = if(value==null) bikerColors.onSurfaceVariant else bikerColors.onSurface)
            if (value != null) {
                IconButton(onClick = edit, modifier = Modifier.semantics {
                    contentDescription = if (saved) str(R.string.edit_bookmark) else if(field==Field.START) str(R.string.bookmark_start) else str(R.string.bookmark_destination)
                }) { Glyph(Symbol.Bookmark,20.dp,accent,saved) }
            }
        }
    }
}

@Composable
fun AddressSearch(field: Field, initial: String, index: Lazy<Addresses>, towns: Towns?, favorites: List<Place>, library: Library, near: Position?, preview: ((Place)->Unit)?, extend: ()->Unit, dismiss: () -> Unit, choose: (Place) -> Unit) {
    var input by rememberSaveable { mutableStateOf(initial) }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Address>?>(null) }
    var failed by remember { mutableStateOf(false) }
    var cities by remember { mutableStateOf<List<Town>>(emptyList()) }
    // Load the streets while the rider is still typing.
    LaunchedEffect(index) { withContext(Dispatchers.IO) { runCatching { index.value.maps?.prepare { coroutineContext.ensureActive() } } } }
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
    val slot=field.slot
    Page(field.title,dismiss) {
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        LaunchedEffect(Unit) { focus.requestFocus() }
        SearchField(input,{ input = it; results = null; failed = false },str(R.string.search_hint),
            Modifier.padding(horizontal=20.dp).focusRequester(focus)) { input=""; results=null; failed=false; focus.requestFocus() }
        Spacer(Modifier.height(4.dp))
        PoiFilters(category) {
            category=it
            keyboard?.hide()
        }
        val pinned = if (slot == null) library.shortcuts.map { (key, value) ->
            key to Place(value.position, key.title)
        } else emptyList()
        fun fits(name:String) = category==null && shownName(name).contains(input.trim(), ignoreCase = true)
        val quick = pinned.filter { fits(it.second.name) }
        val matching = favorites.filter { fits(it.name) }
        val recent = library.history.filter { item ->
            fits(item.name) && (matching+quick.map { it.second }).none { it.position == item.position }
        }
        val waiting = input.trim().length < 2 && category==null
        val hint = when {
            failed -> str(R.string.search_failed)
            waiting -> null
            results == null -> str(R.string.search_running)
            cities.isNotEmpty() || quick.isNotEmpty() || matching.isNotEmpty() || recent.isNotEmpty() -> null
            results.isNullOrEmpty() -> str(R.string.search_nothing)
            else -> null
        }
        if (hint != null) Text(hint, Modifier.padding(horizontal=20.dp,vertical = 12.dp),color=bikerColors.onSurfaceVariant,style=MaterialTheme.typography.bodyMedium)
        key(input,category) {
            LazyColumn(Modifier.weight(1f)) {
                if (input.isBlank() && category==null) item {
                    Column(Modifier.padding(horizontal=8.dp)) { CurrentPosition { choose(Place(it, MY_LOCATION)) } }
                }
                items(quick) { (key,place) ->
                    Entry(place.name,library.shortcuts[key]?.title,if(key==Shortcut.HOME) Symbol.Home else Symbol.Work,click={ choose(place) })
                }
                items(matching) { place -> Entry(place.title,remember(place,towns) { towns.describe(place) },Symbol.Bookmark,click={ choose(place) }) }
                if (recent.isNotEmpty()) {
                    item { Heading(str(R.string.recent),Modifier.padding(start=20.dp,top=14.dp,bottom=4.dp)) }
                    items(recent.take(if(waiting) 12 else 5)) { place ->
                        Entry(place.title,remember(place,towns) { towns.describe(place) },Symbol.Clock,click={ choose(place) })
                    }
                }
                fun LazyListScope.cityRows(rows: List<Town>) = items(rows) { city ->
                    Entry(city.name,"${str(R.string.poi_town)} · ${countryName(city.country)}",Symbol.Map,click={ choose(Place(city.point,city.name)) })
                }
                val (exact,other) = cities.partition { normalize(it.name)==normalize(input) }
                cityRows(exact)
                fun LazyListScope.resultRows(rows: List<Address>) = items(rows) { entry ->
                    Entry(entry.label,if (entry.category==null) entry.detail else entry.poiDetail(near,fromCentre=true),
                        symbolFor(entry.category),click={ choose(entry.asPlace()) }) {
                        if(preview!=null && entry.category!=null) IconAction(Symbol.Map,str(R.string.show_on_map)) { preview(entry.asPlace()) }
                    }
                }
                val hits=results.orEmpty()
                resultRows(hits.take(5))
                cityRows(other)
                resultRows(hits.drop(5))
                if (results != null && !failed) item {
                    Entry(str(R.string.not_listed),str(R.string.load_more_maps),Symbol.Import,click={ keyboard?.hide(); extend() })
                }
                if (slot != null && slot in library.shortcuts) item {
                    Entry(slot.remove,null,Symbol.Trash,click={ library.assign(slot, null); dismiss() })
                }
            }
        }
    }
}
