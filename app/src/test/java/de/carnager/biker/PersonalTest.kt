package de.carnager.biker

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class PersonalTest : RoutingFixture() {
    val a=Position(7.14,51.26)
    fun at(x:Int,y:Int=0)=Position(a.lon+x/69650.0,a.lat+y/111250.0)
    val path=listOf(a,at(300),at(300,300))
    val r=Route(path,600,120)

    @Test fun exactSelectionAndClosureAvoidsStops() {
        val m=PathMeasure(path)
        val hit=m.nearest(at(110,5))
        assertEquals(110.0,hit.along,1.0)
        assertEquals(5.0,hit.gap,.05)
        val segment=m.slice(420.0,110.0)
        assertEquals(3,segment.size)
        assertEquals(310.0,PathMeasure(segment).total,.4)
        val fix=Fix(at(110),4.0,100)
        val closure=r.blockAhead(fix,110.0/600)!!
        assertEquals(80.0,fix.position.distance(closure),1.0)
        assertNull(r.copy(stops=listOf(Stop(1,Place(closure,"Pause")))).blockAhead(fix,110.0/600))
        assertNull(r.blockAhead(Fix(at(300,280),5.0,100),.97))
        assertNull(r.blockAhead(Fix(at(100,50),4.0,100),.15))
    }

    @Test fun climbsDescentsAndSurfaceBoundaries() {
        val terrain=Terrain(8,9,listOf(Height(0.0,10.0),Height(30.0,13.0),Height(100.0,18.0),Height(200.0,9.0)),
            emptyMap(),0,0,listOf(SurfaceKind.GRAVEL,SurfaceKind.GRAVEL,SurfaceKind.UNKNOWN))
        assertEquals(listOf("Schotter / Natur","+8 %","-9 %"),terrain.details().map { it.label })
        assertEquals(2,terrain.details().first().to)
        assertTrue(terrain.copy(heights=emptyList()).details().none { it.kind!="rough" })
    }

    @Test fun learningRequiresConfirmedDivergenceAndSeparateRides() {
        val trial=Deviation()
        val old=Ride(r,path.last(),fraction=.25)
        val detour=Route(listOf(at(150,45),at(450,45)),300,55)
        fun sample(x:Int,quality:Double=4.0)=Ride(detour,path.last(),fraction=x/300.0,
            fix=Fix(at(150+x,45),quality,1000L*x,speed=4.0),guidance=Guidance("Test",remaining=300-x))
        trial.start(old,detour)
        assertTrue(trial.match(sample(100,25.0)).isEmpty())
        assertTrue(trial.match(sample(130)).isEmpty())
        trial.start(old,detour)
        for(x in 5..120 step 10) assertTrue(trial.match(sample(x)).isEmpty())
        val pair=trial.match(sample(135))
        assertEquals(listOf(false,true),pair.map { it.avoid })
        assertTrue(trial.match(sample(150)).isEmpty())
        var data=listOf<Suggestion>()
        repeat(4) { i ->
            data=data.observe(pair.first(),i.toString())
            data=data.observe(pair.first().copy(points=pair.first().points.reversed()),i.toString())
        }
        assertEquals(4,data.single().count)
        val rejected=listOf(data.single().copy(dismissed=true))
        assertEquals(rejected,rejected.observe(pair.first(),"another"))
    }

    @Test fun rideMeterExcludesPauseJumpsAndStaleIntervals() {
        val meter=Meter(Metrics())
        fun update(x:Int,t:Long,alt:Double)=meter.update(Fix(at(x),4.0,t*1000,speed=5.0,elevation=alt))
        update(0,0,100.0)
        update(5,1,102.0)
        update(10,2,106.0)
        assertEquals(6.0,meter.value.ascent!!,.01)
        meter.reset()
        update(250,300,75.0)
        update(255,301,75.0)
        update(950,302,75.0)
        assertEquals(15.0,meter.value.meters,.2)
        assertEquals(4000L,meter.value.millis)
        assertEquals(6.0,meter.value.ascent!!,.01)
    }

    @Test fun turnPatternsIgnoreAdvanceWarnings() {
        val turn=Guidance("Links","←",announcement="Links")
        assertNull(pulse(turn.copy(announcement="In 80 Metern. Links")))
        assertEquals(2,pulse(turn)!!.size)
        assertEquals(4,pulse(turn.copy(arrow="→"))!!.size)
        assertEquals(6,pulse(turn.copy(arrow="↶"))!!.size)
    }

    @Test fun sectionsAndTripMetricsSurviveARestart() {
        val root=Files.createTempDirectory("metrics").toFile()
        try {
            val archive=RideArchive(root)
            val prefs=Preferences(sections=listOf(RoadSection(path,true,true)))
            val ride=Ride(r,path.last(),preferences=prefs,origin=at(-100),sessionId="ride")
            archive.save(ride)
            val next=ride.copy(metrics=Metrics(345.0,100000,15.0))
            archive.checkpoint(next)
            assertEquals(next,RideArchive(root).load())
        } finally { root.deleteRecursively() }
    }

    @Test fun avoidSectionChangesAnActualRoute() {
        val dir=File("generated/assets")
        val start=Position(7.13,51.25)
        val end=Position(7.18,51.25)
        val route=Router.plan(dir,start,end)
        val m=PathMeasure(route.points)
        val section=RoadSection(m.slice(m.total*.4,m.total*.45),true)
        val other=Router.plan(dir,start,end,prefs=Preferences(sections=listOf(section)))
        assertNotEquals(route.points,other.points)
        assertEquals(route.points.size-1,route.terrain!!.edges.size)
    }
}
