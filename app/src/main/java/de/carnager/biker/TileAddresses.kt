package de.carnager.biker

import com.wdtinc.mapbox_vector_tile.VectorTile.Tile as Vector
import java.io.File
import kotlin.math.*

// OpenMapTiles supplies street lines and house points separately. Never present
// their spatial association as an exact OSM address.
internal object TileAddresses {
    private val unsafeField = Regex("[\\t\\r\\n]+")
    private data class Segment(val name: String, val x: Int, val y: Int, val dx: Int, val dy: Int) {
        fun distance(px: Int, py: Int): Double {
            val t = (((px-x)*dx.toDouble()+(py-y)*dy.toDouble()) /
                (dx.toDouble()*dx+dy.toDouble()*dy).coerceAtLeast(1.0)).coerceIn(0.0,1.0)
            return hypot(px-x-t*dx,py-y-t*dy)
        }
    }

    internal fun Vector.Feature.draw(visit: (Int,Int,Int,Int,Boolean)->Unit) {
        var i = 0
        var x = 0
        var y = 0
        fun delta(): Int {
            val n = getGeometry(i++)
            return (n ushr 1) xor -(n and 1)
        }
        while (i < geometryCount) {
            val cmd = getGeometry(i++)
            val op = cmd and 7
            if (op != 1 && op != 2) break
            repeat(cmd ushr 3) {
                val dx = delta()
                val dy = delta()
                x += dx
                y += dy
                visit(x,y,dx,dy,op == 2)
            }
        }
    }

    internal fun decode(bytes: ByteArray, col: Int, row: Int, poi: ((String,String,Position)->Unit)? = null,
                        emit: ((String,String,Position)->Unit)?) {
        if (bytes.isEmpty()) return
        val layers = Vector.parseFrom(bytes).layersList
        val roads = layers.find { it.name=="transportation_name" }
        val points = layers.find { it.name=="poi" }
        val places = layers.find { it.name=="place" }
        val extent = roads?.extent ?: points?.extent ?: places?.extent ?: return
        fun position(x: Int, y: Int, scale: Int = extent) = Position((col+x.toDouble()/scale)*360/16384-180,
            Math.toDegrees(atan(sinh(PI*(1-2*(row+y.toDouble()/scale)/16384)))))
        fun Vector.Layer.tag(f: Vector.Feature, key: String): String {
            val k = keysList.indexOf(key)
            for (i in 0 until f.tagsCount step 2) if (f.getTags(i)==k)
                return getValues(f.getTags(i+1)).stringValue.trim()
            return ""
        }
        val grid = HashMap<Pair<Int,Int>,MutableList<Segment>>()
        val unitsPerMeter = 1.0 * extent * 16384 / (40075017 * cos(Math.toRadians(position(0,0).lat)))
        val cell = ceil(80.0 * unitsPerMeter).toInt().coerceAtLeast(1)
        val seen = hashSetOf<String>()
        if (roads!=null) for (f in roads.featuresList) {
            val name = roads.tag(f,"name")
            if (name.isBlank() || roads.tag(f,"class") in listOf("rail","ferry","transit")) continue
            f.draw { x,y,dx,dy,line ->
                if (line) {
                    val s = Segment(name,x-dx,y-dy,dx,dy)
                    if (emit!=null && x in 0 until extent && y in 0 until extent && seen.add(name)) emit(name,"",position(x,y))
                    for (a in min(x,s.x)/cell-1..max(x,s.x)/cell+1)
                        for (b in min(y,s.y)/cell-1..max(y,s.y)/cell+1)
                            grid.getOrPut(a to b) { mutableListOf() }.add(s)
                }
            }
        }
        // Corner houses and those set back often belong to another street close by.
        fun others(x: Int, y: Int, except: String?) = grid[x/cell to y/cell].orEmpty().asSequence().filter { it.name!=except }
            .map { it.name to it.distance(x,y) }.filter { it.second <= 80*unitsPerMeter }
            .sortedBy { it.second }.map { it.first }.distinct().take(3)
        fun nearest(x: Int, y: Int, meters: Double): String? {
            val candidates = grid[x/cell to y/cell].orEmpty()
            val s = candidates.minByOrNull { it.distance(x,y) } ?: return null
            return s.name.takeIf { s.distance(x,y) <= meters*unitsPerMeter }
        }
        if (poi!=null && places!=null) for (f in places.featuresList) {
            val type = placeCategories[places.tag(f,"class")] ?: continue
            val name = places.tag(f,"name").replace(unsafeField," ")
            if (f.type!=Vector.GeomType.POINT || name.isBlank()) continue
            f.draw { x,y,_,_,_ ->
                if (x in 0 until places.extent && y in 0 until places.extent) poi(name,type,position(x,y,places.extent))
            }
        }
        if (poi!=null && points!=null) {
            val scale = points.extent
            for (f in points.featuresList) {
                if (f.type!=Vector.GeomType.POINT) continue
                val category = poiCategories[points.tag(f,"subclass")] ?: poiCategories[points.tag(f,"class")]
                val name = points.tag(f,"name").ifBlank { points.tag(f,"name_de") }.replace(unsafeField," ")
                if (name.isBlank() && category==null) continue
                f.draw { x,y,_,_,_ ->
                    if (x !in 0 until scale || y !in 0 until scale) return@draw
                    val p = position(x,y,scale)
                    val label = name.ifBlank {
                        // This is a nearby street, never an inferred postal address.
                        val street = nearest((x.toDouble()*extent/scale).roundToInt(),
                            (y.toDouble()*extent/scale).roundToInt(),80.0)?.replace(unsafeField," ")
                        "$category · " + (street?.let { "nahe $it" } ?: p.coordinates())
                    }
                    poi(label,category ?: "POI",p)
                }
            }
        }
        if (emit==null || roads==null) return
        val houses = layers.find { it.name=="housenumber" && it.extent==extent } ?: return
        for (f in houses.featuresList) {
            val number = houses.tag(f,"housenumber")
            if (number.isEmpty()) continue
            f.draw { x,y,_,_,_ ->
                if (x in 0 until extent && y in 0 until extent) {
                    val own = nearest(x,y,45.0)
                    if (own!=null) emit(own,number,position(x,y))
                    for (name in others(x,y,own)) emit(name,"$NEARBY$number",position(x,y))
                }
            }
        }
    }

    // Named road pieces of one zoom-14 tile in geographic coordinates.
    internal fun roads(bytes:ByteArray,col:Int,row:Int,emit:(String,Position,Position)->Unit) {
        if(bytes.isEmpty()) return
        val layer=Vector.parseFrom(bytes).layersList.find { it.name=="transportation_name" } ?: return
        val nameKey=layer.keysList.indexOf("name")
        val refKey=layer.keysList.indexOf("ref")
        val classKey=layer.keysList.indexOf("class")
        fun position(x:Int,y:Int)=Position((col+x.toDouble()/layer.extent)*360/16384-180,
            Math.toDegrees(atan(sinh(PI*(1-2*(row+y.toDouble()/layer.extent)/16384)))))
        for(f in layer.featuresList) {
            var name=""
            var ref=""
            var type=""
            for(i in 0 until f.tagsCount step 2) {
                val value=layer.getValues(f.getTags(i+1)).stringValue.trim()
                when(f.getTags(i)) { nameKey -> name=value; refKey -> ref=value; classKey -> type=value }
            }
            val label=name.ifBlank { ref }
            if(label.isBlank() || type in listOf("rail","ferry","transit")) continue
            f.draw { x,y,dx,dy,line -> if(line) emit(label,position(x-dx,y-dy),position(x,y)) }
        }
    }

    fun index(dir: File, tile: Tile): File {
        val file = File(dir,"${tile.id}.search-v3")
        if (file.exists()) return file
        val temp = File.createTempFile("index",".tmp",dir)
        try {
            temp.bufferedWriter().use { out ->
                // Keep the houses of a street together, so that they can be read at once.
                val streets = LinkedHashMap<String,StringBuilder>()
                for (i in tile.x*8 until tile.x*8+8) for (j in tile.y*8 until tile.y*8+8) {
                    decode(File(dir,"14-$i-$j.pbf").readBytes(),i,j,poi={ name,category,p ->
                        out.appendLine(poiRow(name,category,p))
                    }) { street,number,p ->
                        if ('\t' !in street && '\n' !in street && '\t' !in number && '\n' !in number)
                            streets.getOrPut(street) { StringBuilder() }
                                .append("$street\t$number\t${(p.lon*1e6).roundToInt()}\t${(p.lat*1e6).roundToInt()}\n")
                    }
                }
                for (rows in streets.values) out.append(rows)
            }
            check(temp.renameTo(file))
            File(dir,"${tile.id}.streets").delete()
            File(dir,"${tile.id}.search-v2").delete()
            return file
        } finally { temp.delete() }
    }
}
