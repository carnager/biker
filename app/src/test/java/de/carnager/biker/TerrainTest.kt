package de.carnager.biker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class TerrainTest : RoutingFixture() {
    private val dir = File("generated/assets")
    private val a = Position(7.13,51.25)
    private val b = Position(7.18,51.25)
    @Test fun compareTerrain() {
        for ((start,end) in listOf(a to b,Position(7.120756,51.262089) to Position(7.195,51.277))) {
            for (p in Profile.entries) {
                val r = Router.plan(dir,start,end,p)
                val t = r.terrain!!
                println("$p ${r.meters}m ${r.seconds}s ${t.climb} up ${t.descent} down ${t.cycleMeters} bike ${t.majorMeters} major ${t.surfaces}")
                assertTrue(t.heights.isNotEmpty())
                assertEquals(r.meters.toDouble(),t.surfaces.values.sum().toDouble(),3.0)
            }
        }
    }
    @Test fun switches() {
        val baseline = Router.plan(dir,a,b)
        val flatter = Router.plan(dir,a,b,prefs=Preferences(flat=true))
        val quiet = Router.plan(dir,a,b,prefs=Preferences(quiet=true))
        assertNotEquals(flatter.points,quiet.points)
        // Everyday already avoids most of it. Fast shows what the switch does.
        assertTrue(quiet.terrain!!.majorMeters <= baseline.terrain!!.majorMeters)
        val direct = Router.plan(dir,a,b,Profile.DIRECT)
        val quietDirect = Router.plan(dir,a,b,Profile.DIRECT,Preferences(quiet=true))
        assertTrue(quietDirect.terrain!!.majorMeters < direct.terrain!!.majorMeters / 2)
        assertEquals(baseline,Router.plan(dir,a,b))
        val start = Position(7.120756,51.262089)
        val end = Position(7.195,51.277)
        val smooth = Router.plan(dir,start,end,prefs=Preferences(smooth=true))
        assertTrue(smooth.terrain!!.cycleMeters > 5500)
        assertTrue((smooth.terrain.surfaces[SurfaceKind.STONES] ?: 0) < 100)
    }

    @Test fun personalPoints() {
        val standard = Router.plan(dir,a,b)
        val middle = standard.points[standard.points.size/2]
        val avoid = Router.plan(dir,a,b,prefs=Preferences(avoided=listOf(middle)))
        assertTrue(avoid.points.minOf { it.distance(middle) }>45)
        val prefer = Router.plan(dir,a,b,prefs=Preferences(preferred=listOf(avoid.points.maxBy { p -> standard.points.minOf { it.distance(p) } })))
        assertEquals(1,prefer.via.size)
        assertTrue(prefer.meters <= standard.meters * 1.2)
        assertTrue(prefer.points.minOf { it.distance(prefer.via.single()) } < 40)
        assertEquals(standard,Router.plan(dir,a,b,prefs=Preferences(preferred=listOf(Position(7.22,51.30)))))
    }
}
