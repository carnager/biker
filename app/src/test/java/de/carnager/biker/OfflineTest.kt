package de.carnager.biker

import com.wdtinc.mapbox_vector_tile.VectorTile.Tile as Vector
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class OfflineTest : GermanTest() {
    @Test fun catalogSharesDownloadsAcrossTowns() {
        val berlin=Position(13.41053,52.52437)
        val same=Position(13.411,52.525)
        val next=Position(13.8,52.5)
        val places=listOf(berlin,same,next).map { Place(it,"Test") }
        val plan=Coverage().catalogPlan(places).map { it.second }
        assertEquals(2,plan.size)
        assertTrue(plan.all { it.needsMap })
        assertEquals(1,plan.count { it.needsRoads })
        assertTrue(Coverage(plan.map { it.tile }.toSet(),setOf(Square.at(berlin))).catalogPlan(places).isEmpty())
    }

    @Test fun catalogKeepsBothSidesOfDegreeBoundary() {
        val points=listOf(Position(13.9999,52.52),Position(14.0001,52.52))
        val plan=Coverage().catalogPlan(points.map { Place(it,"Test") })
        assertEquals(1,plan.count { it.second.needsMap })
        assertEquals(2,plan.count { it.second.needsRoads })
    }

    @Test fun preferNearbyStreets() {
        val data="Hauptstraße\t5\t42103\tWuppertal\t7.15\t51.25\nHauptstraße\t5\t10115\tBerlin\t13.4\t52.52"
        val index=Addresses(data.byteInputStream())
        assertEquals("Berlin",index.search("Hauptstr 5",Position(13.41,52.53)).first().city)
        assertEquals("Wuppertal",index.search("Hauptstr 5",Position(7.12,51.25)).first().city)
    }

    @Test fun gazetteerAndBounds() {
        val towns = Towns(File("generated/assets/cities.tsv").inputStream())
        val berlin = towns.search("Berlin").first()
        assertEquals("DE", berlin.country)
        val tile = Tile.at(berlin.point)
        assertEquals("Berlin",towns.label(tile))
        val (west,south,east,north) = tile.bounds()
        assertTrue(berlin.point.lon in west..east && berlin.point.lat in south..north)
        assertEquals("Düsseldorf",towns.search("duesseldorf").first().name)
        assertEquals("München",towns.search("muenchen").first().name)
        assertEquals("München",towns.browse("DE","munich").first().name)
        assertEquals("Wien",towns.search("Wien").first().name)
    }

    @Test fun offlineAddressIsMarkedAsApproximate() {
        val file = File.createTempFile("street",".tsv")
        try {
            file.writeText("Torstraße\t\t13400000\t52530000\nTorstraße\t20\t13400100\t52531000\n")
            val addresses = Addresses("".byteInputStream(),listOf(StreetIndex("Berlin",file)))
            for (query in listOf("Berlin Torstr 20","Torstraße 20 Berlin","Torstr.20")) {
                val hit = addresses.search(query).single()
                assertEquals("Torstraße 20",hit.label)
                assertTrue(hit.approximate)
                assertEquals(Position(13.4001,52.531),hit.position)
            }
            assertTrue(addresses.search("Torstr 99").isEmpty())
            assertEquals("Torstraße",addresses.search("Torstr").single().label)
        } finally { file.delete() }
    }

    @Test fun mvtHousePointsMustBeNearAStreet() {
        fun layer(name: String,key: String,value: String,geometry: List<Int>) =
            Vector.Layer.newBuilder().setName(name).setVersion(2).setExtent(4096)
                .addKeys(key).addValues(Vector.Value.newBuilder().setStringValue(value))
                .addFeatures(Vector.Feature.newBuilder().addTags(0).addTags(0).addAllGeometry(geometry))
        val vector = Vector.newBuilder()
            .addLayers(layer("transportation_name","name","Testweg",listOf(9,200,200,10,7000,7000)))
            .addLayers(layer("housenumber","housenumber","8",listOf(17,220,210,0,2000))).build()
        val found = mutableListOf<String>()
        TileAddresses.decode(vector.toByteArray(),8802,5373) { street,number,_ -> found.add(street+number) }
        assertEquals(listOf("Testweg","Testweg8"),found)
    }

    @Test fun routeSkipsInstalledAndRepeatedTiles() {
        val a = Position(7.15,51.26)
        val b = Position(7.12,51.34)
        val c = Position(7.05,51.45)
        val path = listOf(a,b,c,b,a)
        val gaps = Coverage(setOf(Tile.at(a),Tile.at(c)),setOf(Square.at(a))).routeMaps(path,false)
        assertEquals(listOf(Tile.at(b)),gaps.map { it.tile })
        assertTrue(gaps.none { it.needsRoads })
        assertTrue(Coverage(setOf(Tile.at(a),Tile.at(b),Tile.at(c)),setOf(Square.at(a))).routeMaps(path,false).isEmpty())
    }

    @Test fun noSpeculativeMapDownloadsBeforePlanning() {
        val path = listOf(Position(7.15,51.26),Position(10.3,51.5))
        val gaps = Coverage(roads=setOf(Square(7,51),Square(10,51))).routeMaps(path,true)
        assertEquals(listOf(Square(8,51),Square(9,51)),gaps.map { it.square })
        assertTrue(gaps.all { it.needsRoads && !it.needsMap })
    }
}
