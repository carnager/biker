package de.carnager.biker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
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
    // While the position is unclear, keep showing the last confirmed turn, greyed out.
    val held=ride.guidance.held
    val g=held ?: ride.guidance
    val quiet=g.distance!=null && g.distance>650 && g.then==null
    Surface(color=if(night) Color(0xff102b31) else forest,contentColor=Color.White) {
        Column(Modifier.fillMaxWidth().padding(horizontal=18.dp,vertical=if(quiet) 10.dp else 14.dp)) {
            if(held!=null) Text(ride.guidance.text,Modifier.padding(bottom=6.dp),color=lime,fontSize=16.sp,fontWeight=FontWeight.SemiBold)
            Row(Modifier.alpha(if(held!=null) .55f else 1f),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                if(g.arrow.isNotBlank()) TurnSign(g.arrow,quiet)
                Column(Modifier.weight(1f)) {
                    g.distance?.let {
                        Text(distance(it),fontSize=if(quiet) 25.sp else 36.sp,lineHeight=if(quiet) 29.sp else 39.sp,fontWeight=FontWeight.Bold)
                    }
                    Text(g.street ?: g.text,fontSize=if(quiet) 17.sp else 22.sp,lineHeight=26.sp,fontWeight=FontWeight.SemiBold,maxLines=2)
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
    val remaining=ride.steady.remaining
    val minutes=ride.minutesLeft()
    Row(Modifier.fillMaxWidth().padding(horizontal=14.dp,vertical=12.dp),
        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
        Column(Modifier.weight(1f)) {
            if(remaining!=null && !g.arrived) {
                Text(distance(remaining),fontSize=23.sp,fontWeight=FontWeight.Bold,color=accent)
                if(minutes!=null) {
                    val eta=LocalTime.now().plusMinutes(minutes).format(DateTimeFormatter.ofPattern("HH:mm"))
                    Text("${durationText(minutes.toInt())} · $eta Uhr",fontSize=14.sp)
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
        else if(ride.voiceMissing && !ride.route.trackOnly) control("Stimme fehlt",Symbol.Silent,menu)
        if(!g.arrived) control(if(ride.paused) "Fortsetzen" else "Pause",if(ride.paused) Symbol.Play else Symbol.Pause,pause)
        control("Mehr",Symbol.More,menu)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RideMenu(ride:Ride,add:()->Unit,nearby:()->Unit,skip:()->Unit,undo:()->Unit,tours:()->Unit,
                      settings:()->Unit,voice:()->Unit,stop:()->Unit,close:()->Unit) {
    val next=ride.remainingStops().firstOrNull { it.name!=ROUTE_POINT }
    val ready=ride.fix!=null && !ride.updating && !ride.guidance.arrived
    ModalBottomSheet(onDismissRequest=close,sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
        containerColor=bikerColors.surface,contentColor=bikerColors.onSurface) {
        // Big targets. This menu is used with gloves and on rough roads.
        @Composable fun RowScope.tile(symbol:Symbol,title:String,on:Boolean=true,action:()->Unit) {
            Surface(onClick=action,enabled=on,modifier=Modifier.weight(1f).heightIn(min=76.dp),shape=RoundedCornerShape(20.dp),
                color=bikerColors.surfaceContainerHigh,contentColor=if(on) accent else bikerColors.outline) {
                Column(Modifier.padding(10.dp),horizontalAlignment=Alignment.CenterHorizontally,
                    verticalArrangement=Arrangement.spacedBy(5.dp,Alignment.CenterVertically)) {
                    Glyph(symbol,25.dp)
                    Text(title,fontSize=15.sp,lineHeight=18.sp,fontWeight=FontWeight.SemiBold,
                        textAlign=androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal=16.dp).padding(bottom=20.dp),
            verticalArrangement=Arrangement.spacedBy(10.dp)) {
            if(!ride.route.trackOnly) {
                Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    tile(Symbol.Search,"Stopp suchen",ready,add)
                    tile(Symbol.Pin,"In der Nähe",true,nearby)
                }
                if(next!=null || ride.preferences.blocked.isNotEmpty()) Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    if(next!=null) tile(Symbol.Nav,"${next.name.take(24)} überspringen",ready,skip)
                    if(ride.preferences.blocked.isNotEmpty()) tile(Symbol.Reset,"Letzte Sperre aufheben",ready,undo)
                }
                Text(if(ready) "Lange auf die Karte drücken, um dort zu stoppen oder die Stelle zu meiden."
                    else "Änderungen sind möglich, sobald GPS und Route bereit sind.",fontSize=14.sp,color=bikerColors.onSurfaceVariant)
            } else Text("Du folgst dem GPX-Track im Original, ohne Abbiegehinweise und Neuberechnung.",fontSize=14.sp)
            Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                tile(Symbol.Route,"Touren",true,tours)
                tile(Symbol.Settings,"Einstellungen",true,settings)
            }
            if(ride.voiceMissing && !ride.route.trackOnly) OutlinedButton(onClick=voice,modifier=Modifier.fillMaxWidth().heightIn(min=52.dp)) {
                Glyph(Symbol.Silent,20.dp); Text("  Deutsche Stimme installieren")
            }
            Button(onClick=stop,modifier=Modifier.fillMaxWidth().heightIn(min=60.dp),shape=RoundedCornerShape(20.dp),
                colors=ButtonDefaults.buttonColors(containerColor=Color(0xff982e39),contentColor=Color.White)) {
                Text("Fahrt beenden",fontSize=17.sp,fontWeight=FontWeight.Bold)
            }
        }
    }
}
