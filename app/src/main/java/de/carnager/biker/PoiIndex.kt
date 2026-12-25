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

// The German names above are stored in every search index on the phone, so they
// stay the key of a category. The rider reads categoryTitle.
private val categoryTexts=mapOf(
    "Bushaltestelle" to R.string.poi_bus_stop,"Busbahnhof" to R.string.poi_bus_station,"Bahnhof" to R.string.poi_station,
    "Bahnhalt" to R.string.poi_halt,"Straßenbahnhaltestelle" to R.string.poi_tram_stop,"U-Bahn-Eingang" to R.string.poi_subway_entrance,
    "Fähre" to R.string.poi_ferry,"Flughafen" to R.string.poi_airport,"Fahrradladen" to R.string.poi_bike_shop,
    "Fahrradparkplatz" to R.string.poi_bike_parking,"Reparaturstation" to R.string.poi_repair_station,"Fahrradverleih" to R.string.poi_bike_rental,
    "Trinkwasser" to R.string.poi_drinking_water,"Toilette" to R.string.poi_toilets,"Unterstand" to R.string.poi_shelter,
    "Geschäft" to R.string.poi_shop,"Supermarkt" to R.string.poi_supermarket,"Minimarkt" to R.string.poi_convenience,
    "Einkaufszentrum" to R.string.poi_mall,"Möbelhaus" to R.string.poi_furniture,"Bäckerei" to R.string.poi_bakery,
    "Kiosk" to R.string.poi_kiosk,"Drogerie" to R.string.poi_chemist,"Bekleidung" to R.string.poi_clothes,"Café" to R.string.poi_cafe,
    "Restaurant" to R.string.poi_restaurant,"Schnellrestaurant" to R.string.poi_fast_food,"Eisdiele" to R.string.poi_ice_cream,
    "Bar" to R.string.poi_bar,"Kneipe" to R.string.poi_pub,"Biergarten" to R.string.poi_biergarten,"Apotheke" to R.string.poi_pharmacy,
    "Krankenhaus" to R.string.poi_hospital,"Arztpraxis" to R.string.poi_doctors,"Zahnarzt" to R.string.poi_dentist,
    "Bank" to R.string.poi_bank,"Geldautomat" to R.string.poi_atm,"Postfiliale" to R.string.poi_post_office,"Polizei" to R.string.poi_police,
    "Rathaus" to R.string.poi_townhall,"Tankstelle" to R.string.poi_fuel,"Ladestation" to R.string.poi_charging_station,
    "Parkplatz" to R.string.poi_parking,"Schule" to R.string.poi_school,"Universität" to R.string.poi_university,
    "Kindergarten" to R.string.poi_kindergarten,"Bibliothek" to R.string.poi_library,"Museum" to R.string.poi_museum,
    "Kino" to R.string.poi_cinema,"Theater" to R.string.poi_theatre,"Hotel" to R.string.poi_hotel,"Hostel" to R.string.poi_hostel,
    "Campingplatz" to R.string.poi_camp_site,"Sehenswürdigkeit" to R.string.poi_attraction,"Aussichtspunkt" to R.string.poi_viewpoint,
    "Spielplatz" to R.string.poi_playground,"Park" to R.string.poi_park,"Stadion" to R.string.poi_stadium,"Zoo" to R.string.poi_zoo,
    "Stadtteil" to R.string.poi_district,"Ort" to R.string.poi_town)
internal fun categoryTitle(category:String)=categoryTexts[category]?.let { str(it) } ?: category

// The index labels unnamed places "Trinkwasser · nahe Parkweg".
internal fun poiName(name:String,category:String):String {
    if(name==category) return categoryTitle(category)
    if(!name.startsWith("$category · ")) return name
    val rest=name.substring(category.length+3)
    return categoryTitle(category)+" · "+if(rest.startsWith("nahe ")) str(R.string.near_street,rest.substring(5)) else rest
}

// Search words in the language of the app. German always works as well.
@Volatile private var shownKeys:Pair<String,Map<String,String>>?=null
private fun shownKeys():Map<String,String> {
    val tag=Lang.tag
    shownKeys?.let { if(it.first==tag) return it.second }
    return categoryKeys.keys.associateWith { poiKey(normalize(categoryTitle(it))) }.also { shownKeys=tag to it }
}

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
        val shown=shownKeys()
        for (entry in entries) {
            if(category!=null && entry.address.category!=category) continue
            val rank = when {
                text.isEmpty() -> 0
                entry.category == key || shown[entry.address.category] == key -> 0
                entry.key == full || entry.key == key -> when(entry.address.category) {
                    "Ladestation", "Parkplatz", "Fahrradparkplatz", "Geldautomat" -> 1
                    else -> 0
                }
                entry.key.startsWith(key) -> 2
                entry.key.contains(key) || entry.key.contains(full) -> 4
                words.all { entry.key.contains(it) || entry.category.contains(it) || shown[entry.address.category]?.contains(it)==true } -> 6
                else -> continue
            }
            matches.add((if(entry.address.isSettlement && rank<=2) rank-3 else rank) to entry.address)
        }
    }
}
