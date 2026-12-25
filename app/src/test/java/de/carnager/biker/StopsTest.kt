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

    @Test fun arrivesBesideATinyRoute() {
        fun m(east:Double,north:Double)=Position(start.lon+east/69670,start.lat+north/111250)
        val here=m(0.0,17.0)
        val tiny=Route(listOf(m(0.0,0.0),m(3.0,0.0)),3,1)
        // Rerouted in a yard beside the road, and started there right away.
        for(nav in listOf(Navigator(tiny,here),Navigator(tiny))) {
            val g=nav.update(Fix(here,5.0,0))
            assertTrue(g.arrived)
            assertEquals("Ziel erreicht",g.announcement)
        }
        // A real stop is still ahead, or the destination is further away.
        val stop=Stop(1,Place(m(3.0,0.0),"Bäckerei"))
        assertFalse(Navigator(tiny.copy(stops=listOf(stop)),here).update(Fix(here,5.0,0)).arrived)
        val far=m(0.0,40.0)
        assertFalse(Navigator(tiny,far).update(Fix(far,5.0,0)).arrived)
        // A round trip ends where it starts.
        val round=Route(listOf(m(0.0,0.0),m(900.0,0.0),m(900.0,900.0),m(0.0,0.0)),3070,700,
            stops=listOf(Stop(1,Place(m(900.0,0.0),ROUTE_POINT))))
        assertFalse(Navigator(round,here).update(Fix(here,5.0,0)).arrived)
        // A shaping point does not hold the arrival back.
        val shaped=Navigator(tiny.copy(stops=listOf(Stop(1,Place(m(3.0,0.0),ROUTE_POINT)))),here)
        assertTrue(shaped.update(Fix(here,5.0,0)).arrived)
        assertEquals(1,shaped.visited)
    }

    @Test fun arrivesWhenStandingBesideTheDestination() {
        fun m(east:Double,north:Double)=Position(start.lon+east/69670,start.lat+north/111250)
        val route=Route(listOf(m(0.0,0.0),m(900.0,0.0)),900,200)
        val door=m(900.0,40.0)
        fun arrives(route:Route,at:Position,speed:Double?,accuracy:Double=5.0) =
            Navigator(route,destination=door).update(Fix(at,accuracy,0,speed=speed)).arrived
        assertTrue(arrives(route,m(900.0,30.0),0.0))
        // Riding past on a parallel road, an unknown speed or a poor position prove nothing.
        assertFalse(arrives(route,m(900.0,30.0),5.0))
        assertFalse(arrives(route,m(900.0,30.0),null))
        assertFalse(arrives(route,m(900.0,30.0),0.0,20.0))
        assertFalse(arrives(route,m(900.0,80.0),0.0))
        assertFalse(arrives(route.copy(stops=listOf(Stop(1,Place(m(500.0,0.0),"Bäckerei")))),m(900.0,30.0),0.0))
        // Waiting in the yard before a round trip.
        val round=Route(listOf(m(900.0,20.0),m(0.0,0.0),m(900.0,20.0)),1800,400,stops=listOf(Stop(1,Place(m(0.0,0.0),ROUTE_POINT))))
        assertFalse(arrives(round,m(900.0,42.0),0.0))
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
