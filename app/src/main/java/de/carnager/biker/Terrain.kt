package de.carnager.biker

import btools.router.OsmTrack
import btools.router.wayTags
import kotlin.math.*

enum class SurfaceKind(val title: String) {
    PAVED("Asphalt / befestigt"), STONES("Pflaster"), GRAVEL("Schotter / Natur"), OTHER("Sonstige"), UNKNOWN("Unbekannt")
}

data class Height(val distance: Double, val meters: Double)
data class Terrain(val climb: Int?, val descent: Int?, val heights: List<Height>,
                   val surfaces: Map<SurfaceKind,Int>, val cycleMeters: Int, val majorMeters: Int,
                   val edges:List<SurfaceKind> = emptyList())

internal fun OsmTrack.terrain(points: List<Position>): Terrain {
    val heights = mutableListOf<Height>()
    val edges=MutableList(points.size-1) { SurfaceKind.UNKNOWN }
    val lengths = mutableMapOf<SurfaceKind,Double>()
    var total = 0.0
    var cycle = 0.0
    var major = 0.0
    var previous = ""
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
            bike = road=="cycleway" || fields["bicycle_road"]=="yes" || fields["cyclestreet"]=="yes" ||
                (road in setOf("path","footway","track") && fields["bicycle"]=="designated")
            arterial = road in setOf("primary","primary_link","secondary","secondary_link","trunk","trunk_link")
            kind = when (fields["surface"]) {
                null,"" -> SurfaceKind.UNKNOWN
                "paved","asphalt","concrete" -> SurfaceKind.PAVED
                "sett","cobblestone","paving_stones" -> SurfaceKind.STONES
                "fine_gravel","compacted","gravel","unpaved","ground","earth","dirt","sand","mud","grass","pebblestone" -> SurfaceKind.GRAVEL
                else -> SurfaceKind.OTHER
            }
        }
        edges[i-1]=kind
        lengths[kind] = (lengths[kind] ?: 0.0) + length
        if (bike) cycle += length
        if (arterial) major += length
    }
    fun meters(d: Double) = (d*distance/total.coerceAtLeast(1.0)).roundToInt()
    val complete = heights.size == nodes.size && heights.size > 1
    return Terrain(ascend.takeIf { complete }, (ascend-plainAscend).coerceAtLeast(0).takeIf { complete },
        if (complete) heights else emptyList(), lengths.mapValues { meters(it.value) }, meters(cycle), meters(major),edges)
}
