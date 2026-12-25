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
        assertEquals("+3 Min. · 1,2 km weniger Hauptstraße · 48 m weniger Anstieg",quiet.changesFrom(base,Profile.RELAXED,Profile.EVERYDAY))
        assertEquals("−3 Min. · 1,2 km mehr Hauptstraße · 48 m mehr Anstieg",base.changesFrom(quiet,Profile.EVERYDAY,Profile.RELAXED))
        assertNull(mapOf(Profile.EVERYDAY to base,Profile.SPORT to base.copy(seconds=600)).bestAlternative(Profile.EVERYDAY))
    }

    @Test fun missingElevationIsNeverInterpretedAsFlat() {
        val text=sample(2,1200,500,3100,null).changesFrom(sample(1,1200,500,1500,65),Profile.RELAXED,Profile.EVERYDAY)
        assertFalse(text.contains("Anstieg"))
        assertTrue(text.contains("69 % Radwege"))
    }
    @Test fun changingRiderPowerAloneIsNotAShortcut() {
        val base=sample(1,1800,166,2000,29)
        val similar=sample(2,1380,166,2070,28)
        val sport=sample(3,1380,166,2070,110)
        assertNull(mapOf(Profile.EVERYDAY to base,Profile.SPORT to similar).bestAlternative(Profile.EVERYDAY))
        assertEquals("23 Min. bei 165 W · 81 m mehr Anstieg",sport.changesFrom(base,Profile.SPORT,Profile.EVERYDAY))
    }
}
