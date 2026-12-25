package de.carnager.biker

import java.io.File
import org.junit.After
import org.junit.Before

abstract class RoutingFixture : GermanTest() {
    @Before fun mountTestArea() {
        val west=Tile.at(Position(7.07,51.303))
        val east=Tile.at(Position(7.23,51.228))
        val tiles=buildSet {
            for(x in west.x..east.x) for(y in west.y..east.y) add(Tile(x,y))
        }
        Coverage.current=Coverage(tiles,Square.installed(File("generated/assets")))
    }
    @After fun unmountTestArea() { Coverage.current=Coverage() }
}
