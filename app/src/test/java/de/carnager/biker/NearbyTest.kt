package de.carnager.biker

import com.wdtinc.mapbox_vector_tile.VectorTile.Tile as Vector
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import kotlinx.coroutines.runBlocking

class NearbyTest : GermanTest() {
    @Test fun nearestOfEachCategoryBeforeMoreOfTheSameType() = runBlocking {
        val dir=java.nio.file.Files.createTempDirectory("nearby").toFile()
        try {
            val origin=Position(7.10,51.25)
            val tile=Tile.at(origin)
            val points=List(43) { i ->
                val type=when(i) {
                    40 -> "Trinkwasser"
                    41 -> "Fahrradladen"
                    42 -> "Reparaturstation"
                    else -> "Fahrradparkplatz"
                }
                poiRow("$i",type,Position(origin.lon+i*0.001,origin.lat))
            }
            File(dir,"${tile.id}.points").writeText(points.joinToString("\n"))
            val store=MapIndexes(dir,null,setOf(tile))
            val (first,rest)=store.around(origin,30000.0,highlights=true)
            assertEquals(listOf("0","40","41","42"),first.map { it.label })
            assertEquals((1..36).map { it.toString() },rest.map { it.label })
            val (top,filtered)=store.around(origin,30000.0,category="Trinkwasser",highlights=true)
            assertTrue(top.isEmpty())
            assertEquals("40",filtered.single().label)
        } finally { dir.deleteRecursively() }
    }

    @Test fun tenthMapAndRadiusBoundary() = runBlocking {
        val dir=java.nio.file.Files.createTempDirectory("radius").toFile()
        try {
            val home=Tile(1064,683)
            val tenth=Tile(home.x+2,home.y)
            val maps=setOf(home,tenth)+home.neighbors().map { it.second }
            for(tile in maps) File(dir,"${tile.id}.points").createNewFile()
            val (west,_,east,_)=tenth.bounds()
            val inside=Position(west+0.001,home.center.lat)
            val outside=Position(east-0.001,home.center.lat)
            assertTrue(home.center.distance(inside)<30000)
            assertTrue(home.center.distance(outside)>30000)
            File(dir,"${tenth.id}.points").writeText(poiRow("Markt West","Supermarkt",inside)+"\n"+
                poiRow("Markt Ost","Supermarkt",outside))
            val store=MapIndexes(dir,null,maps)
            val hit=store.around(home.center,30000.0,"Markt","Supermarkt").others.single()
            assertEquals("Markt West",hit.label)
            assertEquals(hit,Addresses(null,maps=store).search("Markt",home.center,"Supermarkt").first())
            assertTrue(store.around(home.center,30000.0,"Markt","Café").others.isEmpty())
        } finally { dir.deleteRecursively() }
    }

    @Test fun bundleCoversDestinationAndEveryRoutingSquare() {
        val start=Place(Position(7.14816,51.25627),"Wuppertal")
        val plan=Coverage().catalogPlan(start.surroundings())
        val tiles=plan.filter { it.second.needsMap }.map { it.second.tile }
        assertEquals(9,tiles.toSet().size)
        assertTrue(Tile.at(Position(7.25202,51.30856)) in tiles)
        val covered=Coverage(setOf(Tile.at(start.position)),setOf(Square.at(start.position)))
        val selected=covered.addSurroundings(emptyList(),start)
        assertEquals(8,covered.catalogPlan(selected).size)
        assertEquals(selected,covered.addSurroundings(selected,start))
        val border=Place(Position(7.001,51.001),"Grenze")
        val edge=Coverage().catalogPlan(border.surroundings())
        assertEquals(4,edge.count { it.second.needsRoads })
        assertEquals(9,edge.count { it.second.needsMap })
    }

    @Test fun directionsRelativeToAnchor() {
        val anchor=Position(7.15,51.25)
        assertEquals("Hier",anchor.directionTo(anchor))
        assertEquals("Ost",anchor.directionTo(Position(7.16,51.25)))
        assertEquals("Nordwest",anchor.directionTo(Position(7.14,51.26)))
    }

    @Test fun waterNamesAndNearbyStreetAgreeInBothSearches() {
        val roads=Vector.Layer.newBuilder().setVersion(2).setName("transportation_name").setExtent(4096)
            .addKeys("name").addValues(Vector.Value.newBuilder().setStringValue("Parkweg"))
            .addFeatures(Vector.Feature.newBuilder().addTags(0).addTags(0)
                .addAllGeometry(listOf(9,2048,4096,10,4096,0)))
        val points=Vector.Layer.newBuilder().setName("poi").setVersion(2).setExtent(2048)
            .addKeys("subclass").addValues(Vector.Value.newBuilder().setStringValue("drinking_water"))
            .addKeys("name").addValues(Vector.Value.newBuilder().setStringValue("Quellbrunnen"))
        fun fountain(y:Int,named:Boolean) {
            val f=Vector.Feature.newBuilder().setType(Vector.GeomType.POINT)
                .addTags(0).addTags(0).addAllGeometry(listOf(9,2048,2*y))
            if(named) f.addTags(1).addTags(1)
            points.addFeatures(f)
        }
        fountain(1014,false)
        fountain(1024,true)
        fountain(1500,false)
        val bytes=Vector.newBuilder().addLayers(roads).addLayers(points).build().toByteArray()
        val nearby=mutableListOf<String>()
        TileAddresses.decode(bytes,8520,5464,poi={ name,_,_ -> nearby.add(name) },emit=null)
        val search=mutableListOf<String>()
        TileAddresses.decode(bytes,8520,5464,poi={ name,_,_ -> search.add(name) }) { _,_,_ -> }
        assertEquals(search,nearby)
        assertEquals("Trinkwasser · nahe Parkweg",nearby[0])
        assertEquals("Quellbrunnen",nearby[1])
        assertTrue(nearby[2].startsWith("Trinkwasser · 51."))
    }
}
