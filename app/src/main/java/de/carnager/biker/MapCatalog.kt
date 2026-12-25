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
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.*
import java.util.Locale

internal fun countryName(code:String) =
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
fun MapCatalog(towns:Towns?, dismiss:()->Unit, open:(Position)->Unit, remove:(Tile?)->Unit, searchOrigin:Position?=null) {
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
    val state by Downloads.state.collectAsState()
    val running=state!=null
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
    // The service owns the download. This screen may close at any time.
    val revision by Downloads.revision.collectAsState()
    val finished by Downloads.result.collectAsState()
    LaunchedEffect(revision) { sync() }
    LaunchedEffect(finished) {
        val outcome=finished ?: return@LaunchedEffect
        failed=outcome.failed.filter { coverage.missing(it.position)!=null }.toSet()
        notice=if(failed.isEmpty()) "Karten sind offline verfügbar." else "Download fehlgeschlagen. Verbindung und Speicher prüfen."
        if(failed.isEmpty()) { page=1;query="";country=null }
    }
    // No tile stands for the older combined Wuppertal download.
    var deleting by remember { mutableStateOf<Pair<String,Tile?>?>(null) }
    deleting?.let { (name,tile) ->
        Confirm("$name entfernen?","Karte und Suche für dieses Gebiet sind dann offline nicht mehr verfügbar. Du kannst es jederzeit neu laden.",
            "Entfernen",{deleting=null}) {
            deleting=null
            remove(tile)
            if(tile!=null) { if(expanded==tile.id) expanded=null; centers.edit { remove(tile.id) } }
            sync();notice=""
        }
    }
    Page("Offline-Karten",dismiss,back={
        when {
            query.isNotEmpty() -> query=""
            country!=null && page==0 -> country=null
            else -> dismiss()
        }
    }) {
        val focus=LocalFocusManager.current
        PrimaryTabRow(selectedTabIndex=page,containerColor=bikerColors.surface) {
            listOf("Entdecken","Geladen").forEachIndexed { i,title ->
                Tab(selected=page==i,enabled=!running,onClick={page=i; query=""; focus.clearFocus()},text={Text(title)})
            }
        }
        if(page==0 && !running) SearchField(query,{query=it},country?.let { "Ort in ${countryName(it)}" } ?: "Stadt oder Land suchen",
            Modifier.padding(start=20.dp,end=20.dp,top=12.dp,bottom=4.dp))
        @Composable fun Surroundings(place:Place) {
            val combined=remember(coverage,selected,place) { coverage.addSurroundings(selected,place) }
            val additional=remember(coverage,combined) { coverage.catalogPlan(combined).size }-plan.size
            if(additional>0) Row(Modifier.padding(start=74.dp,bottom=4.dp)) {
                Choice("Mit Umgebung · $additional weitere",false,Symbol.Plus) {
                    focus.clearFocus()
                    selected=combined
                    failed=emptySet()
                    notice="Zentrum und Nachbargebiete ausgewählt. Bereits geladene Daten werden übersprungen."
                }
            }
        }
        key(page,country,query,running) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(),contentPadding=PaddingValues(vertical=8.dp)) {
                if(page==1) {
                    items(coverage.tiles.toList().sortedWith(compareBy({ it!=nearest },{ saved(it).name }))) { tile ->
                        val place=saved(tile)
                        val open=expanded==tile.id
                        Entry(place.name,"Offline verfügbar",Symbol.Map,click={ open(place.position) }) {
                            IconAction(if(open) Symbol.Up else Symbol.Plus,if(open) "Umgebung ausblenden" else "Umgebung laden") { expanded=if(open) null else tile.id }
                            IconAction(Symbol.Trash,"${place.name} entfernen",bikerColors.onSurfaceVariant) { deleting=place.name to tile }
                        }
                        if(open) {
                            Surroundings(place)
                            for((direction,neighbor) in tile.neighbors()) {
                                val area=coverage.missing(neighbor.center)
                                val name=towns?.label(neighbor).orEmpty().ifBlank { neighbor.center.coordinates() }
                                val checked=area==null || selected.any { coverage.missing(it.position)?.id==area.id }
                                Entry(name,if(area==null) "$direction · geladen" else direction,modifier=Modifier.padding(start=54.dp),
                                    enabled=area!=null,click={ toggle(Place(neighbor.center,name)) }) {
                                    Checkbox(checked,null,Modifier.padding(end=12.dp),enabled=area!=null)
                                }
                            }
                        }
                    }
                    if(coverage.legacy) item {
                        Entry("Wuppertal erweitert","Früherer Download",Symbol.Map,click={ open(Position(7.15,51.266)) }) {
                            IconAction(Symbol.Trash,"Wuppertal erweitert entfernen",bikerColors.onSurfaceVariant) {
                                deleting="Wuppertal erweitert" to null
                            }
                        }
                    }
                    if(!coverage.legacy && coverage.tiles.isEmpty()) item {
                        Empty(Symbol.Map,"Noch keine Karten","Lade deine Umgebung, dann funktionieren Karte, Suche und Navigation ohne Netz.") {
                            Button(onClick={ page=0 }) { Text("Ort suchen") }
                        }
                    }
                } else {
                    val picked=(query.isBlank() && country==null) || running || failed.isNotEmpty()
                    if(query.isBlank() && country==null && !running) item {
                        Column(Modifier.padding(horizontal=8.dp)) { CurrentPosition { open(it) } }
                        if(selected.isEmpty()) Text("Wähle Orte, die du offline nutzen willst. Mit Umgebung kommen bis zu acht Nachbargebiete dazu.",
                            Modifier.padding(horizontal=20.dp),fontSize=14.sp,lineHeight=20.sp,color=bikerColors.onSurfaceVariant)
                    }
                    if(country!=null && !running) item {
                        Row(Modifier.padding(horizontal=20.dp)) { Choice(countryName(country!!),true,remove=true) { country=null;query="" } }
                    }
                    if(picked && selected.isNotEmpty()) {
                        if(!running) item { Heading("Ausgewählt",Modifier.padding(start=20.dp,top=14.dp,bottom=4.dp)) }
                        items(selected) { place ->
                            Entry(place.name,if(place in failed) "Download fehlgeschlagen" else null,Symbol.Map) {
                                if(!running) IconAction(Symbol.Close,"${place.name} abwählen",bikerColors.onSurfaceVariant) { toggle(place) }
                            }
                        }
                    }
                    if(!running) {
                        val countriesFound=if(country!=null || query.isBlank()) emptyList() else countries.filter { normalize(it.second).startsWith(normalize(query)) }
                        if(towns==null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        if(country==null && query.isNotBlank()) items(countriesFound) { (code,name) ->
                            CountryRow(code,name) { country=code;query="";focus.clearFocus() }
                        }
                        items(matches) { town ->
                            val area=coverage.missing(town.point)
                            val checked=area!=null && selected.any { coverage.missing(it.position)?.id==area.id }
                            Entry(town.name,if(area==null) "Offline verfügbar" else if(country==null) countryName(town.country) else null,Symbol.Map,
                                click={ focus.clearFocus();toggle(Place(town.point,town.name)) }) {
                                if(area==null) Text("Öffnen",Modifier.padding(end=12.dp),color=accent,fontWeight=FontWeight.SemiBold,fontSize=14.sp)
                                else Checkbox(checked,null,Modifier.padding(end=12.dp))
                            }
                            if(query.isNotBlank() || checked) Surroundings(Place(town.point,town.name))
                        }
                        if(country==null && query.isBlank() && countries.isNotEmpty()) {
                            val near=listOf(Locale.getDefault().country,"DE","AT","CH").distinct().mapNotNull { code -> countries.find { it.first==code } }
                            item { Heading("Länder",Modifier.padding(start=20.dp,top=14.dp,bottom=4.dp)) }
                            items(near+(countries-near.toSet())) { (code,name) ->
                                CountryRow(code,name) { country=code;focus.clearFocus() }
                            }
                        }
                        if(towns!=null && matches.isEmpty() && query.length>=2 && (country!=null || countriesFound.isEmpty())) item {
                            Text("Kein Treffer. Kleinere Orte kannst du direkt auf der Karte auswählen.",
                                Modifier.padding(20.dp),color=bikerColors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        if(notice.isNotEmpty()) Text(notice,Modifier.padding(horizontal=20.dp,vertical=8.dp),fontSize=14.sp,lineHeight=19.sp)
        if(running || plan.isNotEmpty()) Surface(Modifier.padding(horizontal=12.dp,vertical=8.dp),color=bikerColors.surfaceContainer,shape=RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                if(running) {
                    state?.let { s ->
                        Text("${s.done+1} von ${s.total} · ${s.current}",fontWeight=FontWeight.SemiBold)
                        LinearProgressIndicator({ s.done.toFloat()/s.total.coerceAtLeast(1) },Modifier.fillMaxWidth())
                        if(s.detail.isNotEmpty()) Text(s.detail,fontSize=13.sp,color=bikerColors.onSurfaceVariant)
                    }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Läuft im Hintergrund weiter.",Modifier.weight(1f),fontSize=13.sp,color=bikerColors.onSurfaceVariant)
                        TextButton(onClick={Downloads.cancel(context)}) {Text("Abbrechen")}
                    }
                } else {
                    val mb=plan.map { it.second }.typicalMegabytes()
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("${plan.size} ${if(plan.size==1) "Gebiet" else "Gebiete"} · etwa $mb MB",Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                        TextButton(onClick={ selected=arrayListOf();failed=emptySet();notice="" }) { Text("Leeren") }
                    }
                    Button(onClick={focus.clearFocus();notice="";page=0;Downloads.start(context,plan.map { it.first })},
                        modifier=Modifier.fillMaxWidth().heightIn(min=50.dp)) {
                        Glyph(Symbol.Import,19.dp); Spacer(Modifier.width(8.dp)); Text("Herunterladen")
                    }
                }
            }
        }
    }
}

// Two letters shown as regional indicators are the flag of that country.
internal fun flag(code:String)=code.uppercase().map { String(Character.toChars(0x1F1E6+(it-'A'))) }.joinToString("")

@Composable
private fun CountryRow(code:String,name:String,select:()->Unit) =
    Entry(name,lead={ Box(Modifier.size(40.dp),contentAlignment=Alignment.Center) { Text(flag(code),fontSize=25.sp) } },click=select) {
        Box(Modifier.padding(end=12.dp)) { Glyph(Symbol.Next,17.dp,bikerColors.onSurfaceVariant) }
    }
