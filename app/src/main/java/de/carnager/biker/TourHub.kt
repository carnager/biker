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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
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

@Composable
fun TourHub(route: Route?, ride: Ride?, origin: Position, index:Lazy<Addresses>, overlay:(String,Position)->Unit, close: ()->Unit,
            preview: (Tour)->Unit, canStop: Boolean, locate: (Place)->Unit, select: (Place,Boolean)->Unit) {
    val context=LocalContext.current
    val store=remember { TourStore(context.noBackupFilesDir) }
    val recording by Recorder.active.collectAsState()
    val saver by Power.saver.collectAsState()
    val adaptive by Power.adaptiveDisplay.collectAsState()
    var page by rememberSaveable { mutableIntStateOf(0) }
    var revision by remember { mutableIntStateOf(0) }
    var files by remember { mutableStateOf<List<File>>(emptyList()) }
    var selected by rememberSaveable { mutableStateOf<File?>(null) }
    var detail by remember { mutableStateOf<Tour?>(null) }
    var remove by remember { mutableStateOf<File?>(null) }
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
    Dialog(close,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.systemBarsPadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal=16.dp),verticalAlignment=Alignment.CenterVertically) {
                    Text("Touren",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall,fontWeight=androidx.compose.ui.text.font.FontWeight.Bold)
                    TextButton(onClick=close) { Text("Schließen") }
                }
                PrimaryTabRow(selectedTabIndex=page) {
                    listOf("Touren & GPX","In der Nähe").forEachIndexed { i,title ->
                        Tab(selected=page==i,onClick={page=i},text={Text(title)})
                    }
                }
                if(page==1) {
                    Nearby(origin,index,ride,canStop,locate,select,overlay)
                } else LazyColumn(contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    item {
                        Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),
                            color=forest,contentColor=androidx.compose.ui.graphics.Color.White) {
                            Box {
                                Hills()
                                Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
                                    val state=recording
                                    if(state==null) {
                                        Text("GPS-Aufzeichnung",style=MaterialTheme.typography.titleLarge)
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
                                        Text("${tourDistance(state.meters)} · ${duration(state.seconds)}",style=MaterialTheme.typography.titleLarge)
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
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Akkusparmodus",style=MaterialTheme.typography.titleMedium)
                                Text("Navigation alle 1–4 Sekunden je nach Tempo, GPS und nächster Abbiegung. Aufnahme alle 4 Sekunden.",fontSize=13.sp)
                            }
                            Switch(saver,{
                                Power.saver.value=it
                                context.getSharedPreferences("navigation",0).edit { putBoolean("power",it) }
                            })
                        }
                    }
                    item {
                        Row(verticalAlignment=Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Display aktiv halten und dimmen",style=MaterialTheme.typography.titleMedium)
                                Text("Bei Navigation auf langen Abschnitten dimmen. Vor Abbiegungen oder bei Berührung wieder aufhellen. Manuelles Sperren bleibt möglich.",fontSize=13.sp)
                            }
                            Switch(adaptive,{
                                Power.adaptiveDisplay.value=it
                                context.getSharedPreferences("navigation",0).edit { putBoolean("adaptiveDisplay",it) }
                            })
                        }
                    }
                    item {
                        HorizontalDivider()
                        FilledTonalButton(modifier=Modifier.fillMaxWidth().padding(top=14.dp),onClick={importer.launch(arrayOf("*/*"))}) { Glyph(Symbol.Import); Text("  GPX importieren") }
                        if(route!=null) TextButton(onClick={exportFile=null; export.launch("Biker-Route.gpx")}) {
                            Text("Aktuelle Strecke als GPX speichern")
                        }
                        if(status.isNotEmpty()) Text(status)
                        Text("Gespeicherte Touren",Modifier.padding(top=16.dp,bottom=4.dp),style=MaterialTheme.typography.titleMedium)
                        if(files.isEmpty()) Text("Hier erscheinen Aufnahmen und importierte Tracks.",fontSize=14.sp)
                    }
                    items(files,key={it.name}) { file ->
                        var title by remember(file) { mutableStateOf("Tour") }
                        LaunchedEffect(file) { title=withContext(Dispatchers.IO) {
                            runCatching { file.bufferedReader().use { it.readLine() } }.getOrNull() ?: "Tour"
                        } }
                        OutlinedCard(onClick={selected=if(selected==file) null else file},modifier=Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(12.dp)) {
                                Text(title,style=MaterialTheme.typography.titleMedium)
                                if(selected==file) {
                                    detail?.let { tour ->
                                        Text(tour.stats(),fontSize=14.sp)
                                        Row {
                                            if(ride==null && tour.segments.any { it.size>=2 })
                                                TextButton(onClick={preview(tour)}) { Text("Karte") }
                                            TextButton(onClick={exportFile=file; export.launch("Biker-Tour.gpx")}) { Text("GPX") }
                                            TextButton(onClick={remove=file}) { Text("Löschen") }
                                        }
                                    } ?: Text("Lade Tour …")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    remove?.let { file ->
        AlertDialog(onDismissRequest={remove=null},title={Text("Lokale Tour löschen?")},
            confirmButton={TextButton(onClick={
                if(!file.delete()) status="Löschen fehlgeschlagen."
                selected=null; remove=null; revision++
            }) { Text("Löschen") }},
            dismissButton={TextButton(onClick={remove=null}) { Text("Abbrechen") }})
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
    Column(Modifier.fillMaxWidth().padding(horizontal=14.dp)) {
        OutlinedTextField(query,{query=it},modifier=Modifier.fillMaxWidth().padding(top=6.dp),
            singleLine=true,shape=RoundedCornerShape(18.dp),leadingIcon={Glyph(Symbol.Search)},
            label={Text("POI oder Name suchen")},trailingIcon={
                if(query.isNotEmpty()) TextButton(onClick={query=""}) {Text("Leeren")}
            },keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),
            keyboardActions=KeyboardActions(onSearch={keyboard?.hide()}))
        PoiFilters(category) { category=it; keyboard?.hide() }
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Luftlinie ab ${if (fromGps) "GPS-Position" else "Kartenmitte"} · bis 30 km",Modifier.weight(1f),fontSize=13.sp)
            val filter=category
            val nearest=others.firstOrNull()
            if(ride==null && filter!=null && query.isBlank() && nearest!=null)
                TextButton(onClick={overlay(filter,nearest.position)}) { Text("Auf Karte") }
        }
        key(category,query) {
            LazyColumn {
                if(result?.incomplete==true) item { Text("Einige Kartendaten konnten nicht gelesen werden.") }
                if(closest.isEmpty() && others.isEmpty()) item {
                    Text(when {
                        failed -> "Orte konnten nicht geladen werden."
                        result==null -> "Durchsuche Offline-Karten …"
                        else -> "Keine passenden Orte in den geladenen Karten gefunden."
                    })
                }
                fun LazyListScope.group(title:String?,entries:List<Address>) {
                    if(entries.isEmpty()) return
                    if(title!=null) item {
                        Text(title,Modifier.padding(vertical=8.dp),color=forest,style=MaterialTheme.typography.labelLarge)
                    }
                    items(entries) { item ->
                        val place=item.asPlace()
                        Text(place.name,style=MaterialTheme.typography.titleMedium)
                        Text(item.poiDetail(anchor),fontSize=13.sp,color=MaterialTheme.colorScheme.onSurfaceVariant)
                        Row {
                            TextButton(onClick={locate(place)}) { Text("Karte") }
                            if(ride==null) TextButton(onClick={select(place,false)}) { Text("Als Ziel") }
                            if(canStop && ride?.route?.trackOnly!=true) TextButton(onClick={select(place,true)},
                                enabled=ride==null || ride.fix!=null && !ride.updating && !ride.guidance.arrived) { Text("+ Stopp") }
                        }
                        HorizontalDivider(Modifier.padding(bottom=6.dp))
                    }
                }
                group("Nächste Fahrradziele",closest)
                group(if(closest.isNotEmpty()) "Weitere in der Nähe" else null,others)
            }
        }
    }
}
