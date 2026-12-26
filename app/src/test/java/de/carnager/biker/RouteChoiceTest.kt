package de.carnager.biker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class RouteChoiceTest : RoutingFixture() {
    private val a=Position(7.13,51.25)
    private val b=Position(7.18,51.25)
    private fun sample(id:Int,seconds:Int,major:Int,cycle:Int,rise:Int?) =
        Route(listOf(a,a.copy(lat=a.lat+id*.001),b),4500,seconds,
            terrain=Terrain(rise,null,emptyList(),emptyMap(),cycle,major))

    @Test fun chosenProfileArrivesFirstAndMatchesFullComparison() {
        val dir=File("generated/assets")
        val expected=Router.compare(dir,a,b)
        for(first in Profile.entries) {
            val order=planOrder(first)
            assertEquals(first,order.first())
            assertEquals(Profile.entries.size,order.distinct().size)
            val found=mutableMapOf<Profile,Route>()
            for (p in order) {
                val route=Router.preview(dir,a,b,p,Preferences(),emptyList(),found[Profile.EVERYDAY])
                assertEquals(expected[p],route)
                found[p]=route
            }
        }
    }

    @Test fun meaningfulAlternativeAndGermanTradeoffs() {
        val base=sample(1,1200,1550,1800,65)
        val quiet=sample(2,1380,350,3800,17)
        val routes=mapOf(Profile.EVERYDAY to base,Profile.DIRECT to sample(3,1140,1550,1800,65),
            Profile.RELAXED to quiet,Profile.SPORT to base.copy(seconds=600))
        assertEquals(Profile.RELAXED,routes.bestAlternative(Profile.EVERYDAY))
        assertEquals("+3 Min. · 1,2 km weniger Hauptstraße · 48 m weniger Anstieg",quiet.changesFrom(base))
        assertEquals("−3 Min. · 1,2 km mehr Hauptstraße · 48 m mehr Anstieg",base.changesFrom(quiet))
        assertNull(mapOf(Profile.EVERYDAY to base,Profile.SPORT to base.copy(seconds=600)).bestAlternative(Profile.EVERYDAY))
    }

    @Test fun missingElevationIsNeverInterpretedAsFlat() {
        val text=sample(2,1200,500,3100,null).changesFrom(sample(1,1200,500,1500,65))
        assertFalse(text.contains("Anstieg"))
        assertTrue(text.contains("69 % Radwege"))
    }
    @Test fun variantsAreReallyDifferentAndWorthRiding() {
        val dir=File("generated/assets")
        var offered=0
        for((from,to) in listOf(Position(7.18815,51.25175) to Position(7.09857,51.25639),
            Position(7.13354,51.28394) to Position(7.13166,51.25088),a to b)) {
            val base=Router.plan(dir,from,to)
            val known=mutableListOf(base)
            for(i in 1..2) Router.variant(dir,from,to,Profile.EVERYDAY,Preferences(),i,base,known)?.let { way ->
                assertTrue(known.all { way.sharedWith(it)<.6 })
                assertTrue(way.seconds<=base.seconds*1.25 && way.turns.none { it.arrow=="↶" })
                known+=way
                offered++
            }
            // The search for another way must not leak into the next calculation.
            assertEquals(base,Router.plan(dir,from,to))
        }
        assertTrue("$offered",offered>=2)
    }

    @Test fun poorVariantsAreNotOffered() {
        val base=sample(1,1200,0,1800,20)
        // sample() moves the middle of the line by about 110 m per step.
        val other=sample(9,1300,0,1800,20)
        assertTrue(other.worthOffering(base,listOf(base)))
        assertFalse(base.copy(seconds=1190).worthOffering(base,listOf(base)))
        assertFalse(other.copy(seconds=1600).worthOffering(base,listOf(base)))
        assertFalse(other.copy(meters=6000).worthOffering(base,listOf(base)))
        assertFalse(other.copy(turns=listOf(Turn(1,"↶","@u_turn"))).worthOffering(base,listOf(base)))
        assertFalse(other.copy(terrain=other.terrain!!.copy(stairs=1)).worthOffering(base,listOf(base)))
        assertFalse(other.copy(terrain=other.terrain.copy(comfort=listOf(Comfort.BUSY,Comfort.QUIET))).worthOffering(base,listOf(base)))
    }

    @Test fun profilesNeverChangeTheRidersPower() {
        val dir=File("generated/assets")
        var shared=0
        for((from,to) in listOf(Position(7.105,51.261) to Position(7.195,51.277),
            Position(7.120756,51.262089) to Position(7.145,51.259),Position(7.143585,51.269515) to Position(7.142586,51.270332)))
            for(bike in listOf(Bike.CITY,Bike.EBIKE)) {
                val routes=Profile.entries.map { Router.plan(dir,from,to,it,Preferences(bike=bike)) }
                for(a in routes) for(b in routes) if(a!==b && a.points==b.points) { assertEquals(a.seconds,b.seconds); shared++ }
            }
        assertTrue(shared>0)
    }
}
