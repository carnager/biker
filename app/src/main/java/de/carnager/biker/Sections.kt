package de.carnager.biker

import kotlin.math.*

data class RoadSection(val points:List<Position>,val avoid:Boolean,val learned:Boolean=false)

internal data class Hit(val edge:Int,val along:Double,val gap:Double,val point:Position)
internal class PathMeasure(val points:List<Position>) {
    val lengths=DoubleArray(points.size).apply {
        for(i in 1..lastIndex) this[i]=this[i-1]+points[i-1].distance(points[i])
    }
    val total get()=lengths.last()
    private fun interpolate(i:Int,t:Double):Position {
        val a=points[i-1]
        val b=points[i]
        return Position(a.lon+t*(b.lon-a.lon),a.lat+t*(b.lat-a.lat))
    }
    fun point(meters:Double):Position {
        val m=meters.coerceIn(0.0,total)
        val index=lengths.binarySearch(m)
        if(index>=0) return points[index]
        val i=index.inv()
        return interpolate(i,(m-lengths[i-1])/(lengths[i]-lengths[i-1]))
    }
    fun slice(a:Double,b:Double):List<Position> {
        val from=min(a,b)
        val to=max(a,b)
        return buildList {
            add(point(from))
            for(i in lengths.indices) if(lengths[i]>from && lengths[i]<to) add(points[i])
            add(point(to))
        }
    }
    fun nearest(p:Position):Hit {
        val scale=111320*cos(Math.toRadians(p.lat))
        var best=Hit(0,0.0,p.distance(points.first()),points.first())
        for(i in 1..points.lastIndex) {
            val a=points[i-1]
            val x=(points[i].lon-a.lon)*scale
            val y=(points[i].lat-a.lat)*111250
            val u=(p.lon-a.lon)*scale
            val v=(p.lat-a.lat)*111250
            val t=((u*x+v*y)/(x*x+y*y).coerceAtLeast(.0001)).coerceIn(0.0,1.0)
            val gap=hypot(u-x*t,v-y*t)
            if(gap<best.gap) best=Hit(i,lengths[i-1]+t*(lengths[i]-lengths[i-1]),gap,interpolate(i,t))
        }
        return best
    }
    fun samples(step:Double,maxCount:Int):List<Position> {
        val n=ceil(total/step).toInt().coerceIn(1,maxCount)
        return List(n) { point(total*(it+.5)/n) }
    }
}

internal fun Route.blockAhead(fix:Fix,fraction:Double):Position? {
    if(trackOnly) return null
    val path=PathMeasure(points)
    val hit=path.nearest(fix.position)
    if(hit.gap>25) return null
    val progress=path.total*fraction
    val start=if(path.point(progress).distance(fix.position)<20) progress else hit.along
    val target=path.point(start+80)
    if(start+115>path.total || target.distance(fix.position)<40 || stops.any { it.place.position.distance(target)<35 }) return null
    return target
}

internal data class DetailSpan(val from:Int,val to:Int,val label:String,val kind:String)
internal fun Terrain.details():List<DetailSpan> = buildList {
    var i=0
    while(i<edges.size) {
        val type=edges[i]
        val start=i
        while(i<edges.size && edges[i]==type) i++
        if(type==SurfaceKind.GRAVEL || type==SurfaceKind.STONES)
            add(DetailSpan(start,i,type.title,"rough"))
    }
    // Avoid claiming a grade from a single short elevation step.
    i=0
    while(i<heights.lastIndex) {
        var end=i+1
        while(end<heights.lastIndex && heights[end].distance-heights[i].distance<65) end++
        val span=heights[end].distance-heights[i].distance
        val grade=((heights[end].meters-heights[i].meters)*100/span.coerceAtLeast(1.0)).roundToInt()
        if(span>=45 && abs(grade)>=6)
            add(DetailSpan(i,end,str(R.string.percent,(if(grade>0) "+" else "")+grade),if(grade>0) "climb" else "descent"))
        i=end
    }
}
