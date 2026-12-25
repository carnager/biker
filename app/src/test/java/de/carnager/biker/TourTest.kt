package de.carnager.biker

import java.io.*
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test
import com.wdtinc.mapbox_vector_tile.VectorTile.Tile as Vector

class TourTest : GermanTest() {
    private val a=Position(7.12,51.26)
    private val b=Position(7.121,51.26)
    private val c=Position(7.155,51.26)
    private val d=Position(7.156,51.26)
    private val example=Tour("Brücke & See <1>",listOf(
        listOf(Sample(a,1000,145.5),Sample(b,11000,142.0)),
        listOf(Sample(c,70000),Sample(d,90000))))
    @Test fun gpxKeepsSegmentsTimeAndHeight() {
        val out=ByteArrayOutputStream()
        Gpx.write(example,out)
        val saved=Gpx.read(out.toByteArray().inputStream())
        assertEquals(example,saved)
        assertEquals(30L,saved.seconds)
        assertEquals(139.4,saved.distance,1.0)
    }
    @Test fun routeInputAndTrackFollowing() {
        val tour=Gpx.read("""<gpx><rte><name>Test</name><rtept lat="51.26" lon="7.12"/><rtept lat="51.26" lon="7.121"/></rte></gpx>""".byteInputStream())
        val nav=Navigator(tour.track())
        assertEquals("GPX-Track folgen",nav.update(Fix(a,5.0,0)).text)
        val off=nav.update(Fix(d,5.0,4000))
        assertTrue(off.text.contains("Abseits"))
        assertFalse(off.reroute)
        assertTrue(nav.update(Fix(b,5.0,6000)).arrived)
    }
    @Test fun rejectInvalidImport() {
        for(xml in listOf("<gpx/>","<gpx><trk><trkseg><trkpt lat='99' lon='7'/></trkseg></trk></gpx>",
            "<!DOCTYPE gpx><gpx/>","<html/>")) {
            assertTrue(runCatching { Gpx.read(xml.byteInputStream()) }.isFailure)
        }
    }
    @Test fun storageAndRecorder() {
        val dir=Files.createTempDirectory("tour").toFile()
        try {
            val store=TourStore(dir)
            assertEquals(example,store.read(store.save(example)))
            val file=store.create("Fahrt")
            file.bufferedWriterAppend().use {
                val log=TrackLog(it)
                assertFalse(log.accept(Sample(a,1),30.0))
                assertTrue(log.accept(Sample(a,1000),4.0))
                assertFalse(log.accept(Sample(c,2000),4.0))
                assertTrue(log.accept(Sample(b,11000),4.0))
                log.breakSegment()
                assertTrue(log.accept(Sample(c,70000),4.0))
                assertTrue(log.accept(Sample(d,90000),4.0))
                assertEquals(30000L,log.durationMs)
                assertEquals(example.distance,log.meters,0.01)
            }
            assertEquals(2,store.read(file).segments.size)
        } finally {dir.deleteRecursively()}
    }
    @Test fun powerModeAndLocalAmenities() = kotlinx.coroutines.runBlocking {
        assertEquals(1000L,Power.interval(true,true))
        assertEquals(4000L,Power.interval(true,false))
        val dir=Files.createTempDirectory("poi-test").toFile()
        val tile=Tile.at(a)
        val points=try {
            val types=mapOf("PARK" to "Fahrradparkplatz","SHOP" to "Fahrradladen","REPAIR" to "Reparaturstation","WATER" to "Trinkwasser")
            File(dir,"${tile.id}.points").bufferedWriter().use { out ->
                File("generated/assets/pois.tsv").forEachLine { row ->
                    val (type,x,y,name)=row.split('\t')
                    out.appendLine(poiRow(name,types.getValue(type),Position(x.toDouble(),y.toDouble())))
                }
            }
            MapIndexes(dir,null,setOf(tile)).around(a,30000.0,limit=10000).others
        } finally {dir.deleteRecursively() }
        assertEquals(bikeCategories.toSet(),points.map { it.category }.toSet())
        assertTrue(points.zipWithNext().all { a.distance(it.first.position)<=a.distance(it.second.position) })
    }

    @Test fun vectorTileAmenities() {
        val feature=Vector.Feature.newBuilder().setType(Vector.GeomType.POINT)
            .addTags(0).addTags(0).addTags(1).addTags(1).addAllGeometry(listOf(9,4096,4096))
        val layer=Vector.Layer.newBuilder().setName("poi").setVersion(2).setExtent(4096)
            .addKeys("subclass").addKeys("name")
            .addValues(Vector.Value.newBuilder().setStringValue("drinking_water"))
            .addValues(Vector.Value.newBuilder().setStringValue("Brunnen")).addFeatures(feature)
        val rows=mutableListOf<Address>()
        TileAddresses.decode(Vector.newBuilder().addLayers(layer).build().toByteArray(),8802,5373,
            poi={ name,category,p -> rows.add(Address(name,"","","",p,category=category)) },emit=null)
        val point=rows.single()
        assertEquals("Trinkwasser",point.category)
        assertEquals("Brunnen",point.label)
        assertTrue(point.position.lon in 13.0..14.0)
    }
}
