package de.carnager.biker

import android.graphics.PointF
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.maplibre.android.maps.MapLibreMap

internal data class Review(val section:RoadSection,val suggestion:Suggestion?=null)
internal class Editor(val route:Route) {
    val path=PathMeasure(route.points)
    var first by mutableStateOf<Hit?>(null)
    var second by mutableStateOf<Hit?>(null)
    var details by mutableStateOf(false)
    var hint by mutableStateOf("")
    fun selected():List<Position>? {
        val a=first ?: return null
        val b=second ?: return null
        return path.slice(a.along,b.along)
    }
    fun tap(hit:Hit?) {
        hint=""
        val start=first
        if(hit==null) { hint="Blaue Linie antippen"; return }
        if(start==null || second!=null) {
            first=hit
            second=null
        } else {
            if(kotlin.math.abs(start.along-hit.along) !in 30.0..3000.0) {
                hint="Abschnitt zwischen 30 m und 3 km wählen"
                return
            }
            second=hit
        }
    }
}

@Composable
internal fun EditOverlay(map:MapLibreMap,edit:Editor,move:(Position,Int)->Unit) {
    val latest by rememberUpdatedState(move)
    var drag by remember(edit) { mutableStateOf<Offset?>(null) }
    var origin by remember(edit) { mutableStateOf<Offset?>(null) }
    fun geo(p:Offset)=map.projection.fromScreenLocation(PointF(p.x,p.y)).let { Position(it.longitude,it.latitude) }
    fun hit(p:Offset,threshold:Float):Hit? {
        val point=geo(p)
        return edit.path.nearest(point).takeIf { it.gap<=threshold*map.projection.getMetersPerPixelAtLatitude(point.lat) }
    }
    Canvas(Modifier.fillMaxSize()
        .pointerInput(edit,map) { detectTapGestures { edit.tap(hit(it,24.dp.toPx())) } }
        .pointerInput(edit,map) {
            awaitEachGesture {
                val down=awaitFirstDown(requireUnconsumed=false)
                val from=hit(down.position,24.dp.toPx())
                val moved=awaitTouchSlopOrCancellation(down.id) { change,_ -> change.consume() }
                    ?: return@awaitEachGesture
                if (from==null) {
                    var last=down.position
                    fun pan(next:Offset) {
                        val delta=next-last
                        map.scrollBy(delta.x,delta.y)
                        last=next
                    }
                    pan(moved.position)
                    drag(moved.id) { change -> pan(change.position); change.consume() }
                    return@awaitEachGesture
                }
                origin=down.position
                drag=moved.position
                val released=drag(moved.id) { change -> drag=change.position; change.consume() }
                val end=drag
                drag=null
                origin=null
                if(released && end!=null && (end-down.position).getDistance()>16.dp.toPx())
                    latest(geo(end),edit.route.stops.count { it.index<from.edge })
            }
        }) {
        val from=origin ?: return@Canvas
        val end=drag ?: return@Canvas
        drawLine(forest,from,end,3.dp.toPx())
        drawCircle(Color.White,13.dp.toPx(),end)
        drawCircle(forest,9.dp.toPx(),end)
    }
}

@Composable
internal fun EditControls(editor:Editor,save:(RoadSection)->Unit,exit:()->Unit) {
    val line=editor.selected()
    Column(Modifier.fillMaxWidth().padding(horizontal=16.dp,vertical=10.dp)) {
        Row(verticalAlignment=Alignment.CenterVertically) {
            Text("Strecke bearbeiten",Modifier.weight(1f),style=MaterialTheme.typography.titleMedium)
            TextButton(onClick=exit) { Text("Fertig") }
        }
        Text(editor.hint.ifBlank { when {
            line!=null -> "Abschnitt · "+tourDistance(PathMeasure(line).total)
            editor.first!=null -> "Ende auf der blauen Linie antippen"
            else -> "Blaue Linie auf eine Straße ziehen oder zwei Punkte auf der Linie antippen."
        } },fontSize=14.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()),verticalAlignment=Alignment.CenterVertically) {
            if(line!=null) {
                TextButton(onClick={save(RoadSection(line,false))}) { Text("Bevorzugen") }
                TextButton(onClick={save(RoadSection(line,true))}) { Text("Meiden") }
            }
            if(editor.first!=null) TextButton(onClick={editor.first=null;editor.second=null;editor.hint=""}) {Text("Zurücksetzen")}
            else FilterChip(selected=editor.details,onClick={editor.details=!editor.details},
                label={Text("Steigung und Belag")})
        }
        if(editor.details) {
            Text("Rot ab +6 % · Türkis ab −6 % · Gelb gestrichelt für Pflaster und Naturwege",fontSize=13.sp,lineHeight=17.sp)
            if(editor.route.terrain?.heights.isNullOrEmpty()) Text("Höhendaten unvollständig",fontSize=13.sp)
        }
    }
}

@Composable
internal fun ReviewControls(review:Review,apply:(RoadSection?)->Unit,cancel:()->Unit) {
    val section=review.section
    val suggestion=review.suggestion
    Column(Modifier.padding(14.dp)) {
        Text(if(suggestion!=null) "In ${suggestion.count} Fahrten · Abschnitt "+(if(section.avoid) "meiden?" else "bevorzugen?")
            else "Gespeicherter Abschnitt",style=MaterialTheme.typography.titleMedium)
        Text(tourDistance(PathMeasure(section.points).total)+" · "+(if(section.avoid) "Meiden" else "Bevorzugen")+
            " · beide Richtungen",fontSize=14.sp)
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            if(suggestion!=null) {
                TextButton(onClick={apply(section)}) { Text("Ja") }
                TextButton(onClick={apply(null)}) { Text("Nein") }
                TextButton(onClick=cancel) { Text("Später") }
            } else {
                TextButton(onClick={apply(section.copy(avoid=!section.avoid))}) { Text(if(section.avoid) "Bevorzugen" else "Meiden") }
                TextButton(onClick={apply(null)}) { Text("Löschen") }
                TextButton(onClick=cancel) { Text("Fertig") }
            }
        }
    }
}
