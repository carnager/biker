package de.carnager.biker

import androidx.annotation.StringRes
import kotlin.math.roundToInt

internal val bikeCategories = listOf("Trinkwasser","Reparaturstation","Fahrradladen","Fahrradparkplatz")
internal val commonCategories=bikeCategories+listOf("Bushaltestelle","Café","Bäckerei","Supermarkt","Apotheke","Toilette")

internal class PoiGroup(@param:StringRes private val label:Int,val symbol:Symbol,vararg entries:String) {
    val entries=entries.toList()
    val title get()=str(label)
}
internal val poiGroups=listOf(
    PoiGroup(R.string.group_bike,Symbol.Bike,"Trinkwasser","Reparaturstation","Fahrradladen","Fahrradparkplatz","Fahrradverleih"),
    PoiGroup(R.string.group_rest,Symbol.Bed,"Toilette","Unterstand","Campingplatz","Hotel","Hostel"),
    PoiGroup(R.string.group_food,Symbol.Food,"Café","Bäckerei","Restaurant","Schnellrestaurant","Eisdiele","Biergarten","Kneipe","Bar"),
    PoiGroup(R.string.group_shopping,Symbol.Cart,"Supermarkt","Minimarkt","Kiosk","Drogerie","Einkaufszentrum","Bekleidung","Möbelhaus","Geschäft"),
    PoiGroup(R.string.group_health,Symbol.Cross,"Apotheke","Krankenhaus","Arztpraxis","Zahnarzt"),
    PoiGroup(R.string.group_transport,Symbol.Bus,"Bushaltestelle","Busbahnhof","Straßenbahnhaltestelle","U-Bahn-Eingang","Bahnhof",
        "Bahnhalt","Fähre","Flughafen","Parkplatz","Tankstelle","Ladestation"),
    PoiGroup(R.string.group_culture,Symbol.Star,"Sehenswürdigkeit","Aussichtspunkt","Park","Spielplatz","Museum","Zoo","Theater","Kino","Stadion"),
    PoiGroup(R.string.group_service,Symbol.Bank,"Geldautomat","Bank","Postfiliale","Polizei","Rathaus","Bibliothek","Schule","Universität","Kindergarten")
)
private val categorySymbols=poiGroups.flatMap { group -> group.entries.map { it to group.symbol } }.toMap()+mapOf(
    "Trinkwasser" to Symbol.Drop,"Reparaturstation" to Symbol.Wrench,"Fahrradladen" to Symbol.Shop,
    "Fahrradparkplatz" to Symbol.Parking,"Parkplatz" to Symbol.Parking,"Café" to Symbol.Cup,"Bäckerei" to Symbol.Bread,
    "Toilette" to Symbol.Toilet,"Stadtteil" to Symbol.Map,"Ort" to Symbol.Map)
internal fun symbolFor(category:String?)=categorySymbols[category] ?: Symbol.Pin

// Each entry reads "word=class,class" with the map classes from poiCategories.
private fun otherWords()=words(R.array.category_words).associate { entry ->
    normalize(entry.substringBefore('=')) to entry.substringAfter('=').split(',').map { poiCategories.getValue(it) }
}

// Searching for a heading such as "Essen" offers everything below it.
internal fun findCategories(query:String):List<String> {
    fun normalize(text:String)=de.carnager.biker.normalize(text).replace("é","e")
    val key=normalize(query)
    if(key.isEmpty()) return emptyList()
    val meant=if(key.length<2) emptyList() else otherWords().filterKeys { it.startsWith(key) }.values.flatten()
    return (meant+poiGroups.flatMap { group -> if(normalize(group.title).startsWith(key)) group.entries else group.entries.filter { normalize(categoryTitle(it)).contains(key) || normalize(it).contains(key) } }).distinct()
        .sortedBy { !normalize(categoryTitle(it)).startsWith(key) }
}

internal fun Position.directionTo(point: Position): String {
    if (distance(point)<1) return str(R.string.here)
    return compass()[(bearingTo(point)/45).roundToInt()%8]
}

// Clockwise from north.
internal fun compass()=listOf(str(R.string.north),str(R.string.north_east),str(R.string.east),str(R.string.south_east),
    str(R.string.south),str(R.string.south_west),str(R.string.west),str(R.string.north_west))
