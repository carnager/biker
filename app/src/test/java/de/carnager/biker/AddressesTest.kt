package de.carnager.biker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class AddressesTest : RoutingFixture() {
    private val data = File("generated/assets")
    private val addresses = Addresses(File(data, "addresses.tsv").inputStream())

    @Test fun germanSpellingAndNumber() {
        for (input in listOf("Mirker Straße 10", "mirkerstr.10", "Mirker Strasse 10, 42105 Wuppertal")) {
            assertEquals("Mirker Straße 10", addresses.search(input).first().label)
        }
        assertEquals("Müllerstraße 1", addresses.search("muellerstr 1").first().label)
        assertTrue(addresses.search("Mirker Straße 10 99999").isEmpty())
        assertTrue(addresses.search("Mirker Straße 99999a").isEmpty())
    }

    @Test fun streetAndPartialNames() {
        assertEquals("Mirker Straße", addresses.search("Mirker Straße").first().label)
        assertTrue(addresses.search("Mirke").any { it.street == "Mirker Straße" })
        assertTrue(addresses.search("unbekannterweg").isEmpty())
    }

    @Test fun routeBetweenAddresses() {
        val a = addresses.search("Mirker Str 10").first()
        val b = addresses.search("Johannes Rau Platz 1").first()
        assertEquals("Johannes-Rau-Platz 1", b.label)
        assertTrue(Router.plan(data, a.position, b.position).meters in 3000..7000)
    }
}
