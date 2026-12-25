package de.carnager.biker

import java.io.InputStream

data class Address(
    val street: String, val number: String, val postcode: String, val city: String,
    val position: Position, val approximate: Boolean = false, val category: String? = null
) {
    val label get() = if (number.isEmpty()) street else "$street $number"
    val detail get() = category ?: if (approximate)
        "$city · " + if (number.isEmpty()) "Straße" else "Straßenzuordnung geschätzt"
        else if (number.isEmpty()) if(city.isBlank()) "Straße" else "$city · Straße"
        else "$postcode $city".trim().ifEmpty { "Kartenausschnitt" }
}

private val separator = Regex("[^\\p{L}0-9]+")
internal fun normalize(input: String) = input.lowercase().replace("ß", "ss")
    .replace("ü", "ue").replace("ö", "oe").replace("ä", "ae")
    .replace("strasse", "str").replace(separator, " ").trim()

class Addresses internal constructor(input: InputStream?, private val extra: List<StreetIndex> = emptyList(),
                                     internal val maps:MapIndexes?=null) {
    private val byStreet = input?.bufferedReader()?.useLines { lines ->
        lines.map { line ->
            val f = line.split('\t')
            Address(f[0], f[1], f[2], f[3], Position(f[4].toDouble(), f[5].toDouble()))
        }.groupBy { normalize(it.street).replace(" ", "") }
    }.orEmpty()

    fun search(query: String, near: Position? = null, category:String?=null, checkActive:()->Unit={}): List<Address> {
        val original = normalize(query)
        var text = original
        val town = cities.firstOrNull { text.endsWith(" $it") || text.startsWith("$it ") }
        if (town != null) text = text.removeSuffix(" $town").removePrefix("$town ")
        val tokens = text.split(' ')
        val postcode = tokens.firstOrNull { it.length == 5 && it.all(Char::isDigit) }
        val city = town ?: tokens.firstOrNull { it in cities }
        val key = tokens.filter { it != city && it != postcode }.joinToString("")
        val matches = mutableListOf<Pair<Int, Address>>()
        val streetQuery=category==null && key.length>=2 && key.any(Char::isLetter)
        val suffix = houseSuffix.find(key)?.value.orEmpty()
        val name = key.removeSuffix(suffix).replace(partialStreet, "str")
        if (original.length >= 2 || category!=null) {
            for (index in extra) index.pois.find(original,matches,category)
            maps?.let { store ->
                for (tile in store.searchOrder(streetQuery)) {
                    val label=store.labels.getValue(tile)
                    checkActive()
                    if (streetQuery && postcode==null && (city==null || city==normalize(label))) {
                        store.street(tile).find(key,name,suffix,matches)
                    }
                    store.pois(tile).find(original,matches,category)
                }
            }
        }
        if (!streetQuery) return ranked(matches,near)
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
        return ranked(matches,near)
    }

    private fun ranked(matches: List<Pair<Int,Address>>, near: Position?): List<Address> {
        return matches.sortedWith(compareBy({ it.first }, { near?.distance(it.second.position) ?: 0.0 }, { it.second.street },
            { it.second.number.length }, { it.second.number })).asSequence().map { it.second }
            .distinctBy { if (it.category == null) it.label to it.city else it }
            .take(40).toList()
    }

    private val houseSuffix = Regex("[0-9]+[a-z]?$")
    private val partialStreet = Regex("stras{0,2}$")
    private val cities = byStreet.values.flatten().map { it.city }.toSet()
        .filter { it.isNotEmpty() }.map(::normalize).plus(extra.map { normalize(it.town) }).plus(maps?.labels?.values.orEmpty().map(::normalize)).filter { it.isNotBlank() }.sortedByDescending { it.length }.toSet()
}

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
}
