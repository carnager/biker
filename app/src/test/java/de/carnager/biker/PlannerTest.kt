package de.carnager.biker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class PlannerTest : RoutingFixture() {
    private val dir=File("generated/assets")
    private val home=Position(7.15,51.26)
    private fun at(x:Int,y:Int)=Position(home.lon+x/69650.0,home.lat+y/111250.0)

    @Test fun coloursCoverTheWholeRouteOnce() {
        val route=Router.plan(dir,Position(7.10226,51.25935),Position(7.14725,51.27129))
        for(mode in RouteColors.entries) {
            val strands=route.strands(mode)
            assertEquals(0,strands.first().from)
            assertEquals(route.points.lastIndex,strands.last().to)
            assertTrue(strands.zipWithNext().all { (a,b) -> a.to==b.from && a.color!=b.color })
            assertEquals(PathMeasure(route.points).total,strands.sumOf { it.meters },1.0)
        }
        assertTrue(route.strands(RouteColors.CLIMB).any { it.title!="Flach" })
        assertTrue(route.copy(terrain=null).strands(RouteColors.TRAFFIC).isEmpty())
    }

    @Test fun reroutesDoNotGoBackForShapingPoints() {
        fun shape(x:Int,y:Int)=Place(at(x,y),ROUTE_POINT)
        val loop=listOf(shape(0,2000),shape(2000,2000),shape(2000,0))
        val end=at(0,0)
        assertEquals(loop,loop.withoutPassed(at(0,500),end))
        assertEquals(loop.drop(1),loop.withoutPassed(at(150,1900),end))
        assertEquals(loop.drop(1),loop.withoutPassed(at(800,2100),end))
        // Real stops are never dropped.
        val shop=listOf(Place(at(0,100),"Bäckerei"))+loop
        assertEquals(shop,shop.withoutPassed(at(0,110),end))
    }

    @Test fun alternativesNeedARealBenefit() {
        val route=Router.plan(dir,Position(7.13,51.25),Position(7.18,51.25))
        val same=route.copy(points=route.points.dropLast(1),meters=route.meters+70)
        assertNull(mapOf(Profile.EVERYDAY to route,Profile.RELAXED to same).bestAlternative(Profile.EVERYDAY))
    }

    @Test fun longDurationsReadNaturally() {
        assertEquals("59 Min.",durationText(59))
        assertEquals("1 Std.",durationText(60))
        assertEquals("2 Std. 5 Min.",durationText(125))
    }
}
