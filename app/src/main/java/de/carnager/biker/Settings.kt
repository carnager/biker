package de.carnager.biker

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

internal fun Context.openVoiceSettings() {
    try { startActivity(Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    catch(_:Exception) { Toast.makeText(this,"Sprachausgabe in den Android-Einstellungen öffnen",Toast.LENGTH_LONG).show() }
}

@Composable
private fun Block(title:String,content:@Composable ColumnScope.()->Unit) {
    Heading(title,Modifier.padding(start=4.dp,top=20.dp,bottom=8.dp))
    Surface(Modifier.fillMaxWidth(),shape=RoundedCornerShape(20.dp),color=bikerColors.surfaceContainerLow,contentColor=bikerColors.onSurface) {
        Column(Modifier.padding(horizontal=16.dp,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}

@Composable
private fun Note(text:String)=Text(text,fontSize=13.sp,lineHeight=17.sp,color=bikerColors.onSurfaceVariant)

@Composable
private fun Toggle(title:String,text:String?,on:Boolean,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=52.dp).toggleable(on,role=Role.Switch,onValueChange=change),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f)) {
            Text(title)
            if(text!=null) Text(text,fontSize=13.sp,lineHeight=17.sp,color=bikerColors.onSurfaceVariant)
        }
        Switch(on,null)
    }
}

@Composable
internal fun SettingsScreen(library:Library,light:Lighting,setLight:(Lighting)->Unit,north:Boolean,setNorth:()->Unit,
                            riding:Boolean,restored:()->Unit,close:()->Unit) {
    val context=LocalContext.current
    val store=remember { context.getSharedPreferences("navigation",0) }
    val scope=rememberCoroutineScope()
    val keep by Power.keepOn.collectAsState()
    val dim by Power.adaptiveDisplay.collectAsState()
    val saver by Power.saver.collectAsState()
    var haptics by remember { mutableStateOf(store.getBoolean("vibrate",false)) }
    var recenter by remember { mutableIntStateOf(store.getInt("recenter",15)) }
    var pending by remember { mutableStateOf<String?>(null) }
    val prefs=library.preferences
    fun toast(text:String)=Toast.makeText(context,text,Toast.LENGTH_LONG).show()
    val export=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if(uri!=null) scope.launch {
            val done=withContext(Dispatchers.IO) { runCatching {
                checkNotNull(context.contentResolver.openOutputStream(uri,"wt")).use { it.write(Backup.write(context).toByteArray()) }
            }.isSuccess }
            toast(if(done) "Sicherung gespeichert" else "Sicherung fehlgeschlagen. Speicherort prüfen.")
        }
    }
    val import=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null) scope.launch {
            pending=withContext(Dispatchers.IO) { runCatching {
                checkNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                    val bytes=input.readNBytesCompat(5_000_000)
                    String(bytes).also(Backup::parse)
                }
            }.getOrNull() }
            if(pending==null) toast("Das ist keine lesbare Biker-Sicherung.")
        }
    }
    pending?.let { text ->
        Confirm("Sicherung einspielen?","Gespeicherte Orte werden ergänzt. Strecken, Verlauf, Vorlieben und Einstellungen werden ersetzt. Karten und Touren bleiben, wie sie sind.",
            "Einspielen",{pending=null},danger=false) {
            pending=null
            if(runCatching { Backup.restore(context,text) }.isSuccess) restored() else toast("Sicherung konnte nicht eingespielt werden.")
        }
    }
    Page("Einstellungen",close) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=24.dp)) {
            Block("Mein Rad") {
                BikeChips(prefs.bike) { library.configure(library.defaultProfile,prefs.copy(bike=it)) }
                Note(prefs.bike.description+(if(riding) " · gilt ab der nächsten Fahrt" else ""))
                if(!prefs.bike.carriesNothing) Toggle("Treppen meiden","Nur wenn es keinen anderen Weg gibt, führt die Route über Treppen.",prefs.noSteps) {
                    library.configure(library.defaultProfile,prefs.copy(noSteps=it))
                }
                var factor by remember(prefs.bike) { Pace.load(context,prefs.bike); mutableDoubleStateOf(Pace.factor) }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    val percent=((factor-1)*100).roundToInt()
                    Column(Modifier.weight(1f)) {
                        Text("Dein Tempo: "+when {
                            percent==0 -> "wie geschätzt"
                            percent>0 -> "$percent % mehr Zeit als geschätzt"
                            else -> "${abs(percent)} % weniger Zeit als geschätzt"
                        })
                        Note("Biker lernt es aus deinen Fahrten und passt die Ankunftszeit an. Gespeichert wird nur diese eine Zahl.")
                    }
                    if(factor!=1.0) IconAction(Symbol.Reset,"Tempo zurücksetzen") { Pace.reset(context,prefs.bike);factor=1.0 }
                }
            }
            Block("Display") {
                Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    for(mode in Lighting.entries) Choice(mode.title,mode==light) { setLight(mode) }
                }
                Toggle("Beim Navigieren anlassen","Pausen und das Ziel geben es wieder frei.",keep) {
                    Power.keepOn.value=it; store.edit { putBoolean("keepOn",it) }
                }
                Toggle("Auf langen Abschnitten dimmen","Vor Abbiegungen und bei Berührung wird es wieder hell. In der Sonne bleibt es hell.",dim) {
                    Power.adaptiveDisplay.value=it; store.edit { putBoolean("adaptiveDisplay",it) }
                }
            }
            Block("Karte unterwegs") {
                Toggle("Norden oben","Sonst dreht sich die Karte mit der Fahrtrichtung.",north) { setNorth() }
                Text("Nach dem Verschieben zurück zur Position")
                Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    for(seconds in listOf(0,15,30)) Choice(if(seconds==0) "Nie" else "Nach $seconds s",recenter==seconds) {
                        recenter=seconds; store.edit { putInt("recenter",seconds) }
                    }
                }
            }
            Block("Hinweise unterwegs") {
                Toggle("Vibration","Links einmal lang, rechts zweimal kurz. Wenden und Kreisverkehr dreimal.",haptics) {
                    haptics=it; store.edit { putBoolean("vibrate",it) }
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Stimme")
                        Note("Ansagen nutzen die deutsche Offline-Stimme von Android.")
                    }
                    FilledTonalButton(onClick={context.openVoiceSettings()}) { Text("Prüfen") }
                }
            }
            Block("Akku") {
                Toggle("Akkusparmodus","Position alle 1–4 Sekunden, je nach Tempo, GPS und nächster Abbiegung.",saver) {
                    Power.saver.value=it; store.edit { putBoolean("power",it) }
                }
            }
            Block("Sicherung") {
                Note("Orte, Strecken, Vorlieben und dein Tempo als Datei. Touren sicherst du einzeln als GPX.")
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick={export.launch("Biker-Sicherung.json")},modifier=Modifier.weight(1f)) { Text("Speichern") }
                    FilledTonalButton(onClick={import.launch(arrayOf("application/json","*/*"))},enabled=!riding,modifier=Modifier.weight(1f)) { Text("Einspielen") }
                }
            }
            Text("Alles bleibt auf diesem Gerät. Netz braucht Biker nur zum Laden von Karten.\n© OpenStreetMap · ODbL · OpenFreeMap · © OpenMapTiles · GeoNames · BRouter",
                Modifier.padding(horizontal=4.dp,vertical=16.dp),fontSize=13.sp,lineHeight=18.sp,color=bikerColors.onSurfaceVariant)
        }
    }
}

// InputStream.readNBytes needs API 33.
private fun java.io.InputStream.readNBytesCompat(limit:Int):ByteArray {
    val out=java.io.ByteArrayOutputStream()
    val buffer=ByteArray(16384)
    while(true) {
        val n=read(buffer)
        if(n<0) return out.toByteArray()
        require(out.size()+n<=limit)
        out.write(buffer,0,n)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun BikeChips(bike:Bike,choose:(Bike)->Unit) {
    FlowRow(horizontalArrangement=Arrangement.spacedBy(7.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
        for(item in Bike.entries) Choice(item.title,item==bike) { choose(item) }
    }
}
