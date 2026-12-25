package de.carnager.biker

import java.nio.ByteBuffer
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class TileTest : GermanTest() {
    private val point = Position(13.405, 52.52)
    private val tile = Tile.at(point)
    private val square = Square.at(point)

    @Test fun tilePyramid() {
        assertEquals(tile, Tile.at(tile.center))
        val paths = tile.paths().toSet()
        assertEquals(85, paths.size)
        assertTrue(tile.copy(x = tile.x + 1).paths().none { it in paths })
        assertEquals(Tile(0,0), Tile.at(Position(-180.0,90.0)))
    }

    @Test fun onlyOfferMissingData() {
        val city=Position(7.15,51.26)
        assertTrue(Coverage().missing(city)!!.needsRoads)
        assertTrue(Coverage().missing(city)!!.needsMap)
        assertFalse(Coverage(roads=setOf(Square.at(city))).missing(city)!!.needsRoads)
        assertFalse(Coverage(setOf(tile)).missing(point)!!.needsMap)
        assertFalse(Coverage(roads=setOf(square)).missing(point)!!.needsRoads)
        assertNull(Coverage(setOf(tile), setOf(square)).missing(point))
    }

    @Test fun westernAndSouthernSegments() {
        val west = Square.at(Position(-0.2,-4.3))
        assertEquals("W5_S5.rd5", west.filename)
        assertEquals(20, west.index)
        assertEquals("E10_N50.rd5",square.filename)
        assertEquals(17,square.index)
    }

    @Test fun mergingSquaresKeepsPreviousData() {
        val dir = Files.createTempDirectory("rd5").toFile()
        try {
            val file = dir.resolve(Square(7,51).filename)
            val neighbor = Square(6,51)
            for (s in listOf(Square(7,51),neighbor)) {
                val header = ByteBuffer.allocate(200).putShort(11).array()
                s.merge(file,header,ByteArray(113),ByteArray(4096){s.lon.toByte()})
            }
            assertEquals(setOf(Square(7,51),neighbor),Square.installed(dir))
            val data = file.readBytes()
            assertEquals(6,data[200].toInt())
            assertEquals(7,data[4296].toInt())
        } finally { dir.deleteRecursively() }
    }
}
