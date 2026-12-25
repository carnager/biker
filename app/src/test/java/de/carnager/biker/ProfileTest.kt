package de.carnager.biker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class ProfileTest : RoutingFixture() {
    private val dir = File("generated/assets")

    @Test fun sameGeometryOnNordbahntrasse() {
        val options = Router.compare(dir, Position(7.120756, 51.262089), Position(7.195, 51.277))
        assertFalse(options.distinct)
    }

    @Test fun directSavesTimeAndIsUsedWhenRecalculating() {
        val start = Position(7.13, 51.25)
        val end = Position(7.18, 51.25)
        val options = Router.compare(dir, start, end)
        assertTrue(options.distinct)
        assertTrue(options.direct.seconds < options.everyday.seconds)
        for (profile in Profile.entries) {
            assertEquals(options[profile], Router.plan(dir, start, end, profile))
        }
    }

    // Checks the real engine: it drops every tag that a profile does not use.
    @Test fun trafficEstimatesReachTheMapAndTheCost() {
        val start=Position(7.18815,51.25175)
        val end=Position(7.09857,51.25639)
        fun busy(route:Route)=route.terrain!!.comfort.withIndex()
            .filter { it.value==Comfort.BUSY }.sumOf { (i,_) -> route.points[i].distance(route.points[i+1]) }
        val direct=Router.plan(dir,start,end,Profile.DIRECT)
        // Busy tertiary roads count as well, not only main roads.
        assertTrue(busy(direct)>direct.terrain!!.majorMeters+1000)
        for(profile in listOf(Profile.EVERYDAY,Profile.RELAXED,Profile.SPORT)) {
            val route=Router.plan(dir,start,end,profile)
            assertTrue("$profile ${busy(route)}",busy(route)<busy(direct)/2)
            assertTrue("$profile ${route.meters}",route.meters<=direct.meters*1.2)
        }
    }

    @Test fun allAvoidForbiddenFootwayAndWrongDirection() {
        for (profile in Profile.entries) {
            val route = Router.plan(dir, Position(7.143585,51.269515), Position(7.142586,51.270332), profile)
            assertTrue(route.points.any { it.lon > 7.1447 })
        }
    }
}
