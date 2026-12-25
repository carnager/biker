package de.carnager.biker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class StopsTest : RoutingFixture() {
    private val start = Position(7.120756,51.262089)
    private val end = Position(7.195,51.277)
    private val first = Place(Position(7.1453,51.26711),"Trasse")
    private val second = Place(Position(7.154926,51.253188),"Innenstadt")
    @Test fun orderedStops() {
        val options = Router.compare(File("generated/assets"),start,end,stops=listOf(first,second))
        for (profile in Profile.entries) {
            val r = options[profile]
            assertEquals(listOf(first,second),r.stops.map { it.place })
            assertTrue(r.stops.first().index < r.stops.last().index)
            for (stop in r.stops) assertTrue(r.points[stop.index].distance(stop.place.position)<35)
        }
    }

    @Test fun detourAvoidsEntireCircle() {
        val dir = File("generated/assets")
        val normal = Router.plan(dir,start,end)
        val point = normal.points[normal.points.size/2]
        assertTrue(normal.points.intersectsBlock(point))
        val changed = Router.plan(dir,start,end,prefs=Preferences(blocked=listOf(point)))
        assertFalse(changed.points.intersectsBlock(point))
        assertTrue(changed.meters>normal.meters)
        assertTrue(listOf(start,end).intersectsBlock(Position((start.lon+end.lon)/2,(start.lat+end.lat)/2)))
    }

    @Test fun remainingStopsSurviveNewCalculation() {
        val dir = File("generated/assets")
        val route = Router.plan(dir,start,end,stops=listOf(first,second))
        val ride = Ride(route,end,visited=1)
        assertEquals(listOf(second),ride.remainingStops())
        val next = Router.plan(dir,first.position,end,stops=ride.remainingStops())
        assertEquals(listOf(second),next.stops.map { it.place })
    }

    @Test fun doNotSkipAStopAtAnIntersection() {
        val mid = start.copy(lon=start.lon+.001)
        val far = start.copy(lon=start.lon+.002)
        val stop = Stop(1,Place(mid,"Bäckerei"))
        val navigator = Navigator(Route(listOf(start,mid,far,start),280,60,stops=listOf(stop)))
        fun at(p: Position, t: Long) = navigator.update(Fix(p,4.0,t))
        assertEquals("Stopp · Bäckerei",at(start,0).text)
        assertEquals("Zwischenziel erreicht",at(mid,5000).text)
        assertEquals(1,navigator.visited)
        assertFalse(at(mid,6000).arrived)
        assertFalse(at(far,11000).arrived)
        assertTrue(at(start,21000).arrived)
    }

    @Test fun cameraAndLight() {
        assertTrue(rideZoom(20)>rideZoom(100) && rideZoom(100)>rideZoom(500))
        assertEquals(350.0,smoothBearing(350.0,null),0.01)
        assertTrue(smoothBearing(359.0,1.0)>359)
        val noon = java.time.Instant.parse("2026-06-21T12:00:00Z")
        assertFalse(isNight(start,noon))
        assertTrue(isNight(start,noon.plusSeconds(43200)))
        assertTrue(isNight(Position(-170.0,0.0),noon))
    }

    @Test fun plannedStopsTakePriorityOverPreferences() {
        val prefs = Preferences(preferred=listOf(Position(7.154926,51.253188)))
        val planned = Router.plan(File("generated/assets"),start,end,prefs=prefs,stops=listOf(first))
        assertEquals(first,planned.stops.single().place)
        assertTrue(planned.points[planned.stops.single().index].distance(first.position)<35)
    }

    @Test fun savedJourneyKeepsStopOrder() {
        val trip = Journey(Place(start,"A"),Place(end,"B"),Profile.EVERYDAY,listOf(first,second))
        assertFalse(trip.sameAs(trip.copy(stops=trip.stops.reversed())))
        assertFalse(trip.sameAs(trip.copy(stops=emptyList())))
        assertEquals("A → Trasse → Innenstadt → B",trip.label)
        assertTrue(trip.sameAs(trip.copy(stops=listOf(first.copy(name="Anderer Name"),second))))
    }
}
