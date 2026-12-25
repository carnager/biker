package de.carnager.biker

import java.io.*
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.util.UUID
import java.util.concurrent.Executors
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// One active trip only. A route change replaces the main file. Small progress
// checkpoints carry its id so a crash between writes cannot mix two routes.
internal class RideArchive(root: File) {
    private val routeFile = File(root,"active-ride")
    private val progressFile = File(root,"active-progress")
    private var id = ""
    private var version=3
    private fun File.replace(write: DataOutputStream.()->Unit) {
        val temp = File(parentFile,"$name.tmp")
        try {
            DataOutputStream(temp.outputStream().buffered()).use { it.write() }
            Files.move(temp.toPath(),toPath(),ATOMIC_MOVE)
        } finally { temp.delete() }
    }

    private fun DataOutputStream.point(p: Position) {
        writeDouble(p.lon)
        writeDouble(p.lat)
    }
    private fun DataInputStream.point() = Position(readDouble(),readDouble()).also {
        require(it.lon in -180.0..180.0 && it.lat in -86.0..86.0)
    }
    private fun DataInputStream.count(max:Int) = readInt().also { require(it in 0..max) }
    private fun DataOutputStream.points(values:List<Position>) {
        writeInt(values.size)
        values.forEach { point(it) }
    }
    private fun DataInputStream.points() = List(count(500_000)) { point() }

    private fun DataOutputStream.progress(ride:Ride, now:Long) {
        writeLong(now)
        writeInt(ride.visited)
        writeDouble(ride.fraction)
        writeBoolean(ride.muted)
        writeDouble(ride.metrics.meters)
        writeLong(ride.metrics.millis)
        writeDouble(ride.metrics.ascent ?: -1.0)
    }

    fun save(ride:Ride, now:Long=System.currentTimeMillis()) {
        val key=UUID.randomUUID().toString()
        val r=ride.route
        val prefs=ride.preferences
        routeFile.replace {
            writeInt(3)
            writeUTF(key)
            writeUTF(ride.profile.name)
            point(ride.destination)
            writeUTF(ride.destinationName.orEmpty().take(200))
            writeBoolean(r.trackOnly)
            writeInt(r.meters)
            writeInt(r.seconds)
            points(r.points)
            writeInt(r.turns.size)
            for (turn in r.turns) {
                writeInt(turn.index)
                writeUTF(turn.arrow)
                writeUTF(turn.text)
            }
            writeInt(r.stops.size)
            for (stop in r.stops) {
                writeInt(stop.index)
                point(stop.place.position)
                writeUTF(stop.place.name)
            }
            points(r.via)
            writeBoolean(prefs.flat)
            writeBoolean(prefs.smooth)
            writeBoolean(prefs.quiet)
            points(prefs.preferred)
            points(prefs.avoided)
            points(prefs.blocked)
            point(ride.origin)
            writeUTF(ride.sessionId)
            writeInt(prefs.sections.size)
            for(section in prefs.sections) {
                points(section.points)
                writeBoolean(section.avoid)
                writeBoolean(section.learned)
            }
            writeUTF(prefs.bike.name)
            writeBoolean(prefs.noSteps)
            writeInt(r.times.size)
            r.times.forEach { writeFloat(it) }
            progress(ride,now)
        }
        version=3
        id=key
        progressFile.delete()
    }

    fun checkpoint(ride:Ride,now:Long=System.currentTimeMillis()) {
        if(id.isEmpty()) return
        progressFile.replace { writeUTF(id); progress(ride,now) }
    }

    private fun DataInputStream.state(ride:Ride):Pair<Long,Ride> {
        val time=readLong()
        val visited=count(ride.route.stops.size)
        val fraction=readDouble().also { require(it in 0.0..1.0) }
        val muted=readBoolean()
        val metrics=if(version==1) Metrics() else Metrics(readDouble(),readLong(),readDouble().takeIf { it>=0 })
        return time to ride.copy(visited=visited,fraction=fraction,muted=muted,metrics=metrics)
    }

    fun load(now:Long=System.currentTimeMillis()):Ride? {
        removeTemps()
        if (!routeFile.exists()) return null
        return try {
            val original=DataInputStream(routeFile.inputStream().buffered()).use { source ->
                with(source) {
                    version=readInt().also { require(it in 1..3) }
                    id=readUTF()
                    val profile=Profile.valueOf(readUTF())
                    val end=point()
                    val name=readUTF().ifBlank { null }
                    val track=readBoolean()
                    val meters=readInt().also { require(it>0) }
                    val seconds=readInt()
                    val path=points().also { require(it.size>=2) }
                    val turns=List(count(500_000)) { Turn(count(path.lastIndex),readUTF(),readUTF()) }
                    val stops=List(count(path.size)) { Stop(count(path.lastIndex),Place(point(),readUTF())) }
                    val route=Route(path,meters,seconds,turns,via=points(),stops=stops,trackOnly=track)
                    val prefs=Preferences(readBoolean(),readBoolean(),readBoolean(),points(),points(),points())
                    val origin=if(version>=2) point() else path.first()
                    val session=if(version>=2) readUTF() else ""
                    val sections=if(version==1) emptyList() else List(count(10000)) {
                        RoadSection(points().also { require(it.size>=2) },readBoolean(),readBoolean())
                    }
                    val bike=if(version>=3) Bike.valueOf(readUTF()) else Bike.CITY
                    val noSteps=version>=3 && readBoolean()
                    val times=if(version>=3) List(count(500_000)) { readFloat() } else emptyList()
                    state(Ride(route.copy(times=times),end,profile,prefs.copy(sections=sections,bike=bike,noSteps=noSteps),destinationName=name,
                        origin=origin,sessionId=session))
                }
            }
            val (time,ride)=if (!progressFile.isFile) original else runCatching {
                DataInputStream(progressFile.inputStream()).use {
                    if(it.readUTF()==id) it.state(original.second) else original
                }
            }.getOrDefault(original)
            if (now-time in 0..86_400_000L) ride else { clear(); null }
        } catch (_:Exception) {
            clear()
            null
        }
    }

    private fun removeTemps() {
        File(routeFile.parentFile,routeFile.name+".tmp").delete()
        File(progressFile.parentFile,progressFile.name+".tmp").delete()
    }

    fun clear() {
        removeTemps()
        id=""
        routeFile.delete()
        progressFile.delete()
    }
}

// Serialize writes, stops and reads across activity and service lifetimes.
internal object Recovery {
    private val io=Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val scope=kotlinx.coroutines.CoroutineScope(io)
    fun write(action:()->Unit) {
        scope.launch {
            try { action() } catch (e:IOException) {
                android.util.Log.w("Biker","Fahrt konnte nicht gesichert werden",e)
            }
        }
    }
    suspend fun load(root:File)=withContext(io) { RideArchive(root).load() }
    fun clear(root:File)=write { RideArchive(root).clear() }
}
