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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.annotation.StringRes
import kotlin.math.roundToInt

enum class Mark(@param:StringRes private val label: Int) {
    PREFER(R.string.prefer), AVOID(R.string.avoid);
    val title get() = str(label)
}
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
            Text(listOfNotNull(terrain.stairs.takeIf { it>0 }?.let { count(R.plurals.stairs,it) },
                str(R.string.cycle_share,(terrain.cycleMeters*100.0/route.meters.coerceAtLeast(1)).roundToInt())).joinToString("  ·  "),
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
        Text(str(R.string.height_profile,t.climb,t.descent),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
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
            Text(str(R.string.start),style=MaterialTheme.typography.bodySmall)
            Text(str(R.string.above_sea,"${low.roundToInt()}–${high.roundToInt()}"),style=MaterialTheme.typography.bodySmall)
            Text(routeLength(route.meters),style=MaterialTheme.typography.bodySmall)
        }
    } else Text(str(R.string.heights_missing))
    Text(str(R.string.ways_surface),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
    Text(str(R.string.way_kinds,routeLength(t.cycleMeters),routeLength(t.majorMeters))+
        if(t.stairs>0) "\n"+str(R.string.stairs_push,count(R.plurals.stairs,t.stairs),"${t.stepMeters} m") else "")
    for ((kind,metres) in t.surfaces.entries.sortedByDescending { it.value }) {
        Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
            Text(kind.title,style=MaterialTheme.typography.bodyMedium)
            Text(routeLength(metres),style=MaterialTheme.typography.bodyMedium)
        }
    }
    if (route.via.isNotEmpty()) Text(str(R.string.wishes_used,route.via.size),color=pine)
}

@Composable
internal fun RoutingPanel(profile: Profile, preferences: Preferences, options: Map<Profile,Route>, comparing:Boolean, dismiss: ()->Unit,
                 learning:Learning,review:(Review)->Unit,
                 apply: (Profile,Preferences,Mark?)->Unit) {
    var selected by remember { mutableStateOf(profile) }
    var draft by remember { mutableStateOf(preferences) }
    Page(str(R.string.route_profile),dismiss) {
            Column(Modifier.weight(1f).padding(horizontal=20.dp)) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Text(str(R.string.my_bike),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    BikeChips(draft.bike) { draft=draft.copy(bike=it) }
                    Text(draft.bike.description,style=MaterialTheme.typography.bodySmall)
                    for (choice in Profile.entries) {
                        val r = options[choice]
                        Surface(onClick={ selected=choice },shape=RoundedCornerShape(14.dp),
                            color=if (selected==choice) mist else bikerColors.surfaceContainerLow,
                            border=if (selected==choice) BorderStroke(1.dp,pine) else null) {
                            Column(Modifier.fillMaxWidth().padding(12.dp)) {
                                Row(verticalAlignment=Alignment.CenterVertically) {
                                    Text(choice.title,Modifier.weight(1f),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold,color=pine)
                                    if (r != null) Text(listOfNotNull(routeLength(r.meters),
                                        str(R.string.minutes,r.minutes),
                                        r.terrain?.climb?.let { "↑ $it m" }).joinToString(" · "),fontSize=13.sp)
                                }
                                Text(choice.description,style=MaterialTheme.typography.bodySmall)
                                if (r?.terrain!=null) {
                                    Text(listOfNotNull(r.calmShare?.let { str(R.string.quiet_share,it) },str(R.string.cycle_share,r.cycleShare),str(R.string.main_road_length,routeLength(r.terrain.majorMeters))).joinToString(" · "),
                                        fontSize=13.sp,color=pine)
                                    val base=options[selected]
                                    if (base!=null && choice!=selected && r.points==base.points)
                                        Text(str(R.string.same_course,selected.title),style=MaterialTheme.typography.bodySmall)
                                } else if(comparing) Text(str(R.string.route_pending),style=MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (options.isNotEmpty()) Text(str(R.string.times_for,preferences.bike.title,preferences.bike.power,(preferences.bike.power*1.65).roundToInt()),
                        style=MaterialTheme.typography.bodySmall)
                    if (draft!=preferences && options.isNotEmpty()) Text(str(R.string.before_change),color=pine)
                    options[selected]?.let { TerrainView(it) }
                    HorizontalDivider()
                    Text(str(R.string.avoid_always),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    @Composable fun Avoid(title: String, on: Boolean, change: (Boolean)->Unit) {
                        Row(Modifier.fillMaxWidth().heightIn(min=44.dp).toggleable(on,role=Role.Checkbox,onValueChange=change),
                            verticalAlignment=Alignment.CenterVertically) {
                            Checkbox(on,null)
                            Text(title,Modifier.padding(start=12.dp))
                        }
                    }
                    if(!draft.bike.carriesNothing) Avoid(str(R.string.stairs_title),draft.noSteps) { draft=draft.copy(noSteps=it) }
                    Avoid(str(R.string.steep_climbs),draft.flat) { draft=draft.copy(flat=it) }
                    Avoid(str(R.string.rough_ways),draft.smooth) { draft=draft.copy(smooth=it) }
                    Avoid(str(R.string.main_roads),draft.quiet) { draft=draft.copy(quiet=it) }
                    HorizontalDivider()
                    var expert by rememberSaveable { mutableStateOf(false) }
                    TextButton(onClick={expert=!expert}) {
                        Text(if(expert) str(R.string.hide_expert) else str(R.string.show_expert))
                        Glyph(if(expert) Symbol.Up else Symbol.Down,16.dp)
                    }
                    if(expert) {
                    Text(str(R.string.my_sections),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    Text(str(R.string.my_sections_hint),fontSize=13.sp)
                    for(section in preferences.sections) {
                        val action=if(section.avoid) str(R.string.avoid) else str(R.string.prefer)
                        TextButton(onClick={review(Review(section))},enabled=draft==preferences) {
                            Text("$action · ${tourDistance(PathMeasure(section.points).total)} · ${section.points.first().coordinates()}")
                        }
                    }
                    var enabled by remember { mutableStateOf(learning.enabled) }
                    Row(verticalAlignment=Alignment.CenterVertically) {
                        Text(str(R.string.learn),Modifier.weight(1f))
                        Switch(enabled,{ enabled=it; learning.enabled=it })
                    }
                    Text(str(R.string.learn_hint),fontSize=13.sp)
                    if(enabled) {
                        val items=remember(enabled) { learning.read() }
                        for(item in items.filter { !it.dismissed && it.count>=4 }) {
                            TextButton(onClick={review(Review(item.section,item))},enabled=draft==preferences) {
                                Text(count(R.plurals.suggestion_rides,item.count)+" · "+if(item.section.avoid) str(R.string.avoid) else str(R.string.prefer))
                            }
                        }
                    }
                    HorizontalDivider()
                    Text(str(R.string.my_points),style=MaterialTheme.typography.titleMedium,fontWeight=FontWeight.Bold)
                    Text(str(R.string.my_points_hint),style=MaterialTheme.typography.bodySmall)
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        for (mark in Mark.entries) OutlinedButton(onClick={apply(selected,draft,mark)}) {
                            Text("+ ${mark.title}")
                        }
                    }
                    for (mark in Mark.entries) {
                        val points = if (mark==Mark.PREFER) draft.preferred else draft.avoided
                        for (point in points) Row(verticalAlignment=Alignment.CenterVertically) {
                            Text("${mark.title} · ${point.coordinates()}",Modifier.weight(1f),fontSize=13.sp)
                            IconAction(Symbol.Trash,str(R.string.remove_point),bikerColors.onSurfaceVariant) {
                                draft=if (mark==Mark.PREFER) draft.copy(preferred=points-point)
                                    else draft.copy(avoided=points-point)
                            }
                        }
                    }
                    }
                }
                Button(onClick={apply(selected,draft,null)},modifier=Modifier.fillMaxWidth().padding(vertical=8.dp).heightIn(min=50.dp)) {
                    Text(if (draft!=preferences && options.isNotEmpty()) str(R.string.recalculate) else str(R.string.apply))
                }
            }
    }
}
