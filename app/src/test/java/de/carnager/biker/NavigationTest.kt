package de.carnager.biker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class NavigationTest : RoutingFixture() {
    @Test fun scaleFitsAndUsesRoundUnits() {
        assertEquals(20,scaleMeters(49.99))
        assertEquals(50,scaleMeters(50.0))
        assertEquals(1000,scaleMeters(1520.0))
        assertEquals(200000,scaleMeters(320000.0))
    }
    private val dir = File("generated/assets")
    private val start = Position(7.120756, 51.262089)
    private val end = Position(7.195, 51.277)
    private val trasse by lazy { Router.plan(dir, start, end) }

    @Test fun brouterTurnsHaveTrackIndices() {
        val turn = trasse.turns.first()
        assertEquals("Links abbiegen", turn.text)
        val guide = Navigator(trasse).update(Fix(start, 5.0, 0))
        assertTrue(guide.distance!! in 5300..5800)
        assertTrue(trasse.points[turn.index].distance(Position(7.19584,51.273359)) < 30)
    }

    @Test fun e_singleParallelDriftAndPoorFixDoNotReroute() {
        val nav = Navigator(trasse)
        val offset = Position(start.lon, start.lat + .00035)
        nav.update(Fix(start, 5.0, 0))
        val drift = nav.update(Fix(offset, 5.0, 2000))
        assertFalse(drift.reroute)
        assertNull(drift.announcement)
        assertNull(nav.update(Fix(offset, 50.0, 3000)).distance)
        assertFalse(nav.update(Fix(offset, 5.0, 6000)).reroute)
        assertEquals("Links abbiegen", nav.update(Fix(start, 5.0, 7000)).text)
        assertNull(nav.lost().distance)
    }

    @Test fun f_confirmedSwitchRoutesAlongNordbahntrasse() {
        val road = Position(start.lon, start.lat + .00035)
        val nav = Navigator(Route(listOf(road, road.copy(lon = 7.13), end), 6000, 1200))
        nav.update(Fix(road, 4.0, 0))
        val fixes = (1..5).map { Fix(start.copy(lon=start.lon + it*.00006), 4.0, it*1000L, 90.0) }
        val updates = fixes.map(nav::update)
        assertTrue(updates.dropLast(1).none { it.reroute })
        assertTrue(updates.last().reroute)
        val newRoute = Router.plan(dir, fixes.last().position, end)
        assertTrue(newRoute.points.any { it.distance(Position(7.1453,51.26711)) < 5 })
        assertTrue(Navigator(newRoute).update(fixes.last()).distance!! > 5000)
    }

    @Test fun snappedStartDoesNotLoop() {
        val courtyard = Position(7.145, 51.259)
        val route = Router.plan(dir, courtyard, end)
        val nav = Navigator(route, courtyard)
        for (i in 0..20) {
            assertFalse(nav.update(Fix(courtyard, 5.0, i*1000L)).reroute)
        }
        assertNotNull(nav.update(Fix(route.points.first(), 5.0, 21000)).distance)
    }

    @Test fun promptsOnceThenArrival() {
        val corner = start.copy(lon = start.lon + .002)
        val finish = corner.copy(lat = corner.lat + .001)
        val nav = Navigator(Route(listOf(start,corner,finish),251,60,listOf(Turn(1,"←","Links abbiegen"))))
        fun at(lon: Double, time: Long) = nav.update(Fix(start.copy(lon=lon), 4.0, time))
        assertNull(at(start.lon,0).announcement)
        assertNotNull(at(start.lon + .0008, 2000).announcement)
        assertNull(at(start.lon + .0009, 3000).announcement)
        assertEquals("Links abbiegen", at(start.lon + .0019, 6000).announcement)
        assertNull(at(start.lon + .002, 7000).announcement)
        assertTrue(nav.update(Fix(finish,4.0,16000)).arrived)
    }
    private fun east(m: Int, offset: Int = 0) = start.copy(
        lon = start.lon + m / 69650.0, lat = start.lat + offset / 111250.0)
    private fun straight() = Navigator(Route(listOf(start,east(500)),500,100))

    @Test fun stationaryDriftDoesNotReroute() {
        val nav = straight()
        nav.update(Fix(start,5.0,0))
        for (i in 1..25) {
            assertFalse(nav.update(Fix(east(i%3,35),5.0,i*1000L)).reroute)
            assertFalse(nav.update(Fix(east(i*3,40),5.0,i*1000L+500,speed=0.1)).reroute)
        }
    }

    @Test fun parallelOffsetNeedsSustainedMovementAndResetsOnReturn() {
        val nav = straight()
        fun at(i:Int, offset:Int) = nav.update(Fix(east(i*5,offset),6.0,i*1000L,90.0,5.0))
        at(0,0)
        for(i in 1..9) assertFalse(at(i,18).reroute)
        assertNotNull(at(10,0).distance)
        for(i in 11..20) assertFalse(at(i,18).reroute)
        assertTrue(at(21,18).reroute)
    }

    @Test fun ridingBackwardsAlongTheRouteIsARealDeparture() {
        val nav = straight()
        nav.update(Fix(east(150),4.0,0,90.0,5.0))
        val fixes=(1..5).map { nav.update(Fix(east(150-it*5),4.0,it*1000L,270.0,5.0)) }
        assertTrue(fixes.dropLast(1).none { it.reroute })
        assertTrue(fixes.last().reroute)
    }

    @Test fun movingRerouteRespectsOneWayAndKeepsStops() {
        val from=Position(7.143585,51.269515)
        val to=Position(7.142586,51.270332)
        val legal=Router.plan(dir,from,to,course=270.0)
        assertTrue(legal.points.any { it.lon>7.1447 })
        val via=Place(Position(7.1453,51.26711),"Trasse")
        val continuing=Router.plan(dir,start,end,stops=listOf(via),course=90.0)
        assertEquals(via,continuing.stops.single().place)
        assertTrue(continuing.points[4].lon>start.lon)
    }
    @Test fun continueWestOnNordbahntrasseWhenTheNextExitIsReasonable() {
        val here=Position(7.139531,51.265814)
        val there=Position(7.15,51.26)
        val baseline=Router.plan(dir,here,there)
        val riding=Router.plan(dir,here,there,course=270.0)
        fun heading(route:Route)=here.bearingTo(route.points.first { here.distance(it)>18 })
        assertTrue(heading(baseline) in 60.0..120.0)
        assertTrue(heading(riding) in 240.0..300.0)
        assertTrue(riding.meters<=baseline.meters*1.2)
        assertTrue(riding.seconds<=baseline.seconds+120)
    }
}
