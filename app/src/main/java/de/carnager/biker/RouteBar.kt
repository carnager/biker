package de.carnager.biker

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.annotation.StringRes
import kotlin.math.roundToInt

internal enum class RouteColors(@param:StringRes private val label:Int) {
    TRAFFIC(R.string.traffic), SURFACE(R.string.surface), CLIMB(R.string.gradient);
    val title get()=str(label)
}

// A run of route edges that share one colour on the map and in the legend.
internal data class Strand(val from:Int,val to:Int,val title:String,val color:String,val meters:Double)

private val surfaceColors=mapOf(SurfaceKind.PAVED to "#3f7fbf",SurfaceKind.STONES to "#8c43bb",
    SurfaceKind.GRAVEL to "#b9803a",SurfaceKind.OTHER to "#7d8a8f",SurfaceKind.UNKNOWN to "#aab4b8")

private fun List<Height>.at(m:Double):Double {
    var low=0
    var high=lastIndex
    while(high-low>1) { val mid=(low+high)/2; if(this[mid].distance<=m) low=mid else high=mid }
    val a=this[low]
    val b=this[high]
    val t=if(b.distance>a.distance) ((m-a.distance)/(b.distance-a.distance)).coerceIn(0.0,1.0) else 0.0
    return a.meters+t*(b.meters-a.meters)
}

internal fun Route.strands(mode:RouteColors):List<Strand> {
    val t=terrain ?: return emptyList()
    val path=PathMeasure(points)
    val edges:List<Pair<String,String>> = when(mode) {
        RouteColors.TRAFFIC -> t.comfort.map { it.title to it.color }
        RouteColors.SURFACE -> t.edges.map { it.title to surfaceColors.getValue(it) }
        RouteColors.CLIMB -> if(t.heights.size<2) emptyList() else List(points.size-1) { i ->
            // Look 60 m around the edge. Raw heights are too noisy for single edges.
            val middle=(path.lengths[i]+path.lengths[i+1])/2
            val from=(middle-60).coerceAtLeast(0.0)
            val to=(middle+60).coerceAtMost(path.total)
            val grade=if(to-from<40) 0.0 else (t.heights.at(to)-t.heights.at(from))/(to-from)*100
            when {
                grade>=8 -> str(R.string.grade_steep) to "#a51620"
                grade>=4 -> "4–8 %" to "#e2622b"
                grade>=1.5 -> str(R.string.grade_up) to "#f2b32c"
                grade<=-3 -> str(R.string.grade_down) to "#1b93b5"
                else -> str(R.string.grade_flat) to "#5bab58"
            }
        }
    }
    if(edges.size!=points.size-1) return emptyList()
    return buildList {
        var from=0
        for(i in 1..edges.size) if(i==edges.size || edges[i]!=edges[from]) {
            add(Strand(from,i,edges[from].first,edges[from].second,path.lengths[i]-path.lengths[from]))
            from=i
        }
    }
}

internal fun durationText(minutes:Int)=when {
    minutes<60 -> str(R.string.minutes,minutes)
    minutes%60==0 -> str(R.string.hours,minutes/60)
    else -> str(R.string.hours_minutes,minutes/60,minutes%60)
}

// One bar that shows what the ride is made of, using the colours on the map.
@Composable
internal fun RouteBar(route:Route,strands:List<Strand>,mode:RouteColors,choose:(RouteColors)->Unit) {
    Column(Modifier.fillMaxWidth().padding(vertical=4.dp),verticalArrangement=Arrangement.spacedBy(6.dp)) {
        Row(horizontalArrangement=Arrangement.spacedBy(7.dp),verticalAlignment=Alignment.CenterVertically) {
            for(item in RouteColors.entries) Choice(item.title,item==mode) { choose(item) }
        }
        if(strands.isEmpty()) { Text(str(R.string.no_details),fontSize=13.sp); return@Column }
        val parts=strands.groupBy { it.title to it.color }.map { (key,list) -> key to list.sumOf { it.meters } }
            .sortedByDescending { it.second }
        val total=parts.sumOf { it.second }.coerceAtLeast(1.0)
        Row(Modifier.fillMaxWidth().height(12.dp).clip(CircleShape).semantics {
            contentDescription=parts.joinToString { str(R.string.part_percent,it.first.first,(it.second/total*100).roundToInt()) }
        }) {
            for((key,m) in parts) if(m/total>.004) Box(Modifier.weight((m/total).toFloat()).fillMaxHeight()
                .background(Color(android.graphics.Color.parseColor(key.second))))
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            for((key,m) in parts) Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                Box(Modifier.size(9.dp).background(Color(android.graphics.Color.parseColor(key.second)),CircleShape))
                Text("${key.first} · ${routeLength(m.roundToInt())}",fontSize=13.sp)
            }
        }
    }
}

// All profiles next to each other, so choosing does not need another screen.
// Other ways with the chosen profile follow at the end.
@Composable
internal fun ProfileCards(profile:Profile,options:Map<Profile,Route>,comparing:Boolean,variants:List<Route>,variant:Route?,choose:(Pick)->Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).height(IntrinsicSize.Max).padding(vertical=2.dp),
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        for(choice in Profile.entries) {
            val route=options[choice]
            val twin=route?.let { r -> Profile.entries.takeWhile { it!=choice }.firstOrNull { options[it]?.points==r.points } }
            RouteCard(choice.title,route,choice==profile && variant==null,comparing,
                twin?.let { str(R.string.like_profile,it.title) }) { choose(Pick(choice)) }
        }
        variants.forEachIndexed { i,route ->
            RouteCard(variantTitle(i,variants.size),route,route===variant,false,null) { choose(Pick(profile,route)) }
        }
    }
}

@Composable
private fun RouteCard(title:String,route:Route?,selected:Boolean,comparing:Boolean,note:String?,choose:()->Unit) {
    Surface(onClick=choose,shape=RoundedCornerShape(16.dp),modifier=Modifier.width(132.dp).fillMaxHeight(),
        color=if(selected) bikerColors.secondaryContainer else bikerColors.surfaceContainerLow,
        contentColor=bikerColors.onSurface,
        border=if(selected) BorderStroke(2.dp,bikerColors.primary) else null) {
        Column(Modifier.padding(horizontal=11.dp,vertical=8.dp)) {
            Text(title,fontSize=13.sp,fontWeight=FontWeight.SemiBold,color=bikerColors.primary,maxLines=1)
            if(route!=null) {
                Text(route.minutes.let { if(it<60) str(R.string.minutes,it) else str(R.string.hours,String.format(Lang.locale,"%d:%02d",it/60,it%60)) },fontSize=17.sp,fontWeight=FontWeight.Bold,maxLines=1)
                Text(listOfNotNull(routeLength(route.meters),route.terrain?.climb?.let { "↑ $it m" }).joinToString(" · "),
                    fontSize=13.sp,maxLines=1)
                Text(note ?: route.calmShare?.let { str(R.string.quiet_share,it) }.orEmpty(),
                    fontSize=13.sp,maxLines=1,color=bikerColors.onSurfaceVariant)
            } else Text(if(comparing) str(R.string.calculating) else "–",fontSize=13.sp)
        }
    }
}
