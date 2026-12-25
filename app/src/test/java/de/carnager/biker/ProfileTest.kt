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

    @Test fun allAvoidForbiddenFootwayAndWrongDirection() {
        for (profile in Profile.entries) {
            val route = Router.plan(dir, Position(7.143585,51.269515), Position(7.142586,51.270332), profile)
            assertTrue(route.points.any { it.lon > 7.1447 })
        }
    }
}
