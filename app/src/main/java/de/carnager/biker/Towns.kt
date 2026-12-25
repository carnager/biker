package de.carnager.biker

import java.io.InputStream
import kotlin.math.*

data class Town(val name: String, val country: String, val point: Position, val population: Int)

class Towns(input: InputStream) {
    private val aliases=mutableMapOf<String,String>()
    private val towns = input.bufferedReader().useLines { lines ->
        lines.map {
            val f = it.split('\t')
            if(f.size>5) aliases[f[0]]=normalize(f[5])
            Town(f[0], f[1], Position(f[2].toDouble(), f[3].toDouble()), f[4].toInt())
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
        return nearby(p).filter { it.point.distance(p) < 22500 }.map { normalize(it.name) }.toSet()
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
    fun locate(key:String):Position? = names.indices.filter { names[it]==key || aliases[towns[it].name]==key }
        .maxByOrNull { towns[it].population }?.let { towns[it].point }
    fun browse(code:String, key:String) = countries[code].orEmpty().filter {
        key.isBlank() || normalize(it.name).startsWith(key) || aliases[it.name]?.startsWith(key)==true
    }

    fun search(query: String): List<Town> {
        val key = normalize(query)
        if (key.length < 2) return emptyList()
        return names.indices.asSequence().filter { names[it].startsWith(key) || aliases[towns[it].name]?.startsWith(key)==true }
            .take(100).sortedBy { names[it] != key && aliases[towns[it].name]!=key }.take(8).map { towns[it] }.toList()
    }
}
