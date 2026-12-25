package de.carnager.biker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class RouterTest : RoutingFixture() {
    private val directory = File("generated/assets")
    private val start = Position(7.120756, 51.262089)
    private val end = Position(7.195, 51.277)

    @Test fun nordbahntrasse() {
        val route = Router.plan(directory, start, end)
        assertTrue(route.meters in 5800..6300)
        assertTrue(route.seconds in 900..1600)
        assertEquals(start.lon, route.points.first().lon, 0.0001)
        assertEquals(end.lat, route.points.last().lat, 0.0003)
        assertTrue(route.points.any { it.lon in 7.1452..7.1454 && it.lat in 51.2670..51.2672 })
    }

    @Test fun forbiddenFootway() {
        val route = Router.plan(directory, Position(7.143585,51.269515), Position(7.142586,51.270332))
        // East around the block. The shorter western detour uses a one-way backwards.
        assertTrue(route.points.any { it.lon > 7.1447 })
        assertTrue(route.meters in 370..430)
    }

    @Test(expected = IllegalArgumentException::class)
    fun outsideRegion() { Router.plan(directory, start, Position(8.0, 51.26)) }
}
