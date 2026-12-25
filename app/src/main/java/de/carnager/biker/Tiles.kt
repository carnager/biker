package de.carnager.biker

import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.zip.GZIPInputStream
import kotlin.math.*
import kotlinx.coroutines.*
import org.json.JSONObject

data class Tile(val x: Int, val y: Int) {
    val id get() = "$x-$y"
    val center get() = Position((x+.5)*360/2048 - 180,
        Math.toDegrees(atan(sinh(PI*(1-2*(y+.5)/2048)))))
    fun bounds(): List<Double> {
        fun latitude(row: Int) = Math.toDegrees(atan(sinh(PI*(1-2.0*row/2048))))
        return listOf(x*360.0/2048-180, latitude(y+1), (x+1)*360.0/2048-180, latitude(y))
    }
    fun paths() = sequence {
        for (z in 11..14) {
            val scale = 1 shl (z-11)
            for (i in 0 until scale) for (j in 0 until scale)
                yield("$z/${x*scale+i}/${y*scale+j}")
        }
    }

    companion object {
        fun at(p: Position): Tile {
            val lat = Math.toRadians(p.lat.coerceIn(-85.051128, 85.051128))
            return Tile(floor((p.lon+180)/360*2048).toInt().coerceIn(0,2047),
                floor((1-asinh(tan(lat))/PI)*1024).toInt().coerceIn(0,2047))
        }
    }
}

data class Area(val tile: Tile, val square: Square, val needsMap: Boolean, val needsRoads: Boolean) {
    val id get() = "${tile.id}-${square.lon}-${square.lat}"
    val title get() = String.format(Locale.GERMANY, "Gebiet %.2f° / %.2f°", tile.center.lat, tile.center.lon)
}

data class Coverage(val tiles: Set<Tile> = emptySet(), val roads: Set<Square> = emptySet(), val legacy:Boolean=false) {
    fun missing(p: Position): Area? {
        val tile = Tile.at(p)
        val square = Square.at(p)
        val map = tile !in tiles && !(legacy && LegacyMap.contains(p))
        val graph = square !in roads
        if (!map && !graph) return null
        return Area(tile, square, map, graph)
    }

    companion object {
        @Volatile var current = Coverage()
    }
}

internal fun connection(url: String) = (URL(url).openConnection() as HttpURLConnection).apply {
    connectTimeout = 10000
    readTimeout = 15000
    instanceFollowRedirects = false
    setRequestProperty("User-Agent", "Biker/2.0 Android (https://apps.mooned.de/)")
}

class TileStore(private val root: File) {
    val files = File(root, "tiles")
    private val routing = File(root, "routing")
    init {
        // Search indexes are derived data. Rebuild them once when their content changes.
        val version = File(files,"index-version")
        if (files.isDirectory && runCatching { version.readText() }.getOrNull()!="4") {
            files.listFiles().orEmpty().filter { it.extension in listOf("points","search-v3") }.forEach { it.delete() }
            version.writeText("4")
        }
    }
    private fun marker(tile: Tile) = File(files, "${tile.id}.ready")
    private fun file(path: String) = File(files, path.replace('/', '-') + ".pbf")
    fun read(): Coverage {
        val installed = files.listFiles().orEmpty().filter { it.extension == "ready" }.map {
            val (x,y) = it.nameWithoutExtension.split('-')
            Tile(x.toInt(),y.toInt())
        }.filter { tile -> tile.paths().all { file(it).isFile } }
        return Coverage(installed.toSet(), Square.installed(routing),LegacyMap(root).installed())
    }

    fun remove(tile: Tile) {
        marker(tile).delete()
        File(files, "${tile.id}.streets").delete()
        File(files, "${tile.id}.search-v2").delete()
        File(files, "${tile.id}.points").delete()
        File(files, "${tile.id}.pois").delete()
        File(files, "${tile.id}.pois-v2").delete()
        File(files, "${tile.id}.search-v3").delete()
        tile.paths().forEach { file(it).delete() }
    }

    private class Budget { val left = java.util.concurrent.atomic.AtomicInteger(49_000_000) }

    private suspend fun download(tile: Tile, budget: Budget, progress: (String) -> Unit) {
        if (files.mkdirs()) File(files,"index-version").writeText("4")
        fun fetch(url: String, emptyAllowed: Boolean = false): ByteArray {
            val http = connection(url)
            try {
                http.setRequestProperty("Accept-Encoding", "gzip")
                if (emptyAllowed && http.responseCode == 204) return byteArrayOf()
                check(http.responseCode == 200) { "HTTP ${http.responseCode}" }
                val data = http.inputStream.use { it.readBytesLimited(min(budget.left.get(), 3_000_000)) }
                check(budget.left.addAndGet(-data.size) >= 0)
                if (data.size < 2 || data[0] != 31.toByte() || data[1] != 139.toByte()) return data
                return GZIPInputStream(data.inputStream()).use { it.readBytesLimited(12_000_000) }
            } finally {
                http.disconnect()
            }
        }

        val metadata = fetch("https://tiles.openfreemap.org/planet")
        val template = JSONObject(metadata.decodeToString()).getJSONArray("tiles").getString(0)
        check(template.startsWith("https://tiles.openfreemap.org/planet/") &&
            template.endsWith("{z}/{x}/{y}.pbf"))
        val base = template.substringBefore("{z}")
        val stage = java.nio.file.Files.createTempDirectory(files.toPath(), "stage").toFile()
        try {
            // Four requests at a time. Each tile is small, so latency dominates.
            val done = java.util.concurrent.atomic.AtomicInteger()
            val gate = kotlinx.coroutines.sync.Semaphore(4)
            coroutineScope {
                for (path in tile.paths()) launch(Dispatchers.IO) {
                    gate.acquire()
                    try {
                        ensureActive()
                        File(stage, file(path).name).writeBytes(fetch("$base$path.pbf", true))
                        progress("Kachel ${done.incrementAndGet()} von 85")
                    } finally { gate.release() }
                }
            }
            currentCoroutineContext().ensureActive()
            for (path in tile.paths()) check(File(stage,file(path).name).renameTo(file(path)))
            marker(tile).writeText("1")
        } finally {
            stage.deleteRecursively()
        }
    }

    suspend fun install(areas: List<Area>, report: (String) -> Unit) = withContext(Dispatchers.IO) {
        require(areas.size <= 4)
        val budget = Budget()
        for ((i, area) in areas.withIndex()) {
            val installed = read()
            fun progress(text: String) = report(if (areas.size==1) text else "${i+1}/${areas.size} · $text")
            if (area.needsRoads && area.square !in installed.roads) {
                progress("Routingdaten werden geladen …")
                area.square.install(routing)
            }
            if (area.needsMap && area.tile !in installed.tiles) download(area.tile, budget, ::progress)
        }
    }
}

internal fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray {
    val out = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(16384)
    while (true) {
        val count = read(buffer)
        if (count < 0) return out.toByteArray()
        check(out.size() + count <= limit)
        out.write(buffer,0,count)
    }
}
