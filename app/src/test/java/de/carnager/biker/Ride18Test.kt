package de.carnager.biker

import java.io.File
import java.nio.file.Files
import org.junit.Assert.*
import org.junit.Test

class Ride18Test : RoutingFixture() {
    private val a=Position(7.14,51.26)
    private val b=Position(7.144,51.26)
    private val c=Position(7.144,51.264)
    private val route=Route(listOf(a,b,c),725,145,listOf(Turn(1,"←","Links abbiegen")))
    private val original=Ride(route,c)
    private val dir=File("generated/assets")

    @Test fun replayUsesVirtualTimeAndCompletes() {
        val sim=Simulation(original)
        assertEquals(90.0,sim.ride.fix!!.bearing!!,.1)
        sim.paused=true
        sim.advance()
        assertEquals(1000,sim.ride.fix!!.time)
        sim.paused=false
        sim.rate=12
        sim.advance()
        assertEquals(2000,sim.ride.fix!!.time)
        sim.approach(false)
        assertTrue(sim.ride.guidance.distance!! in 52..57)
        var heard=false
        repeat(150) {
            sim.advance()
            if(sim.ride.guidance.announcement=="Links abbiegen") heard=true
        }
        assertTrue(heard)
        assertTrue(sim.ride.guidance.arrived)
        assertNull(RideService.active.value)
    }

    @Test fun briefDriftReturnsToRouteWithoutReroute() {
        val sim=Simulation(original)
        sim.drift()
        sim.advance()
        assertNull(sim.ride.guidance.distance)
        repeat(9) {
            sim.advance()
            assertFalse(sim.needsRoute)
        }
        assertNotNull(sim.ride.guidance.distance)
    }

    @Test fun missedTurnReplansFromSimulatedPosition() {
        val sim=Simulation(original)
        sim.approach(true)
        repeat(22) { sim.advance() }
        assertTrue(sim.needsRoute)
        val fix=sim.ride.fix!!
        assertTrue(fix.position.lon>b.lon)
        val result=Router.plan(dir,fix.position,c,course=fix.bearing)
        sim.rerouted(result)
        assertEquals(result,sim.ride.route)
        assertFalse(sim.needsRoute)
        assertEquals("Route neu berechnet",sim.status)
        assertEquals(original,sim.original)
    }

    @Test fun failedReplanCanContinueAndSeekRespectsStops() {
        val sim=Simulation(original)
        sim.approach(true)
        repeat(25) { sim.advance() }
        sim.rerouted(null)
        assertTrue(sim.blocked)
        sim.continueOnRoute()
        assertFalse(sim.blocked)
        repeat(130) { sim.advance() }
        assertTrue(sim.ride.guidance.arrived)
        val stop=Stop(1,Place(b,"Bäckerei"))
        val stopped=Simulation(original.copy(route=route.copy(stops=listOf(stop))))
        assertNull(stopped.nextTurn())
        repeat(60) { stopped.advance() }
        assertEquals(1,stopped.ride.visited)
    }

    @Test fun realRouteReplayReachesDestination() {
        val start=Position(7.13,51.25)
        val end=Position(7.18,51.25)
        val r=Router.plan(dir,start,end)
        val sim=Simulation(Ride(r,end))
        repeat(r.meters/4+100) {
            sim.advance()
            assertFalse(sim.needsRoute)
        }
        assertTrue(sim.ride.guidance.arrived)
    }

    @Test fun recoveryRestoresStopsDetoursProgressAndMuteWithoutAnOldFix() {
        val root=Files.createTempDirectory("ride").toFile()
        try {
            val stop=Stop(1,Place(b,"Bäckerei"))
            val ride=Ride(route.copy(stops=listOf(stop),via=listOf(a)),c,Profile.RELAXED,
                Preferences(true,false,true,listOf(a),listOf(c),listOf(b)),
                guidance=Guidance("Alt"),fix=Fix(a,5.0,100),lastPosition=a,voice=true,destinationName="Schöne Straße 24")
            val archive=RideArchive(root)
            archive.save(ride,100)
            archive.checkpoint(ride.copy(visited=1,fraction=.5,muted=true),300)
            val saved=RideArchive(root).load(500)!!
            assertEquals(ride.route,saved.route)
            assertEquals(ride.profile,saved.profile)
            assertEquals(ride.destinationName,saved.destinationName)
            assertEquals(ride.preferences,saved.preferences)
            assertTrue(saved.remainingStops().isEmpty())
            assertTrue(saved.muted)
            assertNull(saved.fix)
            assertNull(saved.lastPosition)
            assertFalse(saved.voice)
            assertEquals(.5,saved.fraction,.01)
            val nav=Navigator(saved.route).apply { restore(saved.visited,saved.fraction) }
            assertTrue(nav.update(Fix(c,5.0,2000)).arrived)
            archive.clear()
            assertNull(archive.load(550))
        } finally { root.deleteRecursively() }
    }

    @Test fun oldDamagedOrUnrelatedCheckpointsCannotReviveARide() {
        val root=Files.createTempDirectory("bad").toFile()
        try {
            val archive=RideArchive(root)
            archive.save(original,100)
            archive.checkpoint(original.copy(fraction=.95),200)
            val checkpoint=File(root,"active-progress")
            val stale=checkpoint.readBytes()
            val track=Ride(route.copy(trackOnly=true,turns=emptyList()),c)
            archive.save(track,300)
            checkpoint.writeBytes(stale)
            assertEquals(track,archive.load(400))
            checkpoint.writeText("interrupted")
            assertEquals(track,archive.load(500))
            assertNull(archive.load(86_401_000))
            assertFalse(File(root,"active-ride").exists())
            File(root,"active-ride").writeText("broken")
            assertNull(archive.load(100))
        } finally { root.deleteRecursively() }
    }

    @Test fun restorePicksTheLaterLegAtACrossing() {
        val loop=Route(listOf(a,b,c,b,a),1450,300)
        val nav=Navigator(loop).apply { restore(0,.81) }
        val update=nav.update(Fix(b,4.0,0))
        assertTrue(update.remaining!!<300)
    }

    @Test fun gpsAndDisplayAdaptToSpeedAndAccuracy() {
        fun ride(m:Int,speed:Double=5.0,accuracy:Double=5.0)=original.copy(
            guidance=Guidance("Links",distance=m),fix=Fix(a,accuracy,100,speed=speed))
        assertEquals(1000L,Power.guidanceInterval(false,ride(5000)))
        assertEquals(1000L,Power.guidanceInterval(true,ride(200)))
        assertEquals(1000L,Power.guidanceInterval(true,ride(290,12.0)))
        assertEquals(2000L,Power.guidanceInterval(true,ride(300)))
        assertEquals(4000L,Power.guidanceInterval(true,ride(1000)))
        assertEquals(1000L,Power.guidanceInterval(true,ride(1000,accuracy=17.0)))
        assertEquals(1000L,Power.guidanceInterval(true,ride(1000).copy(updating=true)))
        assertEquals(1000L,Power.guidanceInterval(true,original))
        assertTrue(Power.canDim(ride(1000)))
        assertFalse(Power.canDim(ride(300)))
        assertFalse(Power.canDim(ride(1000,0.0)))
        assertFalse(Power.canDim(ride(1000,accuracy=23.0)))
    }
}
