package de.carnager.biker

import java.io.*
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import javax.xml.parsers.SAXParserFactory
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.helpers.DefaultHandler
import kotlin.math.*

data class Sample(val p: Position, val time: Long? = null, val height: Double? = null)

data class Tour(val title: String, val segments: List<List<Sample>>) {
    val distance by lazy { segments.sumOf { s -> s.indices.drop(1).sumOf { s[it-1].p.distance(s[it].p) } } }
    val seconds by lazy { segments.sumOf { s ->
        val start = s.firstOrNull()?.time
        val end = s.lastOrNull()?.time
        if (start==null || end==null) 0L else (end-start).coerceAtLeast(0)/1000
    } }
    val points by lazy { segments.flatten().map { it.p } }
    fun track(): Route {
        require(segments.size==1 && distance>0)
        return Route(points,distance.roundToInt().coerceAtLeast(1),0,trackOnly=true)
    }
}

fun Route.toTour(title: String) = Tour(title,listOf(points.mapIndexed { i,p ->
    Sample(p,height=terrain?.heights?.getOrNull(i)?.meters)
}))

object Gpx {
    fun read(input: InputStream): Tour {
        val text = input.use { it.readBytesLimited(12_000_000) }.decodeToString(throwOnInvalidSequence=true)
            .removePrefix("\uFEFF")
        require("<!DOCTYPE" !in text && "<!ENTITY" !in text && '\u0000' !in text)
        val tracks = mutableListOf<MutableList<Sample>>()
        val routes = mutableListOf<MutableList<Sample>>()
        val path = mutableListOf<String>()
        val value = StringBuilder()
        var name = ""
        var point: Sample? = null
        var count = 0
        val handler = object : DefaultHandler() {
            override fun resolveEntity(publicId: String?, systemId: String?) = throw IOException("Externe Referenz")
            override fun startElement(uri: String, local: String, q: String, attrs: Attributes) {
                val parent = path.lastOrNull()
                if (parent==null) require(local=="gpx")
                require(path.size<40)
                path.add(local)
                value.setLength(0)
                if ("extensions" in path) return
                when {
                    local=="trkseg" && parent=="trk" -> tracks.add(mutableListOf())
                    local=="rte" && parent=="gpx" -> routes.add(mutableListOf())
                    local=="trkpt" && parent=="trkseg" || local=="rtept" && parent=="rte" -> {
                        require(++count<=100_000)
                        val p = Position(attrs.getValue("lon").toDouble(),attrs.getValue("lat").toDouble())
                        require(p.lon in -180.0..180.0 && p.lat in -85.051128..85.051128)
                        point=Sample(p)
                    }
                }
            }
            override fun characters(c: CharArray,start: Int,len: Int) {
                if (value.length<256) value.append(c,start,min(len,256-value.length))
            }
            override fun endElement(uri: String,local: String,q: String) {
                val ignored = "extensions" in path
                path.removeAt(path.lastIndex)
                if (ignored) return
                val field = value.toString().trim()
                when (local) {
                    "name" -> if (name.isBlank() && path.lastOrNull() in listOf("trk","rte","metadata"))
                        name=field.take(100)
                    "time" -> point=point?.copy(time=runCatching { Instant.parse(field).toEpochMilli() }.getOrNull())
                    "ele" -> point=point?.copy(height=field.toDoubleOrNull()?.takeIf { it.isFinite() })
                    "trkpt","rtept" -> {
                        val segments = if (local=="trkpt") tracks else routes
                        point?.let { segments.last().add(it) }
                        point=null
                    }
                }
                value.setLength(0)
            }
        }
        SAXParserFactory.newInstance().apply { isNamespaceAware=true }.newSAXParser()
            .parse(InputSource(text.reader()),handler)
        val segments = tracks.filter { it.size>=2 }.ifEmpty { routes.filter { it.size>=2 } }
        require(segments.isNotEmpty())
        return Tour(name.ifBlank { str(R.string.gpx_import) },segments).also { require(it.distance>0) }
    }

    fun write(tour: Tour, output: OutputStream) {
        val title = tour.title.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
        output.bufferedWriter().use { out ->
            out.appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
            out.appendLine("""<gpx version="1.1" creator="Biker" xmlns="http://www.topografix.com/GPX/1/1"><trk><name>$title</name>""")
            for (segment in tour.segments) {
                out.appendLine("<trkseg>")
                for (s in segment) {
                    out.append("""<trkpt lat="${s.p.lat}" lon="${s.p.lon}">""")
                    s.height?.let { out.append("<ele>$it</ele>") }
                    s.time?.let { out.append("<time>${Instant.ofEpochMilli(it)}</time>") }
                    out.appendLine("</trkpt>")
                }
                out.appendLine("</trkseg>")
            }
            out.appendLine("</trk></gpx>")
        }
    }
}

// One complete line per fix. A killed process leaves previously flushed fixes readable.
class TourStore(root: File) {
    private val dir = File(root,"tours")
    fun list() = dir.listFiles().orEmpty().filter { it.extension=="tour" }.sortedByDescending { it.lastModified() }
    fun create(title: String = LocalDateTime.now().format(DateTimeFormatter.ofPattern("'Tour' "+str(R.string.date_time_pattern),Lang.locale))): File {
        dir.mkdirs()
        return File(dir,"${UUID.randomUUID()}.tour").apply {
            writeText(title.replace(Regex("[\\t\\r\\n]+")," ")+"\n")
        }
    }
    fun save(tour: Tour): File {
        val file=create(tour.title)
        try {
            file.bufferedWriterAppend().use { writer ->
                for (segment in tour.segments) {
                    writer.appendLine()
                    segment.forEach { writer.appendLine(it.line()) }
                }
            }
            return file
        } catch (e: Exception) { file.delete(); throw e }
    }
    fun read(file: File): Tour = file.bufferedReader().use { input ->
        val title=input.readLine() ?: "Tour"
        val segments=mutableListOf<MutableList<Sample>>()
        input.forEachLine { row ->
            if (row.isEmpty()) segments.add(mutableListOf())
            else {
                val parts=row.split('\t')
                if (parts.size==4) {
                    val lon=parts[0].toDoubleOrNull() ?: return@forEachLine
                    val lat=parts[1].toDoubleOrNull() ?: return@forEachLine
                    segments.lastOrNull()?.add(Sample(Position(lon,lat),parts[2].toLongOrNull(),parts[3].toDoubleOrNull()))
                }
            }
        }
        Tour(title,segments.filter { it.isNotEmpty() })
    }
}

internal fun File.bufferedWriterAppend() = FileOutputStream(this,true).bufferedWriter()
internal fun Sample.line() = "${p.lon}\t${p.lat}\t${time ?: ""}\t${height ?: ""}"

class TrackLog(private val writer: Writer) {
    var meters=0.0
        private set
    var durationMs=0L
        private set
    var count=0
        private set
    var last: Sample?=null
        private set
    fun breakSegment() { last=null }
    fun accept(s: Sample, accuracy: Double): Boolean {
        if (accuracy !in 0.0..25.0 || s.time==null) return false
        val prev=last
        val gap=s.time-(prev?.time ?: s.time)
        if (prev==null || gap>30000) writer.appendLine()
        else {
            val distance=prev.p.distance(s.p)
            if (gap<=0 || distance>gap*.032+accuracy) return false
            if (distance<max(4.0,accuracy*.7) && gap<15000) return false
            durationMs+=gap
            meters+=distance
        }
        writer.appendLine(s.line())
        writer.flush()
        count++
        last=s
        return true
    }
}
