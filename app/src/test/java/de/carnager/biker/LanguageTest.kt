package de.carnager.biker

import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.w3c.dom.Element

// The real resource files, read without Android.
internal class FileTexts(folder:String):Texts {
    private val root=DocumentBuilderFactory.newInstance().newDocumentBuilder()
        .parse(File("src/main/res/$folder/strings.xml")).documentElement
    private fun Element.all(tag:String)=getElementsByTagName(tag).let { list -> List(list.length) { list.item(it) as Element } }
    private fun Element.plain():String {
        val raw=textContent
        val text=if(raw.startsWith('"') && raw.endsWith('"')) raw.substring(1,raw.length-1) else raw
        return Regex("""\\\\(.)""").replace(text) { if(it.groupValues[1]=="n") "\n" else Regex.escapeReplacement(it.groupValues[1]).replace("\\\\","\\") }
    }
    val texts=root.all("string").associate { it.getAttribute("name") to it.plain() }
    val amounts=root.all("plurals").associate { p -> p.getAttribute("name") to p.all("item").associate { it.getAttribute("quantity") to it.plain() } }
    val lists=root.all("string-array").associate { a -> a.getAttribute("name") to a.all("item").map { it.plain() } }
    private fun names(type:Class<*>)=type.fields.associate { it.getInt(null) to it.name }
    private val strings=names(R.string::class.java)
    private val plurals=names(R.plurals::class.java)
    private val arrays=names(R.array::class.java)
    override fun text(id:Int)=texts.getValue(strings.getValue(id))
    override fun amount(id:Int,n:Int)=amounts.getValue(plurals.getValue(id)).let { it[if(n==1) "one" else "other"] ?: it.getValue("other") }
    override fun list(id:Int)=lists.getValue(arrays.getValue(id))
}

private val german by lazy { FileTexts("values-de") }
private val english by lazy { FileTexts("values") }

abstract class GermanTest {
    @Before fun speakGerman() = Lang.use(german,Locale.GERMANY)
}

class LanguageTest : GermanTest() {
    private fun speakEnglish(region:Locale=Locale.UK) = Lang.use(english,region)
    private val all=File("src/main/res").list()!!.filter { it.matches(Regex("values-[a-z]{2}")) }.associateWith(::FileTexts)
    private fun marks(text:String)=Regex("""%(\d+)\$""").findAll(text).map { it.groupValues[1].toInt() }.toSet()

    @Test fun everyLanguageIsComplete() {
        assertTrue("values-de" in all)
        for((folder,other) in all) {
            assertEquals(folder,english.texts.keys,other.texts.keys)
            assertEquals(folder,english.amounts.keys,other.amounts.keys)
            assertEquals(folder,english.lists.keys,other.lists.keys)
            assertEquals(folder.removePrefix("values-"),other.texts["language"])
            for((key,text) in other.texts) {
                assertTrue("$folder $key is empty",text.isNotBlank())
                // This one may use the instruction as a new sentence or within one.
                if(key!="turn_in") assertEquals("$folder $key",marks(english.texts.getValue(key)),marks(text))
            }
            for((key,forms) in other.amounts) for(text in forms.values)
                assertEquals("$folder $key",marks(english.amounts.getValue(key).getValue("other")),marks(text))
        }
    }

    // A stray percent sign or a wrong placeholder crashes only when the text is shown.
    @Test fun everyPatternCanBeFilled() {
        for(texts in all.values+english) {
            val patterns=texts.texts.values+texts.amounts.values.flatMap { it.values }
            for(text in patterns.filter { marks(it).isNotEmpty() }) {
                assertTrue(text,marks(text).max()<=3)
                val filled=String.format(Locale.ROOT,text,"a","b","c")
                assertFalse(filled,Regex("%[^ .]|%\\d").containsMatchIn(filled.replace("%,","").replace("%.","")))
            }
        }
    }

    @Test fun categoryWordsKnowTheirClasses() {
        for(texts in all.values+english) for(entry in texts.lists.getValue("category_words"))
            for(type in entry.substringAfter('=').split(',')) assertTrue(entry,type in poiCategories)
    }

    @Test fun everyCategoryHasATitle() {
        speakEnglish()
        val names=poiCategories.values+placeCategories.values
        val same=setOf("Kiosk","Café","Restaurant","Bar","Bank","Museum","Hotel","Hostel","Park","Zoo")
        for(name in names.toSet()-same) assertNotEquals(name,categoryTitle(name))
    }

    @Test fun ridesSpeakEnglish() {
        speakEnglish()
        val at=Position(7.15,51.25)
        fun north(m:Int)=at.copy(lat=at.lat+m/111250.0)
        val route=Route(listOf(at,north(400),north(430),north(900)),900,200,listOf(Turn(1,"←","@left"),Turn(2,"→","@roundabout:2")))
        val nav=Navigator(route).apply { names=mapOf(1 to "Mill Lane") }
        val cues=(0..900 step 5).mapNotNull { nav.update(Fix(north(it),4.0,it*200L,0.0,5.0)).announcement }.distinct()
        assertEquals(listOf("In 70 metres, turn left onto Mill Lane",
            "Turn left onto Mill Lane, then at the roundabout, take the second exit",
            "At the roundabout, take the second exit","In 70 metres, destination","You have arrived"),cues)
        assertEquals("one kilometre",spokenDistance(1000))
        assertEquals("1.5 kilometres",spokenDistance(1500))
        assertEquals("2 kilometres",spokenDistance(2040))
        assertEquals("1.2 km",routeLength(1234))
        assertEquals("2 h 5 min",durationText(125))
    }

    // Saved rides from before 2.2 contain German sentences instead of keys.
    @Test fun turnsFollowTheLanguage() {
        val turn=Turn(1,"⟳","@roundabout:12")
        assertEquals("Im Kreisverkehr die 12. Ausfahrt nehmen",turn.text)
        assertEquals("Links abbiegen",Turn(1,"←","Links abbiegen").text)
        speakEnglish()
        assertEquals("At the roundabout, take exit 12",turn.text)
        assertEquals("Turn right",Turn(1,"→","@right").text)
    }

    @Test fun storedNamesAreTranslatedOnlyOnScreen() {
        speakEnglish()
        val here=Position(7.15,51.25)
        assertEquals("My location",Place(here,"Mein Standort").title)
        assertEquals("Point on the map → Office",Journey(Place(here,"Kartenpunkt"),Place(here,"Office"),Profile.EVERYDAY).label)
        val water=Address("Trinkwasser · nahe Parkweg","","","",here,category="Trinkwasser")
        assertEquals("Drinking water · near Parkweg",water.label)
        assertEquals("Drinking water",water.detail)
        assertEquals("Drinking water · near Parkweg",water.asPlace().name)
        assertEquals("0 m · Here",water.poiDetail(here))
    }

    @Test fun categoriesAreFoundInBothLanguages() {
        val index=PoiIndex(emptySet()).apply {
            add(poiRow("Trinkwasser · nahe Parkweg","Trinkwasser",Position(7.15,51.25)))
            add(poiRow("Miller","Bäckerei",Position(7.151,51.25)))
        }
        fun hits(text:String)=mutableListOf<Pair<Int,Address>>().also { index.find(normalize(text),it) }.map { it.second.category }
        assertEquals(emptyList<String>(),hits("drinking water"))
        speakEnglish()
        assertEquals(listOf("Trinkwasser"),hits("drinking water"))
        assertEquals(listOf("Trinkwasser"),hits("Trinkwasser"))
        assertEquals(listOf("Bäckerei"),hits("bakery"))
        assertEquals("Toilette",findCategories("restroom").first())
        assertEquals("Toilette",findCategories("WC").first())
        assertEquals("Fahrradladen",findCategories("bike shop").single())
        assertTrue("Restaurant" in findCategories("food"))
        assertTrue("Bäckerei" in findCategories("Bäckerei"))
    }

    @Test fun townsHaveTheirNameInTheLanguage() {
        speakEnglish()
        val towns=Towns(File("generated/assets/cities.tsv").inputStream())
        assertEquals("Munich",towns.search("Munich").first().name)
        assertEquals("Munich",towns.search("München").first().name)
        assertEquals("Vienna",towns.search("Wien").first().name)
        // An address search may name the town either way.
        assertTrue(towns.localities(Tile.at(Position(11.575,48.137))).containsAll(listOf("munich",normalize("München"))))
        assertEquals("Austria",countryName("AT"))
        assertEquals("Österreich",Lang.use(german,Locale.GERMANY).let { countryName("AT") })
    }

    @Test fun formatsFollowTheRegionOnlyInItsLanguage() {
        Lang.use(german,Locale.forLanguageTag("de-CH"))
        assertEquals("de-CH",Lang.locale.toLanguageTag())
        // A French phone shows English texts, so its numbers have to be English as well.
        Lang.use(english,Locale.FRANCE)
        assertEquals("1.5",decimal(1.5))
        speakGerman()
        assertEquals("1,5",decimal(1.5))
        assertEquals("Deutsch",Lang.nameOf("de"))
    }

    @Test fun mapAsksForNamesInTheLanguage() {
        val style=File("src/main/assets/map.json").readText()
        assertEquals(style,mapLanguage(style,"de"))
        assertEquals(3,Regex(""""name:de"""").findAll(style).count())
        val other=mapLanguage(style,"en")
        assertFalse("name:de" in other)
        assertEquals(3,Regex(""""name:en"""").findAll(other).count())
        assertTrue("""["get","name:fr"],["get","name:en"]""" in mapLanguage(style,"fr"))
    }

    // Nobody should have to search the sources for a forgotten German sentence.
    @Test fun sourcesContainNoVisibleGerman() {
        val keys=setOf("PoiIndex.kt","Amenities.kt","TileAddresses.kt","Language.kt")
        val german=Regex(""""[^"\n]*(?:[äöüß]|\b(?:und|nicht|wird|keine?|Karte|Ziel|Strecke|Fahrt|Abbrechen|laden)\b)[^"\n]*"""")
        val found=File("src/main/java").walk().filter { it.extension=="kt" && it.name !in keys }.flatMap { file ->
            file.readLines().filter { "Log." !in it && !it.trim().startsWith("//") && "\"Biker\"" !in it }
                .flatMap { line -> german.findAll(line).filter { it.value.length>4 }.map { "${file.name}: ${it.value}" } }
        }.toList()
        assertEquals(emptyList<String>(),found)
    }
}
