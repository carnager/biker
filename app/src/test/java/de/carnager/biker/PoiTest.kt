package de.carnager.biker

import com.wdtinc.mapbox_vector_tile.VectorTile.Tile as Vector
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PoiTest : GermanTest() {
    @Test fun neighborSelectionWrapsAtDatelineAndStopsAtPoles() {
        assertEquals(5,Tile(0,0).neighbors().size)
        assertEquals(Tile(2047,0),Tile(0,0).neighbors().toMap()["West"])
        val center = Tile.at(Position(7.14816,51.25627))
        assertEquals(Tile.at(Position(7.25202,51.30856)),center.neighbors().toMap()["Nordost"])
    }

    @Test fun poiWithoutRoadLayerKeepsOnlyPointsInsideTile() {
        val layer=Vector.Layer.newBuilder().setName("poi").setVersion(2).setExtent(256)
            .addKeys("name").addValues(Vector.Value.newBuilder().setStringValue("Test / Ort"))
            .addKeys("subclass").addValues(Vector.Value.newBuilder().setStringValue("bus_stop"))
            .addFeatures(Vector.Feature.newBuilder().setType(Vector.GeomType.POINT)
                .addAllTags(listOf(0,0,1,1)).addAllGeometry(listOf(17,256,256,256,0)))
        val bytes=Vector.newBuilder().addLayers(layer).build().toByteArray()
        val found=mutableListOf<Triple<String,String,Position>>()
        TileAddresses.decode(bytes,8192,8192,poi={ name,category,p -> found.add(Triple(name,category,p)) }) { _,_,_ -> fail() }
        val point=found.single()
        assertEquals("Test / Ort",point.first)
        assertEquals("Bushaltestelle",point.second)
        assertEquals(360.0/32768,point.third.lon,1e-8)
        assertEquals(-360.0/32768,point.third.lat,1e-8)
    }

    @Test fun nameCategoryCityAndMultipleBranches() {
        val file=File.createTempFile("search",".tsv")
        try {
            file.writeText("\tIKEA / Drei Grenzen\tBushaltestelle\t7252020\t51308565\n"+
                "\tIKEA / Drei Grenzen\tBushaltestelle\t7252338\t51307656\n"+
                "\tIKEA\tLadestation\t7252338\t51307656\n"+
                "\tIKEA\tMöbelhaus\t7254710\t51310101\n"+
                "\tBohne\tCafé\t7254710\t51310101\n"+
                "Testweg\t\t7254700\t51310000\n")
            val index=Addresses(null,listOf(StreetIndex("Gevelsberg",file,setOf("wuppertal"))))
            for (query in listOf("Ikea/Drei Grenzen","IKEA / Drei Grenzen","Drei Grenzen","Haltestelle","IKEA Haltestelle","Drei Grenzen Wuppertal")) {
                val hits=index.search(query,Position(7.252338,51.307656))
                assertEquals(query,2,hits.size)
                assertEquals(Position(7.252338,51.307656),hits.first().position)
                assertEquals("Bushaltestelle",hits.first().detail)
            }
            assertEquals("Möbelhaus",index.search("IKEA Wuppertal",Position(7.252338,51.307656)).first().category)
            assertEquals(4,index.search("Wuppertal IKEA").size)
            assertEquals("Bohne",index.search("cafe").single().label)
            assertTrue(index.search("Berlin IKEA").isEmpty())
            assertEquals("Testweg",index.search("Testweg").single().label)
        } finally { file.delete() }
    }
}
