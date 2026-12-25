package de.carnager.biker

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.edit
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import java.util.Locale

private fun countryName(code:String) =
    Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.GERMAN).ifBlank { code }

// Two towns may share the same map tile but require different routing squares.
internal fun Coverage.catalogPlan(places:List<Place>):List<Pair<Place,Area>> {
    val maps=tiles.toMutableSet()
    val graphs=roads.toMutableSet()
    return places.mapNotNull { place ->
        val area=missing(place.position) ?: return@mapNotNull null
        val map=area.needsMap && maps.add(area.tile)
        val roads=area.needsRoads && graphs.add(area.square)
        if(map || roads) place to area.copy(needsMap=map,needsRoads=roads) else null
    }
}

internal fun Tile.neighbors(): List<Pair<String,Tile>> {
    val directions = listOf("Nordwest","Nord","Nordost","West","","Ost","Südwest","Süd","Südost")
    return directions.mapIndexedNotNull { i, label ->
        val row = y + i/3 - 1
        if (label.isBlank() || row !in 0..2047) null
        else label to Tile((x + i%3 + 2047)%2048,row)
    }
}

// The map grid and the one-degree routing grid do not share boundaries.
// Include routing for the slivers on the far side of a degree line, too.
internal fun Place.surroundings():List<Place> {
    val home=Tile.at(position)
    val centers=listOf(this)+home.neighbors().map { (direction,tile) ->
        Place(tile.center,"$name · $direction")
    }
    val seen=centers.map { Square.at(it.position) }.toMutableSet()
    return buildList {
        addAll(centers)
        for(place in centers) {
            val (west,south,east,north)=Tile.at(place.position).bounds()
            for(lon in listOf(west+1e-7,east-1e-7)) for(lat in listOf(south+1e-7,north-1e-7)) {
                val corner=Position(lon,lat)
                if(seen.add(Square.at(corner))) add(Place(corner,"$name · Routing"))
            }
        }
    }
}

internal fun Coverage.addSurroundings(selected:List<Place>,center:Place):ArrayList<Place> =
    ArrayList((selected+center.surroundings()).filter { missing(it.position)!=null }.distinctBy { missing(it.position)?.id })

@Composable
fun MapCatalog(towns:Towns?, dismiss:()->Unit, open:(Position)->Unit, remove:(Tile?)->Unit, searchOrigin:Position?=null,
               install:suspend (Area,(String)->Unit)->Unit) {
    val context=LocalContext.current
    val centers=remember { context.getSharedPreferences("map_centers",android.content.Context.MODE_PRIVATE) }
    fun saved(tile:Tile):Place {
        val fields=centers.getString(tile.id,null)?.split('\t')
        return if(fields?.size==3) Place(Position(fields[0].toDouble(),fields[1].toDouble()),fields[2])
        else Place(tile.center,towns?.label(tile).orEmpty().ifBlank { tile.id })
    }
    val nearest=remember { searchOrigin?.let { p -> Coverage.current.tiles.minByOrNull { it.center.distance(p) } } }
    var expanded by rememberSaveable { mutableStateOf(nearest?.id) }
    var page by rememberSaveable { mutableIntStateOf(if(nearest!=null) 1 else 0) }
    var query by rememberSaveable { mutableStateOf("") }
    var country by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf(arrayListOf<Place>()) }
    var coverage by remember { mutableStateOf(Coverage.current) }
    val plan=remember(selected,coverage) { coverage.catalogPlan(selected) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(emptySet<Place>()) }
    var notice by remember { mutableStateOf("") }
    val countries=remember(towns) {
        towns?.countries?.keys.orEmpty().associateWith(::countryName).toList().sortedBy { it.second }
    }
    val matches by produceState<List<Town>>(emptyList(),towns,query,country) {
        value=emptyList()
        val key=normalize(query)
        val code=country
        val index=towns ?: return@produceState
        value=withContext(Dispatchers.Default) {
            if(code==null) index.search(key)
            else index.browse(code,key)
        }
    }
    fun sync() {
        coverage=Coverage.current
        selected=ArrayList(selected.filter { coverage.missing(it.position)!=null })
    }
    fun toggle(place:Place) {
        val area=coverage.missing(place.position)
        if(area==null) { open(place.position); return }
        val previous=selected.find { coverage.missing(it.position)?.id==area.id }
        selected=ArrayList(if(previous==null) selected+place else selected-previous)
        failed=emptySet()
        notice=""
    }
    if(running) LaunchedEffect(Unit) {
        val todo=plan.map { it.first }
        val errors=mutableSetOf<Place>()
        try {
            for((i,place) in todo.withIndex()) {
                val area=Coverage.current.missing(place.position) ?: continue
                try {
                    install(area) { progress="${i+1}/${todo.size} · ${place.name} · $it" }
                    if(area.needsMap) centers.edit {
                        putString(area.tile.id,"${place.position.lon}\t${place.position.lat}\t${place.name}")
                    }
                } catch(e:CancellationException) { throw e }
                catch(e:Exception) {
                    android.util.Log.w("Biker","Kartendownload fehlgeschlagen",e)
                    errors.add(place)
                }
                sync()
            }
            failed=errors.filter { coverage.missing(it.position)!=null }.toSet()
            notice=if(failed.isEmpty()) "Karten sind offline verfügbar." else "Download fehlgeschlagen. Verbindung und Speicher prüfen."
            if(failed.isEmpty()) { page=1;query="";country=null }
        } finally { running=false }
    }
    Dialog(onDismissRequest={
        when {
            running -> running=false
            query.isNotEmpty() -> query=""
            country!=null && page==0 -> country=null
            else -> dismiss()
        }
    },properties=DialogProperties(usePlatformDefaultWidth=false)) {
        val focus=LocalFocusManager.current
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            Surface(Modifier.fillMaxSize()) {
                Column {
                    Row(Modifier.padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                        Text("Offline-Karten",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold)
                        TextButton(onClick=dismiss,enabled=!running) { Text("Schließen") }
                    }
                    PrimaryTabRow(selectedTabIndex=page) {
                        listOf("Entdecken","Geladen").forEachIndexed { i,title ->
                            Tab(selected=page==i,enabled=!running,onClick={page=i; query=""; focus.clearFocus()},text={Text(title)})
                        }
                    }
                    if(page==0 && !running) {
                        OutlinedTextField(query,{query=it},Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=8.dp),
                            singleLine=true,shape=RoundedCornerShape(18.dp),leadingIcon={Glyph(Symbol.Search)},
                            label={ Text(country?.let { "Ort in ${countryName(it)}" } ?: "Land oder Stadt suchen") },
                            trailingIcon={ if(query.isNotBlank()) TextButton(onClick={query=""}) { Text("Leeren") } })
                    }
                    @Composable fun Surroundings(place:Place) {
                        val combined=remember(coverage,selected,place) { coverage.addSurroundings(selected,place) }
                        val additional=remember(coverage,combined) { coverage.catalogPlan(combined).size }-plan.size
                        if(additional>0) TextButton(onClick={
                            focus.clearFocus()
                            selected=combined
                            failed=emptySet()
                            notice="Zentrum und Nachbargebiete ausgewählt. Bereits geladene Daten werden übersprungen."
                        },modifier=Modifier.padding(start=12.dp)) { Text("Mit Umgebung auswählen · +$additional") }
                    }
                    key(page,country,query,running) {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth()) {
                            if(page==1) {
                                items(coverage.tiles.toList().sortedWith(compareBy({ it!=nearest },{ saved(it).name }))) { tile ->
                                    val place=saved(tile)
                                    ListItem(headlineContent={Text(place.name)},
                                        supportingContent={Text(place.position.coordinates())},
                                        leadingContent={Glyph(Symbol.Map,tint=forest)},
                                        trailingContent={TextButton(onClick={remove(tile);if(expanded==tile.id) expanded=null;centers.edit { remove(tile.id) };sync();notice=""}) { Text("Entfernen") }},
                                        modifier=Modifier.clickable { open(place.position) })
                                    TextButton(onClick={ expanded=if(expanded==tile.id) null else tile.id },
                                        modifier=Modifier.padding(start=12.dp)) {
                                        Text(if(expanded==tile.id) "Umgebung ausblenden" else "Umgebung laden")
                                    }
                                    if(expanded==tile.id) {
                                        Surroundings(place)
                                        for((direction,neighbor) in tile.neighbors()) {
                                            val area=coverage.missing(neighbor.center)
                                            val name=towns?.label(neighbor).orEmpty().ifBlank { neighbor.center.coordinates() }
                                            val checked=area==null || selected.any { coverage.missing(it.position)?.id==area.id }
                                            ListItem(headlineContent={ Text(direction) },
                                                supportingContent={ Text(if(area==null) "$name · geladen" else name) },
                                                trailingContent={ Checkbox(checked,null,enabled=area!=null) },
                                                modifier=Modifier.padding(start=24.dp).clickable(enabled=area!=null) {
                                                    toggle(Place(neighbor.center,name))
                                                })
                                        }
                                    }
                                }
                                if(coverage.legacy) item {
                                    ListItem(headlineContent={Text("Wuppertal erweitert")},
                                        supportingContent={Text("Früherer Download")},
                                        trailingContent={TextButton(onClick={remove(null);sync();notice=""}) {Text("Entfernen")}},
                                        modifier=Modifier.clickable { open(Position(7.15,51.266)) })
                                }
                                if(!coverage.legacy && coverage.tiles.isEmpty()) item {
                                    Column(Modifier.padding(20.dp)) {
                                        Text("Noch keine Karten geladen",style=MaterialTheme.typography.titleMedium)
                                        Text("Wähle unter „Entdecken“ einen Ort für die Offline-Navigation.")
                                        TextButton(onClick={ page=0 }) { Text("Ort suchen") }
                                    }
                                }
                            } else {
                                if(query.isBlank() && country==null && !running) item {
                                    Column(Modifier.padding(horizontal=18.dp)) {
                                        CurrentPosition { open(it) }
                                        Text("Wähle einzelne Orte aus. Mit Umgebung lädt das Zentrum und bis zu acht Nachbargebiete.",
                                            style=MaterialTheme.typography.bodyMedium,color=bikerColors.onSurfaceVariant)
                                    }
                                }
                                if(country!=null && !running) item {
                                    TextButton(onClick={country=null;query=""}) { Text("‹  Alle Länder") }
                                }
                                if((query.isBlank() && country==null) || running || failed.isNotEmpty()) items(selected) { place ->
                                    ListItem(headlineContent={Text(place.name)},
                                        supportingContent={Text(if(place in failed) "Download fehlgeschlagen" else "Ausgewählt")},
                                        trailingContent={if(!running) TextButton(onClick={toggle(place)}) {Text("Abwählen")}})
                                }
                                if(!running) {
                                    val countriesFound=if(country!=null || query.isBlank()) emptyList() else countries.filter { normalize(it.second).startsWith(normalize(query)) }
                                    if(towns==null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                                    if(country==null && query.isNotBlank()) items(countriesFound) { (code,name) ->
                                        CountryRow(name) { country=code;query="";focus.clearFocus() }
                                    }
                                    items(matches) { town ->
                                        val area=coverage.missing(town.point)
                                        val checked=area!=null && selected.any { coverage.missing(it.position)?.id==area.id }
                                        ListItem(headlineContent={Text(town.name)},
                                            supportingContent={Text(countryName(town.country)+" · "+if(area==null) "Offline verfügbar" else town.point.coordinates())},
                                            trailingContent={if(area==null) Text("Öffnen",color=forest) else Checkbox(checked,null)},
                                            modifier=Modifier.clickable { focus.clearFocus();toggle(Place(town.point,town.name)) })
                                        if(query.isNotBlank() || checked) Surroundings(Place(town.point,town.name))
                                    }
                                    if(country==null && query.isBlank()) items(countries) { (code,name) ->
                                        CountryRow(name) { country=code;focus.clearFocus() }
                                    }
                                    if(towns!=null && matches.isEmpty() && query.length>=2 && (country!=null || countriesFound.isEmpty()))
                                        item { Text("Kein Treffer. Kleinere Orte kannst du direkt auf der Karte auswählen.",Modifier.padding(18.dp)) }
                                }
                            }
                        }
                    }
                    if(notice.isNotEmpty()) Text(notice,Modifier.padding(horizontal=16.dp,vertical=8.dp))
                    if(running || plan.isNotEmpty()) Surface(color=bikerColors.surfaceContainerLow) {
                        Column(Modifier.fillMaxWidth().padding(14.dp)) {
                            if(running) {
                                Text(progress)
                                LinearProgressIndicator(Modifier.fillMaxWidth())
                                TextButton(onClick={running=false}) {Text("Abbrechen")}
                            } else {
                                val mb=plan.sumOf { (_,a) -> (if(a.needsMap) 49L else 0L)+(if(a.needsRoads) 50L else 0L) }
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text("Karten und Routing · bis $mb MB",Modifier.weight(1f),style=MaterialTheme.typography.bodyMedium)
                                    TextButton(onClick={ selected=arrayListOf();failed=emptySet();notice="" }) { Text("Auswahl löschen") }
                                }
                                Button(onClick={focus.clearFocus();notice="";page=0;running=true},modifier=Modifier.fillMaxWidth()) {
                                    Text("${plan.size} ${if(plan.size==1) "Gebiet" else "Gebiete"} herunterladen")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountryRow(name:String,select:()->Unit) {
    ListItem(headlineContent={Text(name)},leadingContent={Glyph(Symbol.Map,tint=forest)},
        trailingContent={Text("›")},modifier=Modifier.clickable(onClick=select))
}
