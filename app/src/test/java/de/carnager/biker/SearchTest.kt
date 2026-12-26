package de.carnager.biker

import java.io.File
import org.junit.Assert.*
import org.junit.Test

class SearchTest : GermanTest() {
    private val home=Position(7.14816,51.25627)
    private val tile=Tile.at(home)
    private fun withIndex(check:(Addresses)->Unit) {
        val dir=java.nio.file.Files.createTempDirectory("search").toFile()
        try {
            fun row(street:String,number:String,m:Int)="$street\t$number\t${7148160+m*14}\t51256270"
            File(dir,"${tile.id}.search-v3").writeText(listOf(row("Lindenstraße","",0),row("Lindenstraße","3",10),
                row("Lindenstraße","5a",20),row("Lindenstraße","48",200),row("Schöne Gasse","",300)).joinToString("\n")+"\n"+
                poiRow("Barmenia Versicherung","POI",home)+"\n"+poiRow("Barmen","Stadtteil",home)+"\n"+
                poiRow("Hauptbahnhof","Bahnhof",home)+"\n")
            val towns=Towns(File("generated/assets/cities.tsv").inputStream())
            check(Addresses(null,maps=MapIndexes(dir,towns,setOf(tile))))
        } finally { dir.deleteRecursively() }
    }

    @Test fun postcodeAndTownDoNotHideTheStreet() = withIndex { index ->
        for(query in listOf("Lindenstraße 3","Lindenstr. 3 Wuppertal","Lindenstraße 3, 42275 Wuppertal",
            "Lindenstraße 3, 42275 Wuppertal-Barmen","42275 Wuppertal Lindenstraße 3, Deutschland")) {
            val hit=index.search(query,home).first { it.category==null }
            assertEquals(query,"Lindenstraße 3",hit.label)
        }
        assertEquals("Lindenstraße 5a",index.search("Lindenstr 5 a, 42275 Wuppertal").first().label)
        assertTrue(index.search("Lindenstraße 3 Berlin").none { it.category==null && it.number=="3" && "Berlin" in it.city })
    }

    @Test fun missingNumberOffersTheNearestOneAndSaysSo() = withIndex { index ->
        val hit=index.search("Lindenstraße 50 Wuppertal").first()
        assertEquals("Lindenstraße 48",hit.label)
        assertTrue("Nr. 50 nicht" in hit.detail)
        val street=index.search("Lindenstraße 900").first()
        assertEquals("Lindenstraße",street.label)
        assertTrue("Nr. 900 nicht" in street.detail)
    }

    @Test fun typosQuartersAndStations() = withIndex { index ->
        assertEquals("Lindenstraße 3",index.search("Lindnstrase 3").first().label)
        assertEquals("Barmen",index.search("Barmen").first().label)
        assertEquals("Hauptbahnhof",index.search("Wuppertal Hbf").first().label)
        assertTrue(index.search("Xylophonallee 3").isEmpty())
    }

    @Test fun housesOnCornersAreFoundOnBothStreets() {
        val dir=java.nio.file.Files.createTempDirectory("corner").toFile()
        try {
            fun row(street:String,number:String,m:Int)="$street\t$number\t${7148160+m*14}\t51256270"
            File(dir,"${tile.id}.search-v3").writeText(listOf(row("Talweg","",0),row("Talweg","1",10),row("Talweg","~7",60),
                row("Talweg","~1",300),row("Talweg","70",90),row("Bergweg","",50),row("Bergweg","7",60)).joinToString("\n")+"\n")
            val index=Addresses(null,maps=MapIndexes(dir,Towns(File("generated/assets/cities.tsv").inputStream()),setOf(tile)))
            assertEquals(listOf("Talweg 7","Talweg 70"),index.search("Talweg 7",home).map { it.label })
            assertEquals("Bergweg 7",index.search("Bergweg 7",home).single().label)
            // A house that belongs to the street wins over one that is only nearby.
            assertEquals(7.1483,index.search("Talweg 1",home).single().position.lon,1e-6)
            assertEquals("Talweg 7",index.search("Tahlweg 7",home).first().label)
        } finally { dir.deleteRecursively() }
    }

    @Test fun manyInstalledTilesStayInMemory() {
        val dir=java.nio.file.Files.createTempDirectory("many").toFile()
        try {
            val tiles=(0 until 30).map { Tile(tile.x+it%6,tile.y+it/6) }.toSet()
            for(t in tiles) { File(dir,"${t.id}.search-v3").writeText("Weg ${t.id}\t\t7148160\t51256270\n"); File(dir,"${t.id}.points").writeText("") }
            val maps=MapIndexes(dir,null,tiles)
            val before=tiles.map { maps.street(it) }
            assertTrue(tiles.zip(before).all { (t,index) -> maps.street(t)===index })
        } finally { dir.deleteRecursively() }
    }

    @Test fun normalizedNames() {
        assertEquals("friedrich ebert str 12a",normalize(" Friedrich-Ebert-Straße  12a "))
        assertEquals("koenigsstr",normalize("Königsstrase"))
        assertEquals("wuppertal hauptbahnhof",normalize("Wuppertal Hbf."))
        assertEquals("",normalize(" - "))
    }

    @Test fun boundedEditDistance() {
        assertEquals(0,editDistance("abc","abc",1))
        assertEquals(1,editDistance("abc","abd",2))
        assertEquals(2,editDistance("lindnstr","lindenstra",2))
        assertTrue(editDistance("abc","xyz",1)>1)
        assertTrue(editDistance("a","abcdef",2)>2)
    }
}
