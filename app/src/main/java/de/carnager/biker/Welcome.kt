package de.carnager.biker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

// First launch: from nothing to a usable map in two taps.
@Composable
internal fun Welcome(towns:Towns?,load:(Place)->Unit,browse:()->Unit,skip:()->Unit) {
    var home by remember { mutableStateOf<Place?>(null) }
    Dialog(skip,properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(Modifier.fillMaxSize(),color=forest,contentColor=Color.White) {
            Box(Modifier.systemBarsPadding()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement=Arrangement.spacedBy(14.dp)) {
                    Box(Modifier.fillMaxWidth().height(120.dp)) { Hills(); Glyph(Symbol.Bike,64.dp,lime) }
                    Text("Willkommen bei Biker",fontSize=30.sp,lineHeight=36.sp,fontWeight=FontWeight.Black)
                    Text("Fahrradnavigation, die ohne Netz, ohne Konto und ohne Tracking funktioniert.",fontSize=18.sp,lineHeight=25.sp)
                    Text("Dafür brauchst du einmalig eine Karte deiner Umgebung.",fontSize=16.sp,lineHeight=22.sp)
                    Surface(shape=RoundedCornerShape(22.dp),color=bikerColors.surface,contentColor=bikerColors.onSurface) {
                        Column(Modifier.fillMaxWidth().padding(18.dp),verticalArrangement=Arrangement.spacedBy(8.dp),
                            horizontalAlignment=Alignment.CenterHorizontally) {
                            val place=home
                            if(place==null) {
                                CurrentPosition { p -> home=Place(p,towns?.near(p).orEmpty().ifBlank { "Mein Standort" }) }
                                OutlinedButton(onClick=browse,modifier=Modifier.fillMaxWidth()) { Text("Ort suchen") }
                            } else {
                                val size=remember(place) { Coverage.current.catalogPlan(place.surroundings()).map { it.second }.typicalMegabytes() }
                                Text("${place.name} und Umgebung",fontWeight=FontWeight.Bold,fontSize=18.sp)
                                Text("Etwa $size MB · am besten im WLAN",fontSize=14.sp)
                                Button(onClick={load(place)},modifier=Modifier.fillMaxWidth()) { Text("Karte laden") }
                                TextButton(onClick={home=null}) { Text("Anderer Ort") }
                            }
                        }
                    }
                    TextButton(onClick=skip,modifier=Modifier.align(Alignment.CenterHorizontally),
                        colors=ButtonDefaults.textButtonColors(contentColor=lime)) { Text("Später") }
                }
            }
        }
    }
}
