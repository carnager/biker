package de.carnager.biker

import androidx.annotation.StringRes
import btools.router.OsmTrack
import btools.router.wayTags
import kotlin.math.*

enum class SurfaceKind(@param:StringRes private val label: Int) {
    PAVED(R.string.surface_paved), STONES(R.string.surface_stones), GRAVEL(R.string.surface_gravel),
    OTHER(R.string.surface_other), UNKNOWN(R.string.surface_unknown);
    val title get() = str(label)
}

// How it feels to ride there. Based on mapped road type, cycle infrastructure
// and the traffic estimate that BRouter derives from OSM.
enum class Comfort(@param:StringRes private val label:Int,val color:String) {
    PATH(R.string.comfort_path,"#0f9d6b"), QUIET(R.string.comfort_quiet,"#7dbb3c"),
    MIXED(R.string.comfort_mixed,"#f0a11c"), BUSY(R.string.comfort_busy,"#d43d2f");
    val title get()=str(label)
}

internal val majorRoads=setOf("primary","primary_link","secondary","secondary_link","trunk","trunk_link")
private val sides=listOf("cycleway","cycleway:left","cycleway:right","cycleway:both")
internal fun Map<String,String>.hasTrack()=sides.any { this[it]=="track" }
internal fun Map<String,String>.isBikeway():Boolean {
    val road=this["highway"]
    return road=="cycleway" || this["bicycle_road"]=="yes" || this["cyclestreet"]=="yes" || hasTrack() ||
        road in setOf("path","footway","track") && this["bicycle"]=="designated"
}
internal fun Map<String,String>.comfort():Comfort {
    val road=this["highway"]
    val lane=sides.any { this[it] in setOf("lane","share_busway") }
    val traffic=this["estimated_traffic_class"]?.toIntOrNull()
    return when {
        isBikeway() || road==null || road in setOf("path","footway","track","pedestrian","steps","bridleway") -> Comfort.PATH
        road in majorRoads -> if(lane || traffic!=null && traffic<=2) Comfort.MIXED else Comfort.BUSY
        road.startsWith("tertiary") -> if((traffic ?: 0)>=5 && !lane) Comfort.BUSY else Comfort.MIXED
        (traffic ?: 0)>=5 -> Comfort.MIXED
        else -> Comfort.QUIET
    }
}

data class Height(val distance: Double, val meters: Double)
data class Terrain(val climb: Int?, val descent: Int?, val heights: List<Height>,
                   val surfaces: Map<SurfaceKind,Int>, val cycleMeters: Int, val majorMeters: Int,
                   val edges:List<SurfaceKind> = emptyList(), val comfort:List<Comfort> = emptyList(),
                   val calmMeters:Int=0, val stepMeters:Int=0, val stairs:Int=0)

internal fun OsmTrack.terrain(points: List<Position>): Terrain {
    val heights = mutableListOf<Height>()
    val edges=MutableList(points.size-1) { SurfaceKind.UNKNOWN }
    val lengths = mutableMapOf<SurfaceKind,Double>()
    var total = 0.0
    var cycle = 0.0
    var major = 0.0
    var previous = ""
    val feel=MutableList(points.size-1) { Comfort.QUIET }
    var calm=0.0
    var steps=0.0
    var stairs=0
    var onSteps=false
    var comfort=Comfort.QUIET
    var kind = SurfaceKind.UNKNOWN
    var bike = false
    var arterial = false
    for ((i,node) in nodes.withIndex()) {
        val length = if (i==0) 0.0 else points[i-1].distance(points[i])
        total += length
        if (node.getSElev() != Short.MIN_VALUE) heights.add(Height(total,node.elev))
        if (length==0.0) continue
        val tags = node.wayTags()
        if (tags != previous) {
            previous = tags
            val fields = tags.split(' ').associate { it.substringBefore('=') to it.substringAfter('=') }
            val road = fields["highway"]
            bike = fields.isBikeway()
            arterial = road in majorRoads
            comfort=fields.comfort()
            if(road=="steps" && !onSteps) stairs++
            onSteps=road=="steps"
            kind = when (fields["surface"]) {
                null,"" -> SurfaceKind.UNKNOWN
                "paved","asphalt","concrete" -> SurfaceKind.PAVED
                "sett","cobblestone","paving_stones" -> SurfaceKind.STONES
                "fine_gravel","compacted","gravel","unpaved","ground","earth","dirt","sand","mud","grass","pebblestone" -> SurfaceKind.GRAVEL
                else -> SurfaceKind.OTHER
            }
        }
        edges[i-1]=kind
        feel[i-1]=comfort
        if(comfort<=Comfort.QUIET) calm+=length
        if(onSteps) steps+=length
        lengths[kind] = (lengths[kind] ?: 0.0) + length
        if (bike) cycle += length
        if (arterial) major += length
    }
    fun meters(d: Double) = (d*distance/total.coerceAtLeast(1.0)).roundToInt()
    val complete = heights.size == nodes.size && heights.size > 1
    return Terrain(ascend.takeIf { complete }, (ascend-plainAscend).coerceAtLeast(0).takeIf { complete },
        if (complete) heights else emptyList(), lengths.mapValues { meters(it.value) }, meters(cycle), meters(major),edges,
        feel,meters(calm),meters(steps),stairs)
}
