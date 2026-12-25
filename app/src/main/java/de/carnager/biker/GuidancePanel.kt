package de.carnager.biker

import androidx.core.content.edit

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong

private fun distance(m: Int) = if (m < 1000) "$m m" else String.format(Locale.GERMANY, "%.1f km", m / 1000.0)

@Composable
private fun TurnSign(arrow:String,small:Boolean=false) {
    val data=when(arrow) {
        "←","→" -> "M46 54V30Q46 20 34 20H8M22 6L8 20L22 34"
        "↖","↗" -> "M44 54V40Q44 34 38 28L13 7M13 26V7H32"
        "↙","↘" -> "M49 54V15Q49 3 38 12L9 37M9 18V37H28"
        "↶" -> "M49 54V25A18 18 0 0 0 13 25V43M3 32L13 43L24 32"
        "↑" -> "M30 54V6M15 21L30 6L45 21"
        "⟳" -> "M30 55V44A17 17 0 1 1 46 32M37 24L46 33L55 24"
        else -> null
    }
    val tint=lime
    if(data==null) Text(arrow,color=tint,fontSize=if(small) 18.sp else 32.sp)
    else {
        val path=remember(data) { androidx.compose.ui.graphics.vector.PathParser().parsePathString(data).toPath() }
        androidx.compose.foundation.Canvas(Modifier.size(if(small) 21.dp else 54.dp)) {
            val scale=size.width/60
            val mirror=arrow in listOf("→","↗","↘")
            withTransform({
                if(mirror) translate(size.width,0f)
                scale(if(mirror) -scale else scale,scale,androidx.compose.ui.geometry.Offset.Zero)
            }) {
                drawPath(path,tint,style=Stroke(7.5f,cap=StrokeCap.Round,join=StrokeJoin.Round))
            }
        }
    }
}

@Composable
fun Maneuver(ride:Ride,night:Boolean) {
    val g=ride.guidance
    val quiet=g.distance!=null && g.distance>650 && g.then==null
    Surface(color=if(night) Color(0xff102b31) else forest,contentColor=Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=if(quiet) 10.dp else 14.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                if(g.arrow.isNotBlank()) TurnSign(g.arrow,quiet)
                Column(Modifier.weight(1f)) {
                    g.distance?.let {
                        Text(distance(it),fontSize=if(quiet) 25.sp else 36.sp,lineHeight=if(quiet) 29.sp else 39.sp,fontWeight=FontWeight.Bold)
                    }
                    Text(g.text,fontSize=if(quiet) 16.sp else 19.sp,lineHeight=23.sp,fontWeight=FontWeight.SemiBold,maxLines=2)
                }
            }
            if(g.then!=null && g.thenMeters!=null) {
                HorizontalDivider(Modifier.padding(vertical=7.dp),color=Color.White.copy(.22f))
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    TurnSign(g.then.arrow,true)
                    Text("Nach ${distance(g.thenMeters)} · ${g.then.text}",fontSize=15.sp)
                }
            }
        }
    }
}

@Composable
fun GuidancePanel(ride: Ride, night: Boolean, following: Boolean,
                  mute: () -> Unit, pause:()->Unit, center: () -> Unit, menu: () -> Unit) {
    val g=ride.guidance
    val accent=if(night) Color(0xff81e6ca) else forest
    val remaining=g.remaining
    val minutes=if(remaining!=null && ride.route.meters>0 && !ride.route.trackOnly)
        (ride.route.seconds.toDouble()*remaining/ride.route.meters/60).roundToLong().coerceAtLeast(1) else null
    Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=12.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) {
            if(remaining!=null && !g.arrived) {
                Text(distance(remaining),fontSize=23.sp,fontWeight=FontWeight.Bold,color=accent)
                if(minutes!=null) {
                    val eta=LocalTime.now().plusMinutes(minutes).format(DateTimeFormatter.ofPattern("HH:mm"))
                    Text("$minutes Min. · $eta Uhr",fontSize=14.sp)
                } else Text("GPX-Track",fontSize=14.sp)
            } else Text(if(g.arrived) "Ziel erreicht" else "Navigation",color=accent,fontWeight=FontWeight.Bold)
        }
        @Composable fun control(label:String,symbol:Symbol,click:()->Unit) {
            FilledTonalIconButton(onClick=click,modifier=Modifier.size(48.dp).semantics { contentDescription=label },
                colors=IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor=if(night) Color(0xff223543) else bikerColors.surfaceContainerLow,
                    contentColor=accent)) { Glyph(symbol,23.dp) }
        }
        control(if(following) "Übersicht" else "Zentrieren",if(following) Symbol.Fit else Symbol.Locate,center)
        if(ride.voice) control(if(ride.muted) "Ton an" else "Stumm",if(ride.muted) Symbol.Silent else Symbol.Sound,mute)
        if(!g.arrived) control(if(ride.paused) "Fortsetzen" else "Pause",if(ride.paused) Symbol.Play else Symbol.Pause,pause)
        control("Mehr",Symbol.More,menu)
    }
}

@Composable
fun RideMenu(ride: Ride, light: Lighting, choose: (Lighting)->Unit, north: Boolean,
             toggleNorth: ()->Unit, tools: ()->Unit, add: ()->Unit, skip: ()->Unit, undo: ()->Unit, stop:()->Unit, close: ()->Unit) {
    val next = ride.remainingStops().firstOrNull()
    val enabled = ride.fix!=null && !ride.updating && !ride.guidance.arrived
    AlertDialog(onDismissRequest=close,title={ Text("Fahrt") },text={
        Column(Modifier.verticalScroll(rememberScrollState())) {
            val context=androidx.compose.ui.platform.LocalContext.current
            val prefs=remember { context.getSharedPreferences("navigation",0) }
            var haptics by remember { mutableStateOf(prefs.getBoolean("vibrate",false)) }
            var timeout by remember { mutableIntStateOf(prefs.getInt("recenter",15)) }
            Text("Kartenhelligkeit")
            Row {
                Lighting.entries.forEach { mode ->
                    TextButton(onClick={ choose(mode) },contentPadding=PaddingValues(horizontal=6.dp)) {
                        Text((if (mode==light) "✓ " else "")+mode.title)
                    }
                }
            }
            Row(verticalAlignment=Alignment.CenterVertically) {
                Text("Norden oben",Modifier.weight(1f))
                Switch(north,{ toggleNorth() })
            }
            TextButton(onClick={
                timeout=when(timeout) { 0->15; 15->30; else->0 }
                prefs.edit { putInt("recenter",timeout) }
            }) { Text("Zentrieren · "+if(timeout==0) "Aus" else "nach $timeout s") }
            if(!ride.route.trackOnly) {
                Row(verticalAlignment=Alignment.CenterVertically) {
                    Text("Vibration",Modifier.weight(1f))
                    Switch(haptics,{ haptics=it;prefs.edit { putBoolean("vibrate",it) } })
                }
                Text("Links einmal lang, rechts zweimal kurz. Wenden und Kreisverkehr dreimal.",fontSize=13.sp,lineHeight=16.sp)
            }
            HorizontalDivider()
            TextButton(onClick=tools) { Text("Touren · GPX · Akkusparen") }
            if (!ride.route.trackOnly) {
            if (next!=null) {
                Text("Nächster Stopp · ${next.name}",Modifier.padding(top=10.dp))
                TextButton(onClick=skip,enabled=enabled) { Text("Stopp überspringen") }
            }
            if (ride.preferences.blocked.isNotEmpty()) {
                TextButton(onClick=undo,enabled=enabled) { Text("Letzte Umleitung aufheben") }
            }
            TextButton(onClick=add,enabled=enabled) { Text("+ Zwischenziel suchen") }
            Text(if (enabled) "Für eine Umleitung oder einen Stopp lange auf die Karte drücken."
                else "Für Änderungen ist eine aktuelle GPS-Position nötig.")
            if (!ride.voice) Text("Keine deutsche Offline-Stimme verfügbar",fontSize=13.sp)
            } else Text("Originaler GPX-Verlauf ohne Abbiegehinweise und Neuberechnung.")
        }
    },dismissButton={ TextButton(onClick=stop) { Text("Fahrt beenden",color=MaterialTheme.colorScheme.error) } },
        confirmButton={ TextButton(onClick=close) { Text("Schließen") } })
}
