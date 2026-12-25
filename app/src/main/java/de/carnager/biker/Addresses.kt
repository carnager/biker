package de.carnager.biker

import java.io.InputStream

data class Address(
    val street: String, val number: String, val postcode: String, val city: String,
    val position: Position, val approximate: Boolean = false, val category: String? = null, val note: String? = null
) {
    val label get() = if (category!=null) poiName(street,category) else if (number.isEmpty()) street else "$street $number"
    val detail get() = category?.let(::categoryTitle) ?: if (note != null) "$city · $note" else if (approximate)
        "$city · " + if (number.isEmpty()) str(R.string.street) else str(R.string.street_estimated)
        else if (number.isEmpty()) if(city.isBlank()) str(R.string.street) else "$city · ${str(R.string.street)}"
        else "$postcode $city".trim().ifEmpty { str(R.string.map_section) }
}

private val separator = Regex("[^\\p{L}0-9]+")
private val streetWord = Regex("strass?e")
private val stationWords = listOf(Regex("\\bhbf\\b") to "hauptbahnhof", Regex("\\bbf\\b") to "bahnhof")
internal fun normalize(input: String): String {
    val text = input.lowercase().replace("ß", "ss")
        .replace("ü", "ue").replace("ö", "oe").replace("ä", "ae")
        .replace(streetWord, "str").replace(separator, " ").trim()
    return if ("bf" in text) stationWords.fold(text) { value,(short,long) -> value.replace(short,long) } else text
}

// Bounded Levenshtein distance. Only used after an exact search found nothing.
internal fun editDistance(a: String, b: String, limit: Int): Int {
    if (kotlin.math.abs(a.length-b.length) > limit) return limit+1
    var previous = IntArray(b.length+1) { it }
    for (i in a.indices) {
        val row = IntArray(b.length+1)
        row[0] = i+1
        for (j in b.indices)
            row[j+1] = minOf(previous[j+1]+1, row[j]+1, previous[j] + if (a[i]==b[j]) 0 else 1)
        if (row.min() > limit) return limit+1
        previous = row
    }
    return previous[b.length]
}

class Addresses internal constructor(input: InputStream?, private val extra: List<StreetIndex> = emptyList(),
                                     internal val maps:MapIndexes?=null) {
    private val byStreet = input?.bufferedReader()?.useLines { lines ->
        lines.map { line ->
            val f = line.split('\t')
            Address(f[0], f[1], f[2], f[3], Position(f[4].toDouble(), f[5].toDouble()))
        }.groupBy { normalize(it.street).replace(" ", "") }
    }.orEmpty()

    fun search(query: String, near: Position? = null, category:String?=null, checkActive:()->Unit={}): List<Address> {
        val original = normalize(query).removeSuffix(" deutschland").removeSuffix(" germany")
        var text = original
        val town = cities.firstOrNull { text.endsWith(" $it") || text.startsWith("$it ") }
        if (town != null) text = text.removeSuffix(" $town").removePrefix("$town ")
        val tokens = text.split(' ')
        val postcode = tokens.firstOrNull { it.length == 5 && it.all(Char::isDigit) }
        val city = town ?: tokens.firstOrNull { it in cities }
        val key = tokens.filter { it != city && it != postcode }.joinToString("")
        val matches = mutableListOf<Pair<Int, Address>>()
        // Sort by the requested town when there is one, else by the visible map.
        val anchor = (city?.let { name -> maps?.town(name) }) ?: near
        val streetQuery=category==null && key.length>=2 && key.any(Char::isLetter)
        val suffix = houseSuffix.find(key)?.value.orEmpty()
        val name = key.removeSuffix(suffix).replace(partialStreet, "str")
        if (original.length >= 2 || category!=null) {
            for (index in extra) index.pois.find(original,matches,category)
            maps?.let { store ->
                for (tile in store.searchOrder(streetQuery)) {
                    checkActive()
                    // Tiles carry no postcodes and straddle town borders. Neither may
                    // hide a street, so the town only limits the area to search.
                    if (streetQuery && (city==null || store.belongsTo(tile,city))) {
                        store.street(tile).find(key,name,suffix,matches)
                    }
                    store.pois(tile).find(original,matches,category)
                }
            }
        }
        if (streetQuery && maps != null && matches.none { it.second.category==null }) {
            // Drop anything after the house number, such as a district.
            val short = houseEnd.find(tokens.filter { it != city && it != postcode }.joinToString(" "))
            val plain = short?.groupValues?.get(1)?.replace(" ","") ?: name
            val house = short?.groupValues?.get(2)?.replace(" ","") ?: suffix
            for (mode in Fallback.entries) {
                for (tile in maps.searchOrder(true)) {
                    checkActive()
                    if (city==null || maps.belongsTo(tile,city)) maps.street(tile).suggest(plain,house,mode,matches)
                }
                if (matches.any { it.second.category==null }) break
            }
        }
        if (!streetQuery) return ranked(matches,anchor)
        for ((street, entries) in byStreet) {
            // Digits can be part of a street name as well as a house number.
            val prefix = if (street.contains(key)) key else name
            if (!street.contains(prefix)) continue
            val number = if (prefix == key) "" else suffix
            val streetRank = when {
                street == prefix -> 0
                street.startsWith(prefix) -> 1
                else -> 2
            }
            for (address in entries) {
                if (postcode != null && postcode != address.postcode) continue
                if (city != null && city != normalize(address.city)) continue
                val house = if (number.isEmpty()) address.number else normalize(address.number).replace(" ", "")
                if (!house.startsWith(number)) continue
                val rank = streetRank * 4 + when {
                    house == number -> 0
                    number.isEmpty() -> 3
                    else -> 1
                }
                matches.add(rank to address)
            }
        }
        if (postcode == null) for (index in extra) {
            if (city != null && city != normalize(index.town)) continue
            index.find(key,name,suffix,matches)
        }
        return ranked(matches,anchor)
    }

    private fun ranked(matches: List<Pair<Int,Address>>, near: Position?): List<Address> {
        return matches.sortedWith(compareBy({ it.first }, { near?.distance(it.second.position) ?: 0.0 }, { it.second.street },
            { it.second.number.length }, { it.second.number })).asSequence().map { it.second }
            .map { a -> if (a.approximate && maps!=null) a.copy(city=maps.locality(a.position).ifBlank { a.city }) else a }
            .distinctBy { if (it.category == null) it.label to it.city else it }
            .take(40).toList()
    }

    private val houseSuffix = Regex("[0-9]+[a-z]?$")
    private val partialStreet = Regex("stras{0,2}$")
    private val houseEnd = Regex("^(.*?[a-z]) ?([0-9]+ ?[a-z]?)(?: .*)?$")
    private val cities = byStreet.values.flatten().map { it.city }.toSet()
        .filter { it.isNotEmpty() }.map(::normalize).plus(extra.map { normalize(it.town) }).plus(maps?.labels?.values.orEmpty().map(::normalize)).plus(maps?.localities.orEmpty()).filter { it.isNotBlank() }.sortedByDescending { it.length }.toSet()
}

internal enum class Fallback { TRIM, NEIGHBOR, FUZZY }

// Keep encoded coordinates compact. Only materialize addresses matching the query.
class StreetIndex(val town: String, file: java.io.File, localities: Set<String> = emptySet(), readPois:Boolean=true) {
    internal val pois = PoiIndex(localities + normalize(town))
    private val rows = mutableMapOf<String,StringBuilder>()
    init {
        file.forEachLine { row ->
            if (row.startsWith('\t')) { if(readPois) pois.add(row); return@forEachLine }
            val street = row.substringBefore('\t')
            val key = normalize(street).replace(" ","")
            val entries = rows.getOrPut(key) { StringBuilder(street) }
            entries.append('\n').append(row.substringAfter('\t'))
        }
    }

    fun find(key: String, name: String, suffix: String, matches: MutableList<Pair<Int,Address>>) {
        for ((street, data) in rows) {
            val prefix = if (street.contains(key)) key else name
            if (prefix.isEmpty() || !street.contains(prefix)) continue
            val wanted = if (prefix == key) "" else suffix
            val rank = if (street == prefix) 0 else if (street.startsWith(prefix)) 4 else 8
            val lines = data.lineSequence().iterator()
            val label = lines.next()
            while (lines.hasNext()) {
                val row = lines.next()
                val number = row.substringBefore('\t')
                if (wanted.isEmpty() && number.isNotEmpty()) continue
                if (!normalize(number).replace(" ","").startsWith(wanted)) continue
                val parts = row.split('\t')
                val point = Position(parts[1].toInt()/1e6,parts[2].toInt()/1e6)
                matches.add((rank + if (number == wanted) 0 else 1) to
                    Address(label,number,"",town,point,true))
                if (wanted.isEmpty()) break
            }
        }
    }
    // Less exact ways to still offer the street the rider probably meant.
    internal fun suggest(name: String, house: String, mode: Fallback, matches: MutableList<Pair<Int,Address>>) {
        if (name.length<3) return
        val wanted = house.takeWhile(Char::isDigit).toIntOrNull()
        for ((street,data) in rows) {
            val rank = if (mode==Fallback.FUZZY) {
                val limit = if (name.length>=8) 2 else 1
                if (name.length<5) continue
                editDistance(name,street,limit).takeIf { it<=limit }?.plus(10) ?: continue
            } else if (street==name) 0 else if (street.startsWith(name)) 4 else continue
            val lines = data.lineSequence().iterator()
            val label = lines.next()
            var road: Address? = null
            var closest: Pair<Int,Address>? = null
            while (lines.hasNext()) {
                val (number,x,y) = lines.next().split('\t')
                val address = Address(label,number,"",town,Position(x.toInt()/1e6,y.toInt()/1e6),true)
                if (number.isEmpty()) { if (road==null) road=address; continue }
                if (wanted==null) continue
                if (normalize(number).replace(" ","")==house) { closest=0 to address; break }
                val value = number.takeWhile(Char::isDigit).toIntOrNull() ?: continue
                // Odd and even numbers are usually on opposite sides.
                val gap = kotlin.math.abs(value-wanted)*2 + (if ((value-wanted)%2==0) 0 else 5) + 1
                if (closest==null || gap<closest.first) closest = gap to address
            }
            val hit = closest
            when {
                hit!=null && hit.first==0 -> matches.add(rank to hit.second)
                mode==Fallback.TRIM -> Unit
                hit!=null && hit.first<=25 -> matches.add(rank+1 to hit.second.copy(note=str(R.string.house_nearest,house)))
                road!=null -> matches.add(rank+2 to road.copy(note=if (wanted!=null) str(R.string.house_missing,house) else null))
            }
        }
    }
}
