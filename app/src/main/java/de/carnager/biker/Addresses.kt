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

private val stationWords = listOf(Regex("\\bhbf\\b") to "hauptbahnhof", Regex("\\bbf\\b") to "bahnhof")
// Runs for every name in the search index. Regular expressions are slow on Android.
internal fun normalize(input: String): String {
    val folded = StringBuilder(input.length+4)
    for (c in input.lowercase()) when {
        c=='ß' -> folded.append("ss")
        c=='ü' -> folded.append("ue")
        c=='ö' -> folded.append("oe")
        c=='ä' -> folded.append("ae")
        c in '0'..'9' || c.isLetter() || c.isSurrogate() -> folded.append(c)
        folded.isNotEmpty() && folded.last()!=' ' -> folded.append(' ')
    }
    val text = folded.toString().trimEnd().replace("strasse","str").replace("strase","str")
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

// Marks a house near this street that was assigned to another one.
internal const val NEARBY = '~'

// Only the street names stay in memory. Houses are read for matching streets.
class StreetIndex(val town: String, private val file: java.io.File, localities: Set<String> = emptySet(), readPois:Boolean=true) {
    internal val pois = PoiIndex(localities + normalize(town))
    private class Street(val label:String) {
        var road:Position? = null
        var parts = LongArray(2)
        var size = 0
        fun add(from:Int,to:Int) {
            if (size==parts.size) parts = parts.copyOf(size*2)
            parts[size++] = (from.toLong() shl 32) or to.toLong()
        }
    }
    private val rows = LinkedHashMap<String,Street>()
    init {
        val data = file.readBytes()
        var name = 0..<0
        var street:Street? = null
        var from = 0
        var at = 0
        fun close() { street?.add(from,at) }
        while (at<data.size) {
            var end = at
            var tab = -1
            while (end<data.size && data[end]!='\n'.code.toByte()) { if (tab<0 && data[end]=='\t'.code.toByte()) tab = end; end++ }
            if (tab==at) {
                close(); street = null; name = 0..<0
                if (readPois) pois.add(String(data,at,end-at))
            } else if (tab>0) {
                val same = street!=null && name.last-name.first==tab-1-at && (0 until tab-at).all { data[name.first+it]==data[at+it] }
                if (!same) {
                    close()
                    val label = String(data,at,tab-at)
                    street = rows.getOrPut(normalize(label).replace(" ","")) { Street(label) }
                    from = at
                }
                name = at..<tab
                if (street!!.road==null && data[tab+1]=='\t'.code.toByte()) street.road = position(String(data,tab+1,end-tab-1))
            }
            at = minOf(end+1,data.size)
        }
        close()
    }

    private fun position(row:String):Position {
        val (_,x,y) = row.split('\t')
        return Position(x.toInt()/1e6,y.toInt()/1e6)
    }

    private inner class Houses:AutoCloseable {
        private val input = lazy { java.io.RandomAccessFile(file,"r") }
        // Number without the mark, whether it is only nearby, and the rest of the row.
        fun forEach(street:Street,visit:(String,Boolean,String)->Unit) {
            for (i in 0 until street.size) {
                val from = (street.parts[i] ushr 32).toInt()
                val bytes = ByteArray(street.parts[i].toInt()-from)
                input.value.seek(from.toLong())
                input.value.readFully(bytes)
                String(bytes).lineSequence().filter { it.isNotEmpty() }.forEach { line ->
                    val row = line.substringAfter('\t')
                    val number = row.substringBefore('\t')
                    if (number.isNotEmpty()) visit(number.removePrefix(NEARBY.toString()),number[0]==NEARBY,row)
                }
            }
        }
        override fun close() { if (input.isInitialized()) input.value.close() }
    }

    private fun house(street:Street,number:String,p:Position) = Address(street.label,number,"",town,p,true)
    private fun key(number:String) = normalize(number).replace(" ","")

    fun find(key: String, name: String, suffix: String, matches: MutableList<Pair<Int,Address>>) = Houses().use { houses ->
        for ((street, data) in rows) {
            val prefix = if (street.contains(key)) key else name
            if (prefix.isEmpty() || !street.contains(prefix)) continue
            val wanted = if (prefix == key) "" else suffix
            val rank = if (street == prefix) 0 else if (street.startsWith(prefix)) 4 else 8
            if (wanted.isEmpty()) {
                data.road?.let { matches.add(rank to house(data,"",it)) }
                continue
            }
            var exact = false
            val nearby = mutableListOf<Address>()
            houses.forEach(data) { number,other,row ->
                val value = key(number)
                if (other) { if (value==wanted) nearby.add(house(data,number,position(row))) }
                else if (value.startsWith(wanted)) {
                    if (value==wanted) exact = true
                    matches.add((rank + if (value==wanted) 0 else 2) to house(data,number,position(row)))
                }
            }
            if (!exact) nearby.forEach { matches.add(rank+1 to it) }
        }
    }
    // Less exact ways to still offer the street the rider probably meant.
    internal fun suggest(name: String, house: String, mode: Fallback, matches: MutableList<Pair<Int,Address>>) = Houses().use { houses ->
        if (name.length<3) return@use
        val wanted = house.takeWhile(Char::isDigit).toIntOrNull()
        for ((street,data) in rows) {
            val rank = if (mode==Fallback.FUZZY) {
                val limit = if (name.length>=8) 2 else 1
                if (name.length<5) continue
                editDistance(name,street,limit).takeIf { it<=limit }?.plus(10) ?: continue
            } else if (street==name) 0 else if (street.startsWith(name)) 4 else continue
            // The number itself, then the same number nearby, then the closest one.
            var closest: Pair<Int,Address>? = null
            if (wanted!=null) houses.forEach(data) { number,other,row ->
                val value = number.takeWhile(Char::isDigit).toIntOrNull()
                val gap = when {
                    key(number)==house -> if (other) 1 else 0
                    other || value==null -> return@forEach
                    // Odd and even numbers are usually on opposite sides.
                    else -> kotlin.math.abs(value-wanted)*2 + (if ((value-wanted)%2==0) 0 else 5) + 2
                }
                if (closest.let { it==null || gap<it.first }) closest = gap to house(data,number,position(row))
            }
            val hit = closest
            val road = data.road
            when {
                hit!=null && hit.first<=1 -> matches.add(rank to hit.second)
                mode==Fallback.TRIM -> Unit
                hit!=null && hit.first<=26 -> matches.add(rank+1 to hit.second.copy(note=str(R.string.house_nearest,house)))
                road!=null -> matches.add(rank+2 to house(data,"",road).copy(note=if (wanted!=null) str(R.string.house_missing,house) else null))
            }
        }
    }
}
