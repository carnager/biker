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
    catch(_:Exception) { Toast.makeText(this,str(R.string.open_tts),Toast.LENGTH_LONG).show() }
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

private tailrec fun Context.findActivity():android.app.Activity?=when(this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}

@OptIn(ExperimentalLayoutApi::class)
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
            toast(if(done) str(R.string.backup_saved) else str(R.string.backup_failed))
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
            if(pending==null) toast(str(R.string.backup_unreadable))
        }
    }
    pending?.let { text ->
        Confirm(str(R.string.restore_title),str(R.string.restore_text),
            str(R.string.restore),{pending=null},danger=false) {
            pending=null
            if(runCatching { Backup.restore(context,text) }.isSuccess) restored() else toast(str(R.string.restore_failed))
        }
    }
    Page(str(R.string.settings),close) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=24.dp)) {
            Block(str(R.string.my_bike)) {
                BikeChips(prefs.bike) { library.configure(library.defaultProfile,prefs.copy(bike=it)) }
                Note(prefs.bike.description+(if(riding) " · "+str(R.string.next_ride) else ""))
                if(!prefs.bike.carriesNothing) Toggle(str(R.string.avoid_stairs),str(R.string.avoid_stairs_hint),prefs.noSteps) {
                    library.configure(library.defaultProfile,prefs.copy(noSteps=it))
                }
                var factor by remember(prefs.bike) { Pace.load(context,prefs.bike); mutableDoubleStateOf(Pace.factor) }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    val percent=((factor-1)*100).roundToInt()
                    Column(Modifier.weight(1f)) {
                        Text(when {
                            percent==0 -> str(R.string.pace_same)
                            percent>0 -> str(R.string.pace_slower,percent)
                            else -> str(R.string.pace_faster,abs(percent))
                        })
                        Note(str(R.string.pace_hint))
                    }
                    if(factor!=1.0) IconAction(Symbol.Reset,str(R.string.pace_reset)) { Pace.reset(context,prefs.bike);factor=1.0 }
                }
            }
            Block(str(R.string.language_title)) {
                val chosen=remember { Lang.chosen(context) }
                FlowRow(horizontalArrangement=Arrangement.spacedBy(7.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                    for(tag in listOf("")+Lang.available) Choice(if(tag.isEmpty()) str(R.string.language_auto) else Lang.nameOf(tag),tag==chosen) {
                        if(tag!=chosen && Lang.choose(context,tag)) context.findActivity()?.recreate()
                    }
                }
                Note(str(R.string.language_hint))
            }
            Block(str(R.string.display)) {
                Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    for(mode in Lighting.entries) Choice(mode.title,mode==light) { setLight(mode) }
                }
                Toggle(str(R.string.keep_on),str(R.string.keep_on_hint),keep) {
                    Power.keepOn.value=it; store.edit { putBoolean("keepOn",it) }
                }
                Toggle(str(R.string.dim),str(R.string.dim_hint),dim) {
                    Power.adaptiveDisplay.value=it; store.edit { putBoolean("adaptiveDisplay",it) }
                }
            }
            Block(str(R.string.map_riding)) {
                Toggle(str(R.string.north_up),str(R.string.north_up_hint),north) { setNorth() }
                Text(str(R.string.recenter))
                Row(horizontalArrangement=Arrangement.spacedBy(7.dp)) {
                    for(seconds in listOf(0,15,30)) Choice(if(seconds==0) str(R.string.never) else str(R.string.after_seconds,seconds),recenter==seconds) {
                        recenter=seconds; store.edit { putInt("recenter",seconds) }
                    }
                }
            }
            Block(str(R.string.cues)) {
                Toggle(str(R.string.vibration),str(R.string.vibration_hint),haptics) {
                    haptics=it; store.edit { putBoolean("vibrate",it) }
                }
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text(str(R.string.voice))
                        Note(str(R.string.voice_hint))
                    }
                    FilledTonalButton(onClick={context.openVoiceSettings()}) { Text(str(R.string.check)) }
                }
            }
            Block(str(R.string.battery)) {
                Toggle(str(R.string.battery_saver),str(R.string.battery_hint),saver) {
                    Power.saver.value=it; store.edit { putBoolean("power",it) }
                }
            }
            Block(str(R.string.backup)) {
                Note(str(R.string.backup_hint))
                Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick={export.launch(str(R.string.file_backup)+".json")},modifier=Modifier.weight(1f)) { Text(str(R.string.save)) }
                    FilledTonalButton(onClick={import.launch(arrayOf("application/json","*/*"))},enabled=!riding,modifier=Modifier.weight(1f)) { Text(str(R.string.restore)) }
                }
            }
            Text(str(R.string.privacy),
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
