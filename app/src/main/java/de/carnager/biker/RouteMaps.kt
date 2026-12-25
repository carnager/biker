package de.carnager.biker

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import kotlinx.coroutines.CancellationException
import kotlin.math.*

// Prior to a successful calculation only fetch missing routing squares.
// Once BRouter gives us the track we can select the actual map tiles.
fun Coverage.routeMaps(points: List<Position>, estimated: Boolean): List<Area> {
    val result = mutableListOf<Area>()
    val maps = tiles.toMutableSet()
    val graphs = roads.toMutableSet()
    fun visit(p: Position) {
        val area = missing(p) ?: return
        val map = !estimated && area.needsMap && maps.add(area.tile)
        val roads = area.needsRoads && graphs.add(area.square)
        if (map || roads) result.add(area.copy(needsMap=map,needsRoads=roads))
    }
    for (i in 1 until points.size) {
        val a = points[i-1]
        val b = points[i]
        val dx = (b.lon-a.lon+540)%360-180
        val dy = b.lat-a.lat
        val steps = ceil(max(abs(dx),abs(dy)) * if (estimated) 20 else 500).toInt().coerceAtLeast(1)
        for (j in 0 until steps) {
            val t = j.toDouble()/steps
            visit(Position((a.lon+dx*t+540)%360-180,a.lat+dy*t))
        }
    }
    points.lastOrNull()?.let(::visit)
    return result
}

// Routing squares that are not on the calculated track but close enough to the
// direct way that a shorter route may be hiding in them.
internal fun Coverage.hiddenGaps(points:List<Position>,route:Int):List<Area> {
    val found=linkedMapOf<Square,Position>()
    for(i in 1 until points.size) {
        val a=points[i-1]
        val b=points[i]
        val direct=a.distance(b)
        if(direct<500 || direct>400_000) continue
        // A tiny corner of the ellipse is noise. A long way round is a real hint.
        val reach=direct*(if(points.size==2 && route>direct*1.5) 1.12 else 1.05)
        val pad=(reach-direct)/111_000+.02
        for(x in floor(min(a.lon,b.lon)-pad).toInt()..floor(max(a.lon,b.lon)+pad).toInt())
            for(y in floor(min(a.lat,b.lat)-pad).toInt()..floor(max(a.lat,b.lat)+pad).toInt()) {
                val square=Square(x,y)
                if(square in roads || square in found) continue
                var best:Position?=null
                var least=reach
                for(u in 0..40) for(v in 0..40) {
                    val p=Position(x+.0001+u*.0249,y+.0001+v*.0249)
                    val way=a.distance(p)+p.distance(b)
                    if(way<least) { least=way;best=p }
                }
                best?.let { found[square]=it }
            }
    }
    return found.map { (square,p) -> Area(Tile.at(p),square,false,true) }
}

@Composable
fun RouteDownload(areas: List<Area>, estimated: Boolean, towns: Towns?, dismiss: () -> Unit,
                  install: suspend (List<Area>,(String)->Unit) -> Unit) {
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val batch = areas.take(4)
    if (running) LaunchedEffect(Unit) {
        try {
            install(batch) { progress = it }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) {
            android.util.Log.w("Biker","Streckendownload fehlgeschlagen",e)
            failed = true
            running = false
        }
    }
    Prompt(if (estimated) "Routingdaten fehlen" else "Karten für die Strecke",dismiss,
        confirm = { if (!running) Button(onClick = { running = true }) {
            Text(if (failed) "Erneut versuchen" else "Herunterladen")
        } },
        cancel = { TextButton(onClick = dismiss) { Text(if (running) "Abbrechen" else "Später") } }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(batch.map { a -> towns?.label(a.tile).orEmpty().ifBlank { a.title } }
                .distinct().joinToString(" · "),fontWeight = FontWeight.SemiBold)
            val maps = batch.count { it.needsMap }
            val roads = batch.count { it.needsRoads }
            Text("Etwa ${batch.typicalMegabytes()} MB"+(if (maps==0 && roads>0) " Routingdaten" else ""))
            if (estimated) Text("Auswahl entlang der Luftlinie. Die tatsächliche Route kann abweichen.")
            if (areas.size>batch.size) Text("Zuerst ${batch.size} von ${areas.size} Gebieten. Weitere Pakete einzeln bestätigen.")
            if (running) { Text(progress); LinearProgressIndicator(Modifier.fillMaxWidth()) }
            else if (failed) Text("Download unterbrochen. Fertige Gebiete bleiben gespeichert.",color = bikerColors.error)
        }
    }
}
