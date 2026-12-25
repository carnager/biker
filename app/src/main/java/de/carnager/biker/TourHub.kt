package de.carnager.biker

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import kotlin.math.cos
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import java.util.Locale
import kotlinx.coroutines.*

fun tourDistance(meters: Double) = if(meters<1000) "${meters.toInt()} m"
    else String.format(Locale.GERMANY,"%.2f km",meters/1000)
private fun duration(seconds: Long) = String.format(Locale.ROOT,"%d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60)
fun Tour.stats(): String = buildList {
    add(tourDistance(distance))
    if (seconds>0) {
        add(duration(seconds))
        add(String.format(Locale.GERMANY,"Ø %.1f km/h",distance*3.6/seconds))
    }
}.joinToString(" · ")

// What a list needs to know about a tour, without keeping every point in memory.
private class TourCard(val title:String,val stats:String,val shape:List<Offset>)
private fun Tour.card():TourCard {
    if(points.isEmpty()) return TourCard(title,"Ohne aufgezeichnete Strecke",emptyList())
    val step=(points.size/70).coerceAtLeast(1)
    val some=points.filterIndexed { i,_ -> i%step==0 || i==points.lastIndex }
    val squeeze=cos(Math.toRadians(some.first().lat))
    val left=some.minOf { it.lon }
    val top=some.maxOf { it.lat }
    val size=maxOf((some.maxOf { it.lon }-left)*squeeze,top-some.minOf { it.lat },1e-6)
    val dx=(1-(some.maxOf { it.lon }-left)*squeeze/size)/2
    val dy=(1-(top-some.minOf { it.lat })/size)/2
    val day=segments.firstOrNull()?.firstOrNull()?.time?.takeIf { it>0 }?.let {
        java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("d. MMM yyyy",Locale.GERMANY))
    }?.takeUnless { title.startsWith("Tour ") }
    return TourCard(title,listOfNotNull(day,stats()).joinToString(" · "),
        some.map { Offset(((it.lon-left)*squeeze/size+dx).toFloat(),((top-it.lat)/size+dy).toFloat()) })
}

@Composable
private fun Sketch(shape:List<Offset>) {
    val tint=accent
    Surface(Modifier.size(58.dp),shape=RoundedCornerShape(14.dp),color=bikerColors.secondaryContainer) {
        Canvas(Modifier.padding(9.dp).fillMaxSize()) {
            if(shape.size<2) return@Canvas
            val path=Path()
            shape.forEachIndexed { i,p -> if(i==0) path.moveTo(p.x*size.width,p.y*size.height) else path.lineTo(p.x*size.width,p.y*size.height) }
            drawPath(path,tint,style=Stroke(2.4.dp.toPx(),cap=StrokeCap.Round,join=StrokeJoin.Round))
        }
    }
}

@Composable
fun TourHub(route: Route?, ride: Ride?, origin: Position, index:Lazy<Addresses>, overlay:(String,Position)->Unit, close: ()->Unit,
            preview: (Tour)->Unit, canStop: Boolean, locate: (Place)->Unit, start: Int = 0, select: (Place,Boolean)->Unit) {
    val context=LocalContext.current
    val store=remember { TourStore(context.noBackupFilesDir) }
    val recording by Recorder.active.collectAsState()
    var page by rememberSaveable { mutableIntStateOf(start) }
    var revision by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var selected by rememberSaveable { mutableStateOf<File?>(null) }
    var detail by remember { mutableStateOf<Tour?>(null) }
    var remove by remember { mutableStateOf<File?>(null) }
    val cards=remember { mutableStateMapOf<File,TourCard?>() }
    var status by remember { mutableStateOf("") }
    val scope=rememberCoroutineScope()
    fun work(task: suspend ()->Unit) {
        scope.launch {
            status="Bitte warten …"
            try { task(); status="" }
            catch(e: CancellationException) { throw e }
            catch(_: Exception) { status="Datei konnte nicht verarbeitet werden. GPX und Speicher prüfen." }
        }
    }
    LaunchedEffect(revision,recording?.file) {
        files=withContext(Dispatchers.IO) { store.list().filter { it!=recording?.file } }
    }
    LaunchedEffect(selected) {
        detail=null
        val file=selected ?: return@LaunchedEffect
        detail=withContext(Dispatchers.IO) { runCatching { store.read(file) }.getOrNull() }
    }
    val importer=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) work {
            val file=withContext(Dispatchers.IO) {
                val tour=Gpx.read(checkNotNull(context.contentResolver.openInputStream(uri)))
                store.save(tour)
            }
            selected=file
            revision++
        }
    }
    var exportFile by rememberSaveable { mutableStateOf<File?>(null) }
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/gpx+xml")) { uri ->
        if(uri!=null) work {
            withContext(Dispatchers.IO) {
                val tour=exportFile?.let { store.read(it) } ?: checkNotNull(route).toTour("Biker-Route")
                Gpx.write(tour,checkNotNull(context.contentResolver.openOutputStream(uri,"wt")))
            }
            Toast.makeText(context,"GPX gespeichert",Toast.LENGTH_SHORT).show()
        }
    }
    fun recorder(action: String) {
        val intent=Intent(context,Recorder::class.java).setAction(action)
        if(action==Recorder.START) {
            if(context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION)!=PackageManager.PERMISSION_GRANTED) {
                status="Für die Aufnahme bitte den genauen Standort erlauben."
                return
            }
            if(!context.getSystemService(LocationManager::class.java).isProviderEnabled(LocationManager.GPS_PROVIDER)) {
                status="Bitte GPS einschalten."
                return
            }
            context.startForegroundService(intent)
        } else context.startService(intent)
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        recorder(Recorder.START)
    }
    Page("Touren",close) {
        PrimaryTabRow(selectedTabIndex=page,containerColor=bikerColors.surface) {
            listOf("Touren & GPX","In der Nähe").forEachIndexed { i,title ->
                Tab(selected=page==i,onClick={page=i},text={Text(title)})
            }
        }
        if(page==1) {
            Nearby(origin,index,ride,canStop,locate,select,overlay)
        } else LazyColumn(Modifier.weight(1f),contentPadding=PaddingValues(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
            item {
                Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),
                    color=forest,contentColor=androidx.compose.ui.graphics.Color.White) {
                    Box {
                        Hills()
                        Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                            val state=recording
                            if(state==null) {
                                Text("GPS-Aufzeichnung",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                                Text("Auch ohne Navigation. Deine Tour bleibt auf diesem Gerät.",Modifier.fillMaxWidth(.72f),fontSize=14.sp,lineHeight=19.sp)
                                Button(colors=ButtonDefaults.buttonColors(containerColor=lime,contentColor=forest),onClick={
                                    permission.launch(buildList {
                                        add(Manifest.permission.ACCESS_COARSE_LOCATION)
                                        add(Manifest.permission.ACCESS_FINE_LOCATION)
                                        if(Build.VERSION.SDK_INT>=33) add(Manifest.permission.POST_NOTIFICATIONS)
                                    }.toTypedArray())
                                }) { Text("Aufnahme starten") }
                            } else {
                                Text(if(state.paused) "Pausiert" else if(state.position==null) "Warte auf GPS" else "Aufnahme läuft")
                                Text("${tourDistance(state.meters)} · ${duration(state.seconds)}",style=MaterialTheme.typography.titleLarge,fontWeight=FontWeight.Bold)
                                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                    Button(colors=ButtonDefaults.buttonColors(containerColor=lime,contentColor=forest),onClick={recorder(Recorder.TOGGLE)}) { Text(if(state.paused) "Weiter" else "Pause") }
                                    Button(colors=ButtonDefaults.buttonColors(containerColor=forest,contentColor=lime),onClick={recorder(Recorder.END)}) { Text("Beenden") }
                                }
                            }
                        }
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(onClick={importer.launch(arrayOf("*/*"))},modifier=Modifier.weight(1f).heightIn(min=48.dp)) {
                        Glyph(Symbol.Import,19.dp); Spacer(Modifier.width(8.dp)); Text("GPX öffnen",maxLines=1)
                    }
                    if(route!=null) FilledTonalButton(onClick={exportFile=null; export.launch("Biker-Route.gpx")},modifier=Modifier.weight(1f).heightIn(min=48.dp),
                        contentPadding=PaddingValues(horizontal=12.dp)) {
                        Glyph(Symbol.Share,19.dp); Spacer(Modifier.width(8.dp)); Text("Route als GPX",maxLines=1)
                    }
                }
                if(status.isNotEmpty()) Text(status,Modifier.padding(top=8.dp),fontSize=14.sp)
                Heading("Gespeicherte Touren",Modifier.padding(top=18.dp))
                if(files.isEmpty()) Text("Hier erscheinen Aufnahmen und importierte Tracks.",Modifier.padding(top=6.dp),
                    fontSize=14.sp,color=bikerColors.onSurfaceVariant)
            }
            items(files,key={it.name}) { file ->
                LaunchedEffect(file) {
                    if(file !in cards) cards[file]=withContext(Dispatchers.IO) { runCatching { store.read(file).card() }.getOrNull() }
                }
                val card=cards[file]
                val open=selected==file
                Surface(onClick={selected=if(open) null else file},modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp),
                    color=bikerColors.surfaceContainerLow,contentColor=bikerColors.onSurface) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Sketch(card?.shape.orEmpty())
                            Column(Modifier.weight(1f).padding(start=14.dp)) {
                                Text(card?.title ?: if(file in cards) "Nicht lesbar" else "Lade Tour …",fontSize=16.sp,fontWeight=FontWeight.SemiBold,
                                    maxLines=2,overflow=TextOverflow.Ellipsis)
                                if(card!=null) Text(card.stats,fontSize=13.sp,lineHeight=17.sp,color=bikerColors.onSurfaceVariant)
                            }
                            Glyph(if(open) Symbol.Up else Symbol.Down,18.dp,bikerColors.onSurfaceVariant)
                        }
                        if(open) Row(Modifier.fillMaxWidth().padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(8.dp),
                            verticalAlignment=Alignment.CenterVertically) {
                            val tour=detail
                            if(ride==null) Button(onClick={tour?.let(preview)},enabled=tour?.segments?.any { it.size>=2 }==true) {
                                Glyph(Symbol.Map,18.dp); Spacer(Modifier.width(7.dp)); Text("Karte")
                            }
                            FilledTonalButton(onClick={exportFile=file; export.launch("Biker-Tour.gpx")},enabled=!card?.shape.isNullOrEmpty()) {
                                Glyph(Symbol.Share,18.dp); Spacer(Modifier.width(7.dp)); Text("GPX")
                            }
                            Spacer(Modifier.weight(1f))
                            IconAction(Symbol.Trash,"Tour löschen",bikerColors.onSurfaceVariant) { remove=file }
                        }
                    }
                }
            }
        }
    }
    remove?.let { file ->
        Confirm("Tour löschen?","${cards[file]?.title ?: "Diese Tour"} wird von diesem Gerät entfernt.","Löschen",{remove=null}) {
            if(!file.delete()) status="Löschen fehlgeschlagen."
            selected=null; remove=null; revision++
        }
    }
}

@Composable
private fun Nearby(origin:Position,index:Lazy<Addresses>,ride:Ride?,canStop:Boolean,locate:(Place)->Unit,
                   select:(Place,Boolean)->Unit,overlay:(String,Position)->Unit) {
    val keyboard=LocalSoftwareKeyboardController.current
    val anchor=remember { Recorder.active.value?.position?.takeIf { ride?.fix==null && Recorder.active.value?.paused==false } ?: origin }
    val fromGps=remember { ride?.fix!=null || anchor!=origin }
    var category by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var result by remember { mutableStateOf<PoiResults?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(query,category,index) {
        failed=false
        result=null
        val term=query
        val type=category
        delay(140)
        try {
            result=withContext(Dispatchers.IO) {
                checkNotNull(index.value.maps).around(anchor,30000.0,term,type,highlights=true)
            }
        } catch(e: CancellationException) { throw e } catch(_: Exception) { failed=true }
    }
    val closest=result?.closest.orEmpty()
    val others=result?.others.orEmpty()
    Column(Modifier.fillMaxWidth()) {
        SearchField(query,{query=it},"Name oder Art suchen",Modifier.padding(start=20.dp,end=20.dp,top=12.dp,bottom=4.dp))
        PoiFilters(category) { category=it; keyboard?.hide() }
        Row(Modifier.padding(start=20.dp,end=8.dp),verticalAlignment=Alignment.CenterVertically) {
            Text("Luftlinie ab ${if (fromGps) "GPS-Position" else "Kartenmitte"} · bis 30 km",Modifier.weight(1f),fontSize=13.sp,
                color=bikerColors.onSurfaceVariant)
            val filter=category
            val nearest=others.firstOrNull()
            if(ride==null && filter!=null && query.isBlank() && nearest!=null)
                TextButton(onClick={overlay(filter,nearest.position)}) { Text("Alle auf der Karte") }
        }
        key(category,query) {
            LazyColumn {
                if(result?.incomplete==true) item { Text("Einige Kartendaten konnten nicht gelesen werden.",Modifier.padding(horizontal=20.dp)) }
                if(closest.isEmpty() && others.isEmpty()) item {
                    Text(when {
                        failed -> "Orte konnten nicht geladen werden."
                        result==null -> "Durchsuche Offline-Karten …"
                        else -> "Keine passenden Orte in den geladenen Karten gefunden."
                    },Modifier.padding(horizontal=20.dp,vertical=10.dp),color=bikerColors.onSurfaceVariant)
                }
                fun LazyListScope.group(title:String?,entries:List<Address>) {
                    if(entries.isEmpty()) return
                    if(title!=null) item { Heading(title,Modifier.padding(start=20.dp,top=12.dp,bottom=4.dp)) }
                    items(entries) { item ->
                        val place=item.asPlace()
                        Entry(place.name,item.poiDetail(anchor),symbolFor(item.category),click={locate(place)}) {
                            if(canStop && ride?.route?.trackOnly!=true) IconAction(Symbol.Plus,"Als Zwischenstopp",
                                enabled=ride==null || ride.fix!=null && !ride.updating && !ride.guidance.arrived) { select(place,true) }
                            if(ride==null) IconAction(Symbol.Nav,"Als Ziel") { select(place,false) }
                        }
                    }
                }
                group("Nächste Fahrradziele",closest)
                group(if(closest.isNotEmpty()) "Weitere in der Nähe" else null,others)
            }
        }
    }
}
