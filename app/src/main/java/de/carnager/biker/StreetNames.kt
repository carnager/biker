package de.carnager.biker

import java.io.File
import kotlin.math.*

// The routing graph has no names. Read them from the downloaded map for the
// road that starts after each turn. No confident match means no name.
internal class StreetNames(private val dir:File) {
    private class Piece(val name:String,val a:Position,val b:Position)
    private val cache=HashMap<Pair<Int,Int>,List<Piece>>()

    private fun pieces(p:Position):List<Piece> {
        val x=floor((p.lon+180)/360*16384).toInt()
        val y=floor((1-asinh(tan(Math.toRadians(p.lat)))/PI)*8192).toInt()
        return cache.getOrPut(x to y) {
            val file=File(dir,"14-$x-$y.pbf")
            if(!file.isFile) emptyList() else buildList {
                runCatching { TileAddresses.roads(file.readBytes(),x,y) { name,a,b -> add(Piece(name,a,b)) } }
            }
        }
    }

    fun at(p:Position,bearing:Double):String? {
        val scale=111320*cos(Math.toRadians(p.lat))
        return pieces(p).mapNotNull { piece ->
            val dx=(piece.b.lon-piece.a.lon)*scale
            val dy=(piece.b.lat-piece.a.lat)*111250
            val length=hypot(dx,dy)
            if(length<.5) return@mapNotNull null
            val x=(p.lon-piece.a.lon)*scale
            val y=(p.lat-piece.a.lat)*111250
            val t=((x*dx+y*dy)/(length*length)).coerceIn(0.0,1.0)
            val gap=hypot(x-t*dx,y-t*dy)
            val turn=abs(bearingDelta(bearing,piece.a.bearingTo(piece.b))).let { min(it,180-it) }
            if(gap>7 || turn>30) null else (gap+turn/10) to piece.name
        }.minByOrNull { it.first }?.second
    }

    // Two samples after the turn must agree, so a crossed street is not reported.
    fun forTurns(route:Route):Map<Int,String> {
        if(route.trackOnly || route.turns.isEmpty()) return emptyMap()
        val path=PathMeasure(route.points)
        return buildMap {
            for((i,turn) in route.turns.withIndex()) {
                val from=path.lengths[turn.index]
                val room=(route.turns.getOrNull(i+1)?.let { path.lengths[it.index] } ?: path.total)-from
                if(room<12) continue
                val names=listOf(min(14.0,room*.4),min(32.0,room*.8)).map { m ->
                    val p=path.point(from+m)
                    at(p,path.point(from+m-4).bearingTo(path.point(from+m+4)))
                }
                if(names[0]!=null && names[0]==names[1]) put(turn.index,names[0]!!)
            }
        }
    }
}
