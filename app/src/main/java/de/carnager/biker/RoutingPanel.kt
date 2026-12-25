package de.carnager.biker

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlin.math.roundToInt

enum class Mark(val title: String) { PREFER("Bevorzugen"), AVOID("Meiden") }
private val pine get() = bikerColors.primary
private val mist get() = bikerColors.secondaryContainer


@Composable
fun ProfileButton(profile: Profile, bike: Bike, route: Route?, open: () -> Unit) {
    Row(if(route==null) Modifier else Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
        Surface(onClick=open,color=mist,contentColor=pine,shape=RoundedCornerShape(24.dp)) {
            Row(Modifier.padding(horizontal=12.dp, vertical=8.dp),
                horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
                Glyph(Symbol.Bike,22.dp)
                Text(if(route==null) profile.title else bike.title,style=MaterialTheme.typography.titleSmall,maxLines=1)
                Glyph(Symbol.Down,16.dp)
            }
        }
        route?.terrain?.let { terrain ->
            Spacer(Modifier.weight(1f))
            Text(listOfNotNull(terrain.stairs.takeIf { it>0 }?.let { if(it==1) "1 Treppe" else "$it Treppen" },
                "${(terrain.cycleMeters*100.0/route.meters.coerceAtLeast(1)).roundToInt()} % Radwege").joinToString("  ·  "),
                color=pine,fontSize=13.sp)
        }
    }
}

@Composable
private fun TerrainView(route: Route) {
    val t = route.terrain ?: return
    if (t.heights.isNotEmpty()) {
        val low = t.heights.minOf { it.meters }
        val high = t.heights.maxOf { it.meters }
        val span = (high-low).coerceAtLeast(10.0)
        Text("Höhenprofil   ↑ ${t.climb} m    ↓ ${t.descent} m",style=MaterialTheme.typography.titleMedium)
        Canvas(Modifier.fillMaxWidth().height(100.dp)) {
            val path = Path()
            val distance = t.heights.last().distance.coerceAtLeast(1.0)
            for ((i,h) in t.heights.withIndex()) {
                val x = (size.width*h.distance/distance).toFloat()
                val y = size.height - ((size.height-8)*(h.meters-low)/span).toFloat()-4
                if (i==0) path.moveTo(x,y) else path.lineTo(x,y)
            }
            drawPath(path,pine,style=androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
            path.lineTo(size.width,size.height)
            path.lineTo(0f,size.height)
            path.close()
            drawPath(path,pine.copy(alpha=.15f))
            drawLine(pine.copy(alpha=.4f),Offset(0f,size.height),Offset(size.width,size.height))
        }
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Text("Start",style=MaterialTheme.typography.bodySmall)
            Text("${low.roundToInt()}–${high.roundToInt()} m ü. M.",style=MaterialTheme.typography.bodySmall)
            Text(routeLength(route.meters),style=MaterialTheme.typography.bodySmall)
        }
    } else Text("Höhendaten unvollständig")
    Text("Wege und Belag",style=MaterialTheme.typography.titleMedium)
    Text("${routeLength(t.cycleMeters)} Radwege und Fahrradstraßen\n${routeLength(t.majorMeters)} Hauptstraßen"+
        if(t.stairs>0) "\n${t.stairs} ${if(t.stairs==1) "Treppe" else "Treppen"} · ${t.stepMeters} m schieben oder tragen" else "")
    for ((kind,metres) in t.surfaces.entries.sortedByDescending { it.value }) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Text(kind.title,style=MaterialTheme.typography.bodyMedium)
            Text(routeLength(metres),style=MaterialTheme.typography.bodyMedium)
        }
    }
    if (route.via.isNotEmpty()) Text("Wunschpunkte berücksichtigt · ${route.via.size}",color=pine)
}

@Composable
internal fun RoutingPanel(profile: Profile, preferences: Preferences, options: Map<Profile,Route>, comparing:Boolean, dismiss: ()->Unit,
                 learning:Learning,review:(Review)->Unit,
                 apply: (Profile,Preferences,Mark?)->Unit) {
    var selected by remember { mutableStateOf(profile) }
    var draft by remember { mutableStateOf(preferences) }
    Dialog(onDismissRequest=dismiss, properties=DialogProperties(usePlatformDefaultWidth=false)) {
        Surface(color=bikerColors.surface,modifier=Modifier.fillMaxSize()) {
            Column(Modifier.systemBarsPadding().padding(horizontal=16.dp)) {
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    Text("Routenprofil",Modifier.weight(1f),style=MaterialTheme.typography.titleLarge)
                    TextButton(onClick=dismiss) { Text("Abbrechen") }
                }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text("Mein Rad",style=MaterialTheme.typography.titleMedium)
                    BikeChips(draft.bike) { draft=draft.copy(bike=it) }
                    Text(draft.bike.description,style=MaterialTheme.typography.bodySmall)
                    for (choice in Profile.entries) {
                        val r = options[choice]
                        Surface(onClick={ selected=choice },shape=RoundedCornerShape(14.dp),
                            color=if (selected==choice) mist else bikerColors.surfaceContainerLow,
                            border=if (selected==choice) BorderStroke(1.dp,pine) else null) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text(choice.title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,color=pine)
                                    if (r != null) Text(listOfNotNull(routeLength(r.meters),
                                        "${r.minutes} Min.",
                                        r.terrain?.climb?.let { "↑ $it m" }).joinToString(" · "),fontSize=13.sp)
                                }
                                Text(choice.description,style=MaterialTheme.typography.bodySmall)
                                if (r?.terrain!=null) {
                                    Text(listOfNotNull(r.calmShare?.let { "$it % ruhig" },"${r.cycleShare} % Radwege","${routeLength(r.terrain.majorMeters)} Hauptstraße").joinToString(" · "),
                                        fontSize=13.sp,color=pine)
                                    val base=options[selected]
                                    if (base!=null && choice!=selected && r.points==base.points)
                                        Text("Gleicher Verlauf wie ${selected.title}",style=MaterialTheme.typography.bodySmall)
                                } else if(comparing) Text("Berechnung …",style=MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (options.isNotEmpty()) Text("Zeiten für ${preferences.bike.title} bei ${preferences.bike.power} W, Sportlich bei ${(preferences.bike.power*1.65).roundToInt()} W, angepasst an dein Tempo.",
                        style=MaterialTheme.typography.bodySmall)
                    if (draft!=preferences && options.isNotEmpty()) Text("Werte vor Änderung der Vorlieben",color=pine)
                    options[selected]?.let { TerrainView(it) }
                    HorizontalDivider()
                    Text("Für alle Profile meiden",style=MaterialTheme.typography.titleMedium)
                    @Composable fun Avoid(title: String, on: Boolean, change: (Boolean)->Unit) {
                        Row(Modifier.fillMaxWidth().heightIn(min=44.dp).toggleable(on,role=Role.Checkbox,onValueChange=change),
                            verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(on,null)
                            Text(title,Modifier.padding(start=12.dp))
                        }
                    }
                    if(!draft.bike.carriesNothing) Avoid("Treppen",draft.noSteps) { draft=draft.copy(noSteps=it) }
                    Avoid("Steile Anstiege",draft.flat) { draft=draft.copy(flat=it) }
                    Avoid("Kopfsteinpflaster und raue Wege",draft.smooth) { draft=draft.copy(smooth=it) }
                    Avoid("Hauptstraßen",draft.quiet) { draft=draft.copy(quiet=it) }
                    HorizontalDivider()
                    var expert by rememberSaveable { mutableStateOf(false) }
                    TextButton(onClick={expert=!expert}) {
                        Text(if(expert) "Eigene Abschnitte und Lernen ausblenden" else "Eigene Abschnitte, Kartenpunkte und Lernen")
                        Glyph(if(expert) Symbol.Up else Symbol.Down,16.dp)
                    }
                    if(expert) {
                    Text("Meine Abschnitte",style=MaterialTheme.typography.titleMedium)
                    Text("Zum Auswählen auf der geplanten Route „Bearbeiten“ öffnen. Antippen zum Anzeigen und Ändern.",fontSize=13.sp)
                    for(section in preferences.sections) {
                        val action=if(section.avoid) "Meiden" else "Bevorzugen"
                        TextButton(onClick={review(Review(section))},enabled=draft==preferences) {
                            Text("$action · ${tourDistance(PathMeasure(section.points).total)} · ${section.points.first().coordinates()}")
                        }
                    }
                    var enabled by remember { mutableStateOf(learning.enabled) }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text("Aus Fahrten lernen",Modifier.weight(1f))
                        Switch(enabled,{ enabled=it; learning.enabled=it })
                    }
                    Text("Bei wiederholten Abweichungen ab vier Fahrten nachfragen. Nur kurze geplante Wegstücke und Zähler bleiben auf diesem Gerät. Ausschalten löscht Lernvorschläge, bestätigte Abschnitte bleiben.",fontSize=13.sp)
                    if(enabled) {
                        val items=remember(enabled) { learning.read() }
                        for(item in items.filter { !it.dismissed && it.count>=4 }) {
                            TextButton(onClick={review(Review(item.section,item))},enabled=draft==preferences) {
                                Text("Vorschlag · ${item.count} Fahrten · "+if(item.section.avoid) "Meiden" else "Bevorzugen")
                            }
                        }
                    }
                    HorizontalDivider()
                    Text("Persönliche Kartenpunkte",style=MaterialTheme.typography.titleMedium)
                    Text("Bis zu fünf passende Wunschpunkte dürfen zusammen bis zu 20 % Umweg kosten. Gemiedene Stellen werden im Umkreis von 45 m möglichst umfahren.",style=MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        for (mark in Mark.entries) OutlinedButton(onClick={apply(selected,draft,mark)}) {
                            Text("+ ${mark.title}")
                        }
                    }
                    for (mark in Mark.entries) {
                        val points = if (mark==Mark.PREFER) draft.preferred else draft.avoided
                        for (point in points) Row(verticalAlignment=Alignment.CenterVertically) {
                            Text("${mark.title} · ${point.coordinates()}",Modifier.weight(1f),fontSize=13.sp)
                            TextButton(onClick={
                                draft=if (mark==Mark.PREFER) draft.copy(preferred=points-point)
                                    else draft.copy(avoided=points-point)
                            }) { Text("Entfernen") }
                        }
                    }
                    }
                }
                Button(onClick={apply(selected,draft,null)},modifier=Modifier.fillMaxWidth().padding(vertical=8.dp)) {
                    Text(if (draft!=preferences && options.isNotEmpty()) "Neu berechnen" else "Übernehmen")
                }
            }
        }
    }
}
