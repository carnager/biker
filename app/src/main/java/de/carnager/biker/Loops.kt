package de.carnager.biker

import java.io.File
import kotlin.math.*

internal data class Loop(val route:Route,val via:List<Place>,val repeated:Double)

// Round trips are ordinary routes through shaping points on a circle. Profiles,
// preferences, editing and rerouting therefore work without a special case.
internal object Loops {
    private fun Position.move(degrees:Double,meters:Double):Position {
        val angle=Math.toRadians(degrees)
        return Position(lon+meters*sin(angle)/(111320*cos(Math.toRadians(lat))),lat+meters*cos(angle)/111250)
    }

    internal fun shape(start:Position,heading:Double,radius:Double,clockwise:Boolean):List<Position> {
        val center=start.move(heading,radius)
        val turn=if(clockwise) 1 else -1
        return listOf(90,180,270).map { center.move(heading+180+turn*it,radius) }
    }

    // Share of the trip that uses a road already ridden, ignoring the way out and home.
    internal fun repeated(points:List<Position>):Double {
        val path=PathMeasure(points)
        val step=max(40.0,path.total/700)
        val samples=path.samples(step,700)
        val skip=ceil(300/step).toInt()
        val scale=111320*cos(Math.toRadians(points.first().lat))
        var twice=0
        for(i in samples.indices) {
            val a=samples[i]
            for(j in samples.indices) {
                if(abs(i-j)<skip || min(i,j)+(samples.size-max(i,j))<skip) continue
                val b=samples[j]
                if(abs(a.lat-b.lat)*111250<22 && hypot((a.lon-b.lon)*scale,(a.lat-b.lat)*111250)<step*.55) { twice++; break }
            }
        }
        return twice.toDouble()/samples.size
    }

    // A point beside the network makes the engine ride in and straight back out.
    // Pull it to the junction where both directions separate.
    internal fun withoutSpurs(route:Route):List<Position> {
        val path=PathMeasure(route.points)
        return route.stops.map { stop ->
            val at=path.lengths[stop.index]
            var back=0.0
            while(at-back-10>0 && at+back+10<path.total &&
                path.point(at-back-10).distance(path.point(at+back+10))<9) back+=10
            if(back>=20) path.point(at-back) else route.points[stop.index]
        }
    }

    fun find(directory:File,start:Position,meters:Int,profile:Profile,prefs:Preferences,
             heading:Double?,seed:Int=0,active:()->Unit={}):Loop? {
        val random=java.util.Random(seed*7919L+meters)
        val base=heading ?: (random.nextDouble()*360)
        val spread=if(heading==null) listOf(0.0,120.0,240.0) else listOf(0.0,-28.0,28.0)
        val file=profile.name.lowercase()+".brf"
        fun run(points:List<Position>):Route? {
            active()
            if(points.any { Square.at(it) !in Coverage.current.roads }) return null
            return try {
                Router.calculate(directory,start,start,file,prefs,stops=points.map { Place(it,ROUTE_POINT) })
            } catch(_:IllegalStateException) { null } catch(_:IllegalArgumentException) { null }
        }
        fun score(loop:Loop)=(loop.route.calmShare ?: 50)/100.0 - loop.repeated*1.5 - abs(loop.route.meters-meters)*2.0/meters
        val found=mutableListOf<Loop>()
        for(offset in spread) {
            // Long trips take a while on a phone. Stop at the first good one.
            if(meters>40_000 && found.any { it.repeated<.12 && abs(it.route.meters-meters)<meters*.12 }) break
            val clockwise=random.nextBoolean()
            var radius=meters/(2*PI)/1.3
            var points=shape(start,base+offset,radius,clockwise)
            var route=run(points) ?: continue
            for(round in 0..1) {
                val ratio=meters.toDouble()/route.meters
                val clean=withoutSpurs(route)
                val moved=clean.zip(route.stops).any { (p,stop) -> p.distance(route.points[stop.index])>15 }
                if(abs(ratio-1)<=.1 && !moved) break
                val next=if(abs(ratio-1)>.1) {
                    radius*=ratio.coerceIn(.55,1.7)
                    shape(start,base+offset,radius,clockwise)
                } else clean
                val better=run(next) ?: break
                if(abs(better.meters-meters)<=abs(route.meters-meters)+meters*.05) { route=better;points=next }
            }
            found+=Loop(route,points.map { Place(it,ROUTE_POINT) },repeated(route.points))
        }
        return found.maxByOrNull(::score)
    }
}
