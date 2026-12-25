package de.carnager.biker

import kotlin.math.roundToInt

internal val bikeCategories = listOf("Trinkwasser","Reparaturstation","Fahrradladen","Fahrradparkplatz")
internal val commonCategories=bikeCategories+listOf("Bushaltestelle","Café","Bäckerei","Supermarkt","Apotheke","Toilette")
internal val allCategories=commonCategories+(poiCategories.values.distinct()-commonCategories.toSet()).sorted()

internal class PoiGroup(val title:String,val symbol:Symbol,vararg entries:String) { val entries=entries.toList() }
internal val poiGroups=listOf(
    PoiGroup("Rund ums Rad",Symbol.Bike,"Trinkwasser","Reparaturstation","Fahrradladen","Fahrradparkplatz","Fahrradverleih"),
    PoiGroup("Pause und Übernachten",Symbol.Bed,"Toilette","Unterstand","Campingplatz","Hotel","Hostel"),
    PoiGroup("Essen und Trinken",Symbol.Food,"Café","Bäckerei","Restaurant","Schnellrestaurant","Eisdiele","Biergarten","Kneipe","Bar"),
    PoiGroup("Einkaufen",Symbol.Cart,"Supermarkt","Minimarkt","Kiosk","Drogerie","Einkaufszentrum","Bekleidung","Möbelhaus","Geschäft"),
    PoiGroup("Gesundheit",Symbol.Cross,"Apotheke","Krankenhaus","Arztpraxis","Zahnarzt"),
    PoiGroup("Bus, Bahn und Auto",Symbol.Bus,"Bushaltestelle","Busbahnhof","Straßenbahnhaltestelle","U-Bahn-Eingang","Bahnhof",
        "Bahnhalt","Fähre","Flughafen","Parkplatz","Tankstelle","Ladestation"),
    PoiGroup("Ausflug und Kultur",Symbol.Star,"Sehenswürdigkeit","Aussichtspunkt","Park","Spielplatz","Museum","Zoo","Theater","Kino","Stadion"),
    PoiGroup("Service und Bildung",Symbol.Bank,"Geldautomat","Bank","Postfiliale","Polizei","Rathaus","Bibliothek","Schule","Universität","Kindergarten")
)
private val categorySymbols=poiGroups.flatMap { group -> group.entries.map { it to group.symbol } }.toMap()+mapOf(
    "Trinkwasser" to Symbol.Drop,"Reparaturstation" to Symbol.Wrench,"Fahrradladen" to Symbol.Shop,
    "Fahrradparkplatz" to Symbol.Parking,"Parkplatz" to Symbol.Parking,"Café" to Symbol.Cup,"Bäckerei" to Symbol.Bread,
    "Toilette" to Symbol.Toilet,"Stadtteil" to Symbol.Map,"Ort" to Symbol.Map)
internal fun symbolFor(category:String?)=categorySymbols[category] ?: Symbol.Pin

private val otherWords=mapOf("wc" to listOf("Toilette"),"klo" to listOf("Toilette"),"werkstatt" to listOf("Fahrradladen","Reparaturstation"),
    "luftpumpe" to listOf("Reparaturstation"),"brunnen" to listOf("Trinkwasser"),"schutzhuette" to listOf("Unterstand"),
    "imbiss" to listOf("Schnellrestaurant"),"zelten" to listOf("Campingplatz"),"uebernachten" to listOf("Hotel","Hostel","Campingplatz"),
    "bus" to listOf("Bushaltestelle"),"zug" to listOf("Bahnhof"),"eis" to listOf("Eisdiele"),"geld" to listOf("Geldautomat","Bank"))

// Searching for a heading such as "Essen" offers everything below it.
internal fun findCategories(query:String):List<String> {
    fun normalize(text:String)=de.carnager.biker.normalize(text).replace("é","e")
    val key=normalize(query)
    if(key.isEmpty()) return emptyList()
    val meant=if(key.length<2) emptyList() else otherWords.filterKeys { it.startsWith(key) }.values.flatten()
    return (meant+poiGroups.flatMap { group -> if(normalize(group.title).startsWith(key)) group.entries else group.entries.filter { normalize(it).contains(key) } }).distinct()
        .sortedBy { !normalize(it).startsWith(key) }
}

internal fun Position.directionTo(point: Position): String {
    if (distance(point)<1) return "Hier"
    val directions=listOf("Nord","Nordost","Ost","Südost","Süd","Südwest","West","Nordwest")
    return directions[(bearingTo(point)/45).roundToInt()%8]
}
