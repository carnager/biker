package de.carnager.biker

import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// Both the nearby list and the map use the same test for intersecting tiles.
// Clamp to the rectangle, not its center, so edge tiles are included too.
internal fun Tile.minimumDistance(origin:Position):Double {
    val (west,south,east,north)=bounds()
    val lon=origin.lon.coerceIn(west,east)
    return origin.distance(Position(lon,origin.lat.coerceIn(south,north)))
}

internal class MapIndexes(private val dir:File, private val towns:Towns?, tiles:Set<Tile>) {
    val labels=tiles.associateWith { towns?.label(it).orEmpty().ifBlank { it.id } }
    private val nearby=tiles.associateWith { towns?.localities(it).orEmpty()+normalize(labels.getValue(it)) }
    val localities=nearby.values.flatten().toSet()
    fun belongsTo(tile:Tile,town:String)=town in nearby.getValue(tile)
    fun town(name:String):Position?=towns?.locate(name)?.takeIf { p ->
        labels.keys.any { it.center.distance(p)<40_000 }
    }
    // Name the quarter from the tile and the town from the gazetteer.
    fun locality(p:Position):String {
        val town=towns?.near(p).orEmpty()
        val tile=Tile.at(p)
        val quarter=if(tile in labels) runCatching { pois(tile).quarter(p) }.getOrNull() else null
        return listOfNotNull(quarter?.takeIf { it!=town },town.ifBlank { null }).joinToString(", ")
    }
    // A long holiday itinerary can have hundreds of installed tiles. Retain
    // recently used tiles only. Each search visits all tiles, so a small limit
    // would load every one of them again for each typed letter.
    private val poiCache=LinkedHashMap<Tile,PoiIndex>(16,.75f,true)
    private val streets=LinkedHashMap<Tile,StreetIndex>(8,.75f,true)

    // Visit cached tiles before misses can evict them during a multi-tile search.
    @Synchronized fun searchOrder(streetQuery:Boolean):List<Tile> =
        labels.keys.sortedByDescending { (if(streetQuery && it in streets) 2 else 0) + (if(it in poiCache) 1 else 0) }

    @Synchronized fun pois(tile:Tile):PoiIndex {
        poiCache[tile]?.let { return it }
        val index=PoiIndex(towns?.localities(tile).orEmpty()+normalize(labels.getValue(tile)))
        val file=File(dir,"${tile.id}.points")
        if (!file.exists()) {
            val temp=File.createTempFile("points",".part",dir)
            try {
                temp.bufferedWriter().use { out ->
                    val existing=File(dir,"${tile.id}.search-v3")
                    if(existing.isFile) existing.forEachLine { row ->
                        if(row.startsWith('\t')) out.appendLine(row)
                    } else {
                        for(i in tile.x*8 until tile.x*8+8) for(j in tile.y*8 until tile.y*8+8)
                            TileAddresses.decode(File(dir,"14-$i-$j.pbf").readBytes(),i,j,poi={ name,category,p ->
                                out.appendLine(poiRow(name,category,p))
                            },emit=null)
                    }
                }
                check(temp.renameTo(file))
                File(dir,"${tile.id}.pois-v2").delete()
                File(dir,"${tile.id}.pois").delete()
            } finally { temp.delete() }
        }
        file.forEachLine { index.add(it) }
        poiCache[tile]=index
        if(poiCache.size>60) poiCache.remove(poiCache.keys.first())
        return index
    }

    // Do the work that the first search would otherwise have to wait for.
    fun prepare(checkActive:()->Unit={}) { for(tile in labels.keys) { checkActive(); street(tile); pois(tile) } }

    @Synchronized fun street(tile:Tile):StreetIndex {
        streets[tile]?.let { return it }
        val index=StreetIndex(labels.getValue(tile),TileAddresses.index(dir,tile),readPois=false)
        streets[tile]=index
        if(streets.size>200) streets.remove(streets.keys.first())
        return index
    }

    suspend fun around(origin:Position, radius:Double, text:String="", category:String?=null,
                       limit:Int=40, highlights:Boolean=false, include:(Position)->Boolean={true}):PoiResults {
        val key=normalize(text)
        val top=mutableListOf<Pair<Int,Address>>()
        val featured=mutableMapOf<String,Address>()
        val ordering=compareBy<Pair<Int,Address>>({it.first},{origin.distance(it.second.position)})
        var incomplete=false
        for(tile in labels.keys.filter { it.minimumDistance(origin)<=radius }.sortedBy { it.center.distance(origin) }) {
            currentCoroutineContext().ensureActive()
            val index=try { pois(tile) } catch (_:java.io.IOException) { incomplete=true; continue }
            val candidates=mutableListOf<Pair<Int,Address>>()
            index.find(key,candidates,category)
            for(hit in candidates) {
                val point=hit.second
                val distance=origin.distance(point.position)
                if(distance>radius || !include(point.position)) continue
                if(highlights && key.isBlank() && category==null && point.category in bikeCategories) {
                    val previous=featured[point.category]
                    if(previous==null || distance<origin.distance(previous.position))
                        featured[point.category!!]=point
                }
                top.add(hit)
            }
            top.sortWith(ordering)
            if(top.size>limit) top.subList(limit,top.size).clear()
        }
        val closest=featured.values.sortedBy { origin.distance(it.position) }
        val rest=top.map { it.second }.distinct().filterNot { it in closest }.take((limit-closest.size).coerceAtLeast(0))
        return PoiResults(closest,rest,incomplete)
    }
}

internal data class PoiResults(val closest:List<Address>,val others:List<Address>,val incomplete:Boolean)
internal fun poiRow(name:String,category:String,p:Position) =
    "\t$name\t$category\t${(p.lon*1e6).roundToInt()}\t${(p.lat*1e6).roundToInt()}"
