package de.carnager.biker

import java.io.File
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class GuidanceTest : RoutingFixture() {
    private val dir=File("generated/assets")
    private val home=Position(7.15,51.26)
    private fun north(m:Int,east:Int=0)=Position(home.lon+east/69650.0,home.lat+m/111250.0)

    @Test fun streetNameIsSpokenAndShown() {
        val route=Route(listOf(north(0),north(300),north(300,300)),600,120,listOf(Turn(1,"→","Rechts abbiegen")))
        val nav=Navigator(route).apply { names=mapOf(1 to "Funckstraße") }
        nav.update(Fix(north(200),5.0,1000,0.0,5.0))
        val prepare=nav.update(Fix(north(240),5.0,4000,0.0,5.0))
        assertEquals("In 60 Metern. Rechts abbiegen auf Funckstraße",prepare.announcement)
        assertEquals("Funckstraße",prepare.street)
        val act=nav.update(Fix(north(285),5.0,9000,0.0,5.0))
        assertEquals("Rechts abbiegen auf Funckstraße",act.announcement)
        assertEquals(4,pulse(act)!!.size)
        assertNull(pulse(prepare))
    }

    @Test fun closeTurnsAreSpokenTogetherOnce() {
        val route=Route(listOf(north(0),north(300),north(300,25),north(600,25)),625,125,
            listOf(Turn(1,"→","Rechts abbiegen"),Turn(2,"←","Links abbiegen")))
        val nav=Navigator(route)
        val said=mutableListOf<String>()
        for(m in 200..299 step 5) nav.update(Fix(north(m),4.0,m*200L,0.0,5.0)).announcement?.let(said::add)
        for(e in 5..25 step 5) nav.update(Fix(north(300,e),4.0,(300+e)*200L,90.0,5.0)).announcement?.let(said::add)
        assertEquals(listOf("In 90 Metern. Rechts abbiegen","Rechts abbiegen, dann links abbiegen","Links abbiegen"),
            said.map { it.replace("In 100 ","In 90 ").replace("In 70 ","In 90 ") })
    }

    @Test fun uncertaintyKeepsTheLastConfirmedGuidanceSilently() {
        val route=Route(listOf(north(0),north(800)),800,160)
        val nav=Navigator(route)
        nav.update(Fix(north(100),5.0,1000,0.0,5.0))
        val poor=nav.update(Fix(north(105),60.0,2000,0.0,5.0))
        assertNull(poor.distance)
        assertNull(poor.announcement)
        assertEquals(700,poor.held!!.distance)
        assertNotNull(poor.held.seconds)
        assertNull(poor.held.announcement)
    }

    @Test fun arrivalTimeFollowsTheClimbNotTheAverage() {
        val route=Route(listOf(north(0),north(500),north(1000)),1000,400,times=listOf(0f,300f,400f))
        assertEquals(100,Navigator(route).update(Fix(north(500),4.0,1000,0.0,4.0)).seconds)
        val old=Navigator(route.copy(times=emptyList())).update(Fix(north(500),4.0,1000,0.0,4.0))
        assertEquals(200,old.seconds)
        val real=Router.plan(dir,Position(7.13,51.25),Position(7.18,51.25))
        assertEquals(real.points.size,real.times.size)
        assertTrue(real.times.zipWithNext().all { it.first<=it.second })
        assertEquals(real.seconds.toDouble(),real.times.last().toDouble(),2.0)
    }

    @Test fun paceLearnsSlowlyAndIgnoresShortRides() {
        val meter=PaceMeter()
        fun ride(from:Int,to:Int,slowdown:Double) {
            for(s in from..to) meter.update(Guidance("",seconds=5000-s),(s*slowdown*1000).toLong())
        }
        ride(0,100,1.5)
        assertNull(meter.settled(1.0))
        assertEquals(1.0,meter.live(1.0),.001)
        ride(101,1000,1.5)
        assertEquals(1.15,meter.settled(1.0)!!,.02)
        assertTrue(meter.live(1.0) in 1.1..1.4)
    }

    @Test fun shapingPointsAreSilentButRealStopsAreNot() {
        fun drive(name:String):List<String> {
            val route=Route(listOf(north(0),north(300),north(600)),600,120,
                stops=listOf(Stop(1,Place(north(300),name))))
            val nav=Navigator(route)
            return (0..600 step 5).mapNotNull { nav.update(Fix(north(it),4.0,it*200L,0.0,5.0)).announcement }.distinct()
        }
        assertTrue(drive("Bäckerei").any { "Zwischenziel" in it })
        assertEquals(listOf("In 70 Metern. Ziel","Ziel erreicht"),drive(ROUTE_POINT))
    }

    @Test fun loopHasTheWantedLengthAndDoesNotArriveAtTheStart() {
        val start=Position(7.17,51.25)
        val t=System.nanoTime()
        for(meters in listOf(10_000,25_000)) {
            val loop=Loops.find(dir,start,meters,Profile.EVERYDAY,Preferences(noSteps=true),null)!!
            println("loop $meters -> ${loop.route.meters} repeated ${loop.repeated} calm ${loop.route.calmShare}")
            assertTrue("$meters -> ${loop.route.meters}",abs(loop.route.meters-meters)<meters*.2)
            assertTrue(loop.repeated<.35)
            val path=PathMeasure(loop.route.points)
            val nav=Navigator(loop.route)
            var arrivedAt=-1.0
            var m=0.0
            var time=0L
            while(m<=path.total+20 && arrivedAt<0) {
                time+=1000
                val g=nav.update(Fix(path.point(m),4.0,time,path.point(m-2).bearingTo(path.point(m+2)),6.0))
                if(g.arrived) arrivedAt=m
                m+=6
            }
            assertTrue("arrived at $arrivedAt of ${path.total}",arrivedAt>path.total*.97)
        }
        println("loops took ${(System.nanoTime()-t)/1e9} s")
    }

    @Test fun stairsAreAvoidedAndReported() {
        val from=Position(7.10226,51.25935)
        val to=Position(7.14725,51.27129)
        val with=Router.plan(dir,from,to)
        val without=Router.plan(dir,from,to,prefs=Preferences(noSteps=true))
        assertTrue(with.terrain!!.stairs>0 && with.terrain.stepMeters>0)
        assertEquals(0,without.terrain!!.stairs)
        assertEquals(0,Router.plan(dir,from,to,prefs=Preferences(bike=Bike.CARGO)).terrain!!.stepMeters)
        assertEquals(with.points.size-1,with.terrain.comfort.size)
        assertTrue(with.calmShare!! in 1..100)
    }

    @Test fun bikesChangeTimeAndLeaveTheDefaultAlone() {
        val from=Position(7.13,51.25)
        val to=Position(7.18,51.25)
        fun time(b:Bike)=Router.plan(dir,from,to,prefs=Preferences(bike=b)).let { it.seconds.toDouble()/it.meters }
        val base=Router.plan(dir,from,to)
        assertTrue(time(Bike.EBIKE)<time(Bike.CITY))
        assertTrue(time(Bike.CARGO)>time(Bike.CITY))
        assertEquals(base,Router.plan(dir,from,to))
    }

    @Test fun comfortFromTags() {
        fun of(vararg tags:Pair<String,String>)=mapOf(*tags).comfort()
        assertEquals(Comfort.PATH,of("highway" to "cycleway"))
        assertEquals(Comfort.PATH,of("highway" to "secondary","cycleway:right" to "track"))
        assertEquals(Comfort.BUSY,of("highway" to "secondary"))
        assertEquals(Comfort.MIXED,of("highway" to "primary","cycleway" to "lane"))
        assertEquals(Comfort.QUIET,of("highway" to "residential"))
        assertEquals(Comfort.MIXED,of("highway" to "residential","estimated_traffic_class" to "6"))
    }
}
