package de.carnager.biker

import org.junit.Assert.*
import org.junit.Test

class LibraryTest : GermanTest() {
    private val a = Place(Position(7.145, 51.259), "Büro")
    private val b = Place(Position(7.060697, 51.227742), "Vohwinkel")

    @Test fun recentTargetsAreUniqueAndNewestFirst() {
        val renamed = a.copy(name = "Arbeit")
        assertEquals(listOf(renamed, b), listOf(b, a).withRecent(renamed))
        val many = (1..45).fold(emptyList<Place>()) { list, i ->
            list.withRecent(Place(Position(7.11+i*0.001, 51.27), "Haus $i"))
        }
        assertEquals(30, many.size)
        assertEquals("Haus 45", many.first().name)
        assertEquals("Haus 16", many.last().name)
    }

    @Test fun savedRouteIsDirectionalAndIncludesProfile() {
        val journey = Journey(a, b, Profile.DIRECT)
        assertTrue(journey.sameAs(journey.copy(start = a.copy(name = "Arbeit"))))
        assertFalse(journey.sameAs(Journey(b, a, Profile.DIRECT)))
        assertFalse(journey.sameAs(journey.copy(profile = Profile.EVERYDAY)))
    }

    @Test fun legacyDownloadsStillNeedRealRoutingData() {
        val old=Coverage(legacy=true)
        assertFalse(old.missing(b.position)!!.needsMap)
        assertTrue(old.missing(b.position)!!.needsRoads)
        assertNull(old.copy(roads=setOf(Square.at(a.position))).missing(a.position))
        assertTrue(old.missing(Position(6.99,51.25))!!.needsMap)
    }
}
