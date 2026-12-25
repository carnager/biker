package de.carnager.biker

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.util.zip.CRC32
import kotlin.math.floor
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

// An RD5 file holds 25 one-degree squares in longitude-major order.
// Keep any previously downloaded squares.
data class Square(val lon: Int, val lat: Int) {
    private val west = Math.floorDiv(lon, 5)*5
    private val south = Math.floorDiv(lat, 5)*5
    val index get() = (lon-west)*5 + lat-south
    private val emptyName get() = "$lon,$lat.empty"
    val filename get() = (if (west < 0) "W${-west}" else "E$west") +
        (if (south < 0) "_S${-south}" else "_N$south") + ".rd5"

    suspend fun install(directory: File) {
        directory.mkdirs()
        val target = File(directory, filename)
        val url = "https://brouter.de/brouter/segments4/$filename"
        var tag: String? = null
        suspend fun range(from: Long, count: Int): ByteArray {
            currentCoroutineContext().ensureActive()
            val http = connection(url)
            try {
                http.setRequestProperty("Range", "bytes=$from-${from+count-1}")
                http.setRequestProperty("Accept-Encoding", "identity")
                // Open sea has no routing file. Remember that instead of asking again.
                if (from==0L && http.responseCode==404) return byteArrayOf()
                tag?.let { http.setRequestProperty("If-Range", it) }
                check(http.responseCode == 206 && http.getHeaderField("Content-Range")
                    ?.startsWith("bytes $from-${from+count-1}/") == true)
                tag = http.getHeaderField("ETag")
                return http.inputStream.use { it.readBytesLimited(count) }.also { check(it.size == count) }
            } finally { http.disconnect() }
        }
        val header = range(0,200)
        if (header.isEmpty()) { File(directory,emptyName).createNewFile(); return }
        val footer = range(end(header,24),113)
        check(ByteBuffer.wrap(footer).getInt(8) == checksum(header))
        val start = end(header,index-1)
        val size = end(header,index)-start
        if (size==0L) { File(directory,emptyName).createNewFile(); return }
        check(size in 4096L..50_000_000L)
        val bytes = range(start,size.toInt())
        check(ByteBuffer.wrap(footer).getInt(12+4*index) == CRC32().apply { update(bytes,0,4096) }.value.toInt().inv())
        currentCoroutineContext().ensureActive()
        merge(target, header, footer, bytes)
    }

    internal fun merge(target: File, header: ByteArray, footer: ByteArray, bytes: ByteArray) {
        val temp = File.createTempFile("segment", ".part", target.parentFile)
        val old = if (target.exists()) RandomAccessFile(target,"r") else null
        try {
            val previous = ByteArray(200)
            old?.readFully(previous)
            check(ByteBuffer.wrap(header).short.toInt() == 11)
            if (old != null) {
                val previousFooter = ByteArray(113)
                old.seek(end(previous,24))
                old.readFully(previousFooter)
                check(previousFooter[112] == footer[112])
                previousFooter.copyInto(footer,12,12,112)
            } else footer.fill(0,12,112)
            ByteBuffer.wrap(footer).putInt(12+index*4, CRC32().apply { update(bytes,0,4096) }.value.toInt().inv())
            RandomAccessFile(temp,"rw").use { out ->
                out.seek(200)
                val buffer = ByteArray(65536)
                for (i in 0..24) {
                    if (i == index) out.write(bytes)
                    else if (old != null) {
                        val from = end(previous,i-1)
                        old.seek(from)
                        var left = end(previous,i)-from
                        while (left > 0) {
                            val n = minOf(left,buffer.size.toLong()).toInt()
                            old.readFully(buffer,0,n)
                            out.write(buffer,0,n)
                            left -= n
                        }
                    }
                    val version = ByteBuffer.wrap(header).getLong(i*8) and MASK.inv()
                    ByteBuffer.wrap(header).putLong(i*8, version or out.filePointer)
                }
                ByteBuffer.wrap(footer).putInt(8,checksum(header))
                out.write(footer)
                out.seek(0)
                out.write(header)
            }
            check(temp.renameTo(target))
        } finally {
            old?.close()
            temp.delete()
        }
    }

    companion object {
        fun at(p: Position) = Square(floor(p.lon).toInt(),floor(p.lat).toInt())
        private const val MASK = 0xffffffffffffL
        private fun end(header: ByteArray, index: Int) =
            if (index < 0) 200L else ByteBuffer.wrap(header).getLong(index*8) and MASK
        private fun checksum(bytes: ByteArray) = CRC32().apply { update(bytes) }.value.toInt().inv() xor 2
        fun installed(directory: File): Set<Square> = buildSet {
            val pattern = Regex("([EW])([0-9]+)_([NS])([0-9]+).rd5")
            for (file in directory.listFiles().orEmpty()) {
                if (file.extension=="empty") {
                    val (lon,lat) = file.nameWithoutExtension.split(',').map(String::toInt)
                    add(Square(lon,lat))
                    continue
                }
                val (ew,x,ns,y) = pattern.matchEntire(file.name)?.destructured ?: continue
                val header = ByteArray(200)
                if (file.length() < 313) continue
                file.inputStream().buffered().use { java.io.DataInputStream(it).readFully(header) }
                for (i in 0..24) if (end(header,i) > end(header,i-1))
                    add(Square(x.toInt()*(if (ew=="E") 1 else -1)+i/5, y.toInt()*(if (ns=="N") 1 else -1)+i%5))
            }
        }
    }
}
