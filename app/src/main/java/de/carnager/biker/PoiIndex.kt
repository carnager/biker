package de.carnager.biker

internal val poiCategories = mapOf(
    "bus_stop" to "Bushaltestelle", "bus" to "Bushaltestelle", "bus_station" to "Busbahnhof",
    "station" to "Bahnhof", "railway" to "Bahnhof", "halt" to "Bahnhalt",
    "tram_stop" to "Straßenbahnhaltestelle", "subway_entrance" to "U-Bahn-Eingang",
    "ferry_terminal" to "Fähre", "airport" to "Flughafen",
    "bicycle" to "Fahrradladen", "bicycle_parking" to "Fahrradparkplatz",
    "bicycle_repair_station" to "Reparaturstation", "bicycle_rental" to "Fahrradverleih",
    "drinking_water" to "Trinkwasser", "toilets" to "Toilette", "shelter" to "Unterstand",
    "shop" to "Geschäft", "supermarket" to "Supermarkt", "convenience" to "Minimarkt",
    "mall" to "Einkaufszentrum", "furniture" to "Möbelhaus", "bakery" to "Bäckerei",
    "kiosk" to "Kiosk", "chemist" to "Drogerie", "clothes" to "Bekleidung",
    "cafe" to "Café", "restaurant" to "Restaurant", "fast_food" to "Schnellrestaurant",
    "ice_cream" to "Eisdiele", "bar" to "Bar", "pub" to "Kneipe", "biergarten" to "Biergarten",
    "pharmacy" to "Apotheke", "hospital" to "Krankenhaus", "doctors" to "Arztpraxis",
    "dentist" to "Zahnarzt", "bank" to "Bank", "atm" to "Geldautomat",
    "post_office" to "Postfiliale", "police" to "Polizei", "townhall" to "Rathaus",
    "fuel" to "Tankstelle", "charging_station" to "Ladestation", "parking" to "Parkplatz",
    "school" to "Schule", "university" to "Universität", "kindergarten" to "Kindergarten",
    "library" to "Bibliothek", "museum" to "Museum", "cinema" to "Kino", "theatre" to "Theater",
    "hotel" to "Hotel", "hostel" to "Hostel", "camp_site" to "Campingplatz",
    "attraction" to "Sehenswürdigkeit", "viewpoint" to "Aussichtspunkt",
    "playground" to "Spielplatz", "park" to "Park", "stadium" to "Stadion", "zoo" to "Zoo"
)

// Named settlements from the map. They outrank shops that merely contain the name.
internal val placeCategories=mapOf("suburb" to "Stadtteil","quarter" to "Stadtteil","neighbourhood" to "Stadtteil",
    "village" to "Ort","hamlet" to "Ort","isolated_dwelling" to "Ort","town" to "Ort")
internal val Address.isSettlement get()=category=="Stadtteil" || category=="Ort"

private fun poiKey(text: String) = text.replace('é','e').replace(" ","")
private val categoryKeys = poiCategories.values.distinct().associateWith { normalize(it).let(::poiKey) }

// A map square often contains several municipalities. City words narrow the search
// geographically without assuming that the tile label is a postal address.
internal class PoiIndex(private val localities: Set<String>) {
    private class Entry(val key: String, val category: String, val address: Address)
    private val entries = mutableListOf<Entry>()
    fun quarter(p:Position):String? = entries.filter { it.address.category=="Stadtteil" }
        .minByOrNull { it.address.position.distance(p) }?.address?.takeIf { it.position.distance(p)<2500 }?.street

    fun add(row: String) {
        val (_,name,category,x,y) = row.split('\t')
        val p = Position(x.toInt()/1e6,y.toInt()/1e6)
        val key = if (name.startsWith("$category · ")) category else name
        entries.add(Entry(poiKey(normalize(key)), categoryKeys[category].orEmpty(),
            Address(name,"","","",p,category=category)))
    }

    fun find(text: String, matches: MutableList<Pair<Int,Address>>, category:String?=null) {
        if (entries.isEmpty()) return
        val city = localities.filter { text.startsWith("$it ") || text.endsWith(" $it") }.maxByOrNull { it.length }
        val term = if (city == null) text else text.removePrefix("$city ").removeSuffix(" $city").ifBlank { text }
        val key = poiKey(term)
        if (key.length < 2 && text.isNotEmpty()) return
        val words = term.split(' ').map(::poiKey)
        val full = poiKey(text)
        for (entry in entries) {
            if(category!=null && entry.address.category!=category) continue
            val rank = when {
                text.isEmpty() -> 0
                entry.category == key -> 0
                entry.key == full || entry.key == key -> when(entry.address.category) {
                    "Ladestation", "Parkplatz", "Fahrradparkplatz", "Geldautomat" -> 1
                    else -> 0
                }
                entry.key.startsWith(key) -> 2
                entry.key.contains(key) || entry.key.contains(full) -> 4
                words.all { entry.key.contains(it) || entry.category.contains(it) } -> 6
                else -> continue
            }
            matches.add((if(entry.address.isSettlement && rank<=2) rank-3 else rank) to entry.address)
        }
    }
}
