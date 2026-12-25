package de.carnager.biker

import java.io.InputStream
import kotlin.math.*

data class Town(val name: String, val country: String, val point: Position, val population: Int, val alias: String = "")

// The file has German names, followed by the international one where it differs.
class Towns(input: InputStream, german: Boolean = Lang.tag=="de") {
    private val towns = input.bufferedReader().useLines { lines ->
        lines.map {
            val f = it.split('\t')
            val other=f.getOrNull(5)
            val name=if(german || other==null) f[0] else other
            Town(name, f[1], Position(f[2].toDouble(), f[3].toDouble()), f[4].toInt(),
                if(other==null) "" else normalize(if(german) other else f[0]))
        }.toList()
    }
    val countries = towns.groupBy { it.country }
    private val grid = towns.groupBy { Square.at(it.point) }
    private val names = towns.map { normalize(it.name) }
    private val labels = mutableMapOf<Tile,String>()
    private fun nearby(p: Position): List<Town> {
        val s = Square.at(p)
        return buildList {
            for (x in s.lon-1..s.lon+1) for (y in s.lat-1..s.lat+1)
                addAll(grid[Square(x,y)].orEmpty())
        }
    }
    fun localities(tile: Tile): Set<String> {
        val p = tile.center
        return nearby(p).filter { it.point.distance(p) < 22500 }.flatMap { listOf(normalize(it.name),it.alias) }.filter { it.isNotEmpty() }.toSet()
    }
    @Synchronized fun label(tile: Tile): String = labels.getOrPut(tile) {
        val p = tile.center
        val scale = cos(Math.toRadians(p.lat))
        val nearby = nearby(p)
        fun distance(t: Town) = hypot((t.point.lon-p.lon)*scale,t.point.lat-p.lat)*111
        nearby.filter { distance(it)<35 }.minByOrNull {
            distance(it) - min(8.0, log10(it.population.coerceAtLeast(1).toDouble())*3-11)
        }?.name.orEmpty()
    }
    // The nearest town, giving larger ones a wider reach.
    fun near(p:Position):String = nearby(p).filter { it.point.distance(p)<25_000 }.minByOrNull {
        it.point.distance(p)/1000 - min(6.0,log10(it.population.coerceAtLeast(1).toDouble())*2.5-9)
    }?.name.orEmpty()
    fun locate(key:String):Position? = names.indices.filter { names[it]==key || towns[it].alias==key }
        .maxByOrNull { towns[it].population }?.let { towns[it].point }
    fun browse(code:String, key:String) = countries[code].orEmpty().filter {
        key.isBlank() || normalize(it.name).startsWith(key) || it.alias.startsWith(key)
    }

    fun search(query: String): List<Town> {
        val key = normalize(query)
        if (key.length < 2) return emptyList()
        return names.indices.asSequence().filter { names[it].startsWith(key) || towns[it].alias.startsWith(key) }
            .take(100).sortedBy { names[it] != key && towns[it].alias!=key }.take(8).map { towns[it] }.toList()
    }
}
