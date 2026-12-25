package de.carnager.biker

import org.junit.Assert.*
import org.junit.Test

class PlatformTest : GermanTest() {
    @Test fun missingSquareBesideTheRouteIsReported() {
        // Dormagen to Cologne: the short way crosses 6° E / 50° N.
        val a=Position(6.84,51.093)
        val b=Position(7.003,50.94)
        val partial=Coverage(roads=setOf(Square(6,51),Square(7,50),Square(7,51)))
        val gap=partial.hiddenGaps(listOf(a,b),29428).single()
        assertEquals(Square(6,50),gap.square)
        assertTrue(gap.needsRoads && !gap.needsMap)
        assertTrue(partial.copy(roads=partial.roads+Square(6,50)).hiddenGaps(listOf(a,b),23921).isEmpty())
        assertTrue(Coverage(roads=setOf(Square(7,51))).hiddenGaps(listOf(Position(7.12,51.26),Position(7.2,51.27)),6000).isEmpty())
    }

    @Test fun geoLinks() {
        fun point(uri:String)=(parseGeo(uri) as Incoming.Point).place
        assertEquals(Position(7.15,51.25),point("geo:51.25,7.15").position)
        assertEquals(Position(7.15,51.25),point("geo:51.25,7.15;u=35?z=12").position)
        assertEquals("Café Müller",point("geo:0,0?q=51.25,7.15(Caf%C3%A9+M%C3%BCller)").name)
        assertEquals(Incoming.Search("Mirker Straße 10, 42105 Wuppertal"),
            parseGeo("geo:0,0?q=Mirker%20Stra%C3%9Fe%2010%2C%2042105%20Wuppertal"))
        assertNull(parseGeo("geo:0,0"))
        assertNull(parseGeo("geo:abc"))
        assertNull(coordinatePlace("99.0,7.0"))
    }

    @Test fun downloadEstimateIsRealistic() {
        val plan=Coverage().catalogPlan(Place(Position(7.14816,51.25627),"Wuppertal").surroundings()).map { it.second }
        assertTrue(plan.typicalMegabytes() in 82..160)
    }
}

class CategoryTest : GermanTest() {
    @org.junit.Test fun everyCategoryHasExactlyOneGroup() {
        val grouped=poiGroups.flatMap { it.entries }
        org.junit.Assert.assertEquals(grouped.size,grouped.toSet().size)
        org.junit.Assert.assertEquals((commonCategories+poiCategories.values).toSet(),grouped.toSet())
    }
    @org.junit.Test fun categoriesAreFoundByNameAndGroup() {
        org.junit.Assert.assertEquals(listOf("Bahnhof","Bahnhalt"),findCategories("bahn").take(2).sortedDescending())
        org.junit.Assert.assertTrue("Restaurant" in findCategories("essen"))
        org.junit.Assert.assertEquals("Café",findCategories("cafe").first())
        org.junit.Assert.assertEquals(setOf("Fahrradladen","Reparaturstation"),findCategories("Werkstatt").toSet())
        org.junit.Assert.assertEquals(listOf("Trinkwasser"),findCategories("wasser"))
        org.junit.Assert.assertEquals("Toilette",findCategories("WC").first())
        org.junit.Assert.assertTrue("Unterstand" in findCategories("Schutzhütte"))
        org.junit.Assert.assertTrue(findCategories("xyz").isEmpty())
    }
    @org.junit.Test fun flagsComeFromCountryCodes() = org.junit.Assert.assertEquals("🇩🇪",flag("de"))
}
