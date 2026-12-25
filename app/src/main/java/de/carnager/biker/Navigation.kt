package de.carnager.biker

import kotlin.math.*

// Never send a rider back for a shaping point that is behind or beside them.
internal fun List<Place>.withoutPassed(from:Position,end:Position):List<Place> {
    var rest=this
    while(rest.firstOrNull()?.name==ROUTE_POINT) {
        val point=rest.first().position
        val next=rest.getOrNull(1)?.position ?: end
        if(from.distance(point)>300 && from.distance(next)>point.distance(next)) break
        rest=rest.drop(1)
    }
    return rest
}

// The code is "@key" for an instruction from the router, or plain text.
data class Turn(val index: Int, val arrow: String, val code: String) {
    val text get() = when(code) {
        "@straight" -> str(R.string.turn_straight)
        "@left" -> str(R.string.turn_left)
        "@slight_left" -> str(R.string.turn_slight_left)
        "@sharp_left" -> str(R.string.turn_sharp_left)
        "@right" -> str(R.string.turn_right)
        "@slight_right" -> str(R.string.turn_slight_right)
        "@sharp_right" -> str(R.string.turn_sharp_right)
        "@keep_left" -> str(R.string.turn_keep_left)
        "@keep_right" -> str(R.string.turn_keep_right)
        "@exit_left" -> str(R.string.turn_exit_left)
        "@exit_right" -> str(R.string.turn_exit_right)
        "@u_turn" -> str(R.string.turn_u_turn)
        "@roundabout" -> str(R.string.turn_roundabout)
        else -> if(code.startsWith("@roundabout:")) roundaboutExit(code.substringAfter(':').toIntOrNull() ?: 1) else code
    }
}
// Ordinals differ too much between languages for a pattern with a number in it.
private fun roundaboutExit(n:Int) = words(R.array.roundabout_exits).let { exits ->
    exits.getOrNull(n-1) ?: str(R.string.turn_roundabout_exit,n)
}
// Shaping points steer a route but are not places where the rider wants to stop.
const val ROUTE_POINT = "Routenpunkt"
internal val Stop.silent get() = place.name == ROUTE_POINT
data class Fix(val position: Position, val accuracy: Double, val time: Long, val bearing: Double? = null,
               val speed:Double?=null, val bearingAccuracy:Double?=null,val elevation:Double?=null)
data class Guidance(
    val text: String, val arrow: String = "", val distance: Int? = null,
    val remaining: Int? = null, val reroute: Boolean = false, val arrived: Boolean = false,
    val announcement: String? = null,
    val then:Turn?=null, val thenMeters:Int?=null, val needsRoads:Boolean=false,
    val street:String?=null, val seconds:Int?=null, val act:Boolean=false,
    // Last confirmed guidance. Shown greyed out and never spoken while unsure.
    val held:Guidance?=null
)

internal fun onto(turn:String,street:String?)=if(street==null) turn else str(R.string.turn_onto,turn,street)

internal fun spokenDistance(m:Int) = if(m>=1000) {
    val tenths=(m/100.0).roundToInt()
    if(tenths==10) str(R.string.one_kilometre)
    else str(R.string.kilometres,if(tenths%10==0) "${tenths/10}" else decimal(tenths/10.0))
} else str(R.string.metres,(m/10.0).roundToInt()*10)

private fun Position.longitudeScale() = 111320 * cos(Math.toRadians(lat))
fun Position.distance(other: Position) = hypot((lon-other.lon)*longitudeScale(), (lat-other.lat)*111250)

class Navigator(private val route: Route, private val routedFrom: Position? = null, private val destination: Position? = null) {
    private val points = route.points
    private val lengths = DoubleArray(points.size).apply {
        for (i in 1..points.lastIndex) this[i] = this[i-1] + points[i-1].distance(points[i])
    }
    // MapLibre line-progress uses projected rather than ground distance.
    private val projected=DoubleArray(points.size).apply {
        for(i in 1..points.lastIndex) this[i]=this[i-1]+(lengths[i]-lengths[i-1]) /
            cos(Math.toRadians(points[i-1].lat)).coerceAtLeast(.01)
    }
    var fraction=0.0
        private set
    // A checkpoint is a tie-breaker at crossings. The first fresh fix still
    // searches the whole remaining leg, even after a long interruption.
    private var resumeHint:Double?=null
    fun restore(completed:Int, savedFraction:Double) {
        require(completed in 0..route.stops.size && savedFraction in 0.0..1.0)
        visited=completed
        fraction=savedFraction
        resumeHint=savedFraction*lengths.last()
    }
    @Volatile var names:Map<Int,String> = emptyMap()
    private var last:Guidance?=null
    private fun unsure(text:String, remaining:Int?=null, reroute:Boolean=false, needsRoads:Boolean=false) =
        Guidance(text,remaining=remaining,reroute=reroute,needsRoads=needsRoads,held=last)
    // The route ends on a road. The rider may stop in the yard beside it and never
    // step onto that road, or have come another way.
    private fun besideDestination(fix:Fix, fresh:Boolean):Boolean {
        val gap=min(fix.position.distance(points.last()),destination?.distance(fix.position) ?: Double.MAX_VALUE)
        // Calculated within a few metres of the destination: no road is left to follow.
        if(fresh && lengths.last()<=25 && gap<=30) return true
        val standing=fix.speed!=null && fix.speed<1.2 && fix.accuracy<=15
        // A round trip has not arrived while its shaping points are still ahead.
        val round=points.first().distance(points.last())<200
        return standing && gap<=25 && (!round || visited==route.stops.size)
    }
    private fun arrival() =
        Guidance(str(R.string.arrived), "✓", remaining = 0, arrived = true, announcement = str(R.string.arrived))
    // The engine knows how long every climb takes. Average speed does not.
    private fun secondsLeft(edge:Int,t:Double,left:Double):Int? {
        if(route.trackOnly || route.seconds<=0) return null
        val times=route.times
        if(times.size!=points.size) return (route.seconds*left/lengths.last().coerceAtLeast(1.0)).roundToInt()
        return (times.last()-times[edge-1]-t*(times[edge]-times[edge-1])).roundToInt().coerceAtLeast(0)
    }
    private var grouped=-1
    private var speed:Double?=null
    private var progress: Double? = null
    private var offStart: Fix? = null
    private var misses = 0
    private var lastTime = -1L
    private var lastMatch = -1L
    var visited = 0
        private set
    private var announced = -1
    private var stage = 0

    fun lost(): Guidance {
        offStart = null
        misses = 0
        return unsure(str(R.string.gps_wait_exact))
    }

    fun update(fix: Fix): Guidance {
        if (fix.time - lastTime > 6000) { lost(); speed=null }
        lastTime = fix.time
        if (fix.accuracy !in 0.0..25.0) return lost()
        fix.speed?.takeIf { it in 1.0..25.0 }?.let { sample ->
            speed=speed?.let { it*.6+sample*.4 } ?: sample
        }
        val tolerance = max(14.0, fix.accuracy * 1.6)
        var nearest = Double.POSITIVE_INFINITY
        var best = Double.POSITIVE_INFINITY
        var along = 0.0
        var matchedFraction=fraction
        val prev = progress
        val nextStop = route.stops.getOrNull(visited)
        val first = route.stops.getOrNull(visited-1)?.index ?: 0
        val nextPause=route.stops.drop(visited).firstOrNull { !it.silent }
        // A loop starts where it ends. Search only its first leg until matched.
        val limit=(if(prev==null) nextStop else nextPause)?.index ?: points.lastIndex
        var edge=1
        var edgeT=0.0
        val window=40+(fix.time-lastMatch)*.018
        // Include both boundary segments. Lost matches expand the search naturally.
        fun indexAt(distance:Double):Int {
            val result=lengths.binarySearch(distance)
            return if(result<0) result.inv() else result
        }
        val from=if(prev==null || route.trackOnly) first+1 else max(first+1,indexAt(prev-window)-1)
        val until=if(prev==null || route.trackOnly) limit else min(limit,indexAt(prev+window)+1)
        for (i in from..until) {
            val length = lengths[i] - lengths[i-1]
            if (length < 0.01) continue
            val a = points[i-1]
            val dx = (points[i].lon-a.lon)*a.longitudeScale()
            val dy = (points[i].lat-a.lat)*111250
            val x = (fix.position.lon-a.lon)*a.longitudeScale()
            val y = (fix.position.lat-a.lat)*111250
            val t = ((x*dx+y*dy)/(length*length)).coerceIn(0.0, 1.0)
            val lateral = hypot(x-t*dx, y-t*dy)
            nearest = min(nearest,lateral)
            if (lateral > tolerance) continue
            val candidate = lengths[i-1] + t*length
            val gap = if (prev == null) 0.0 else abs(candidate-prev)
            if (gap > window) continue
            val direction = fix.bearing?.let { cos(Math.toRadians(it)-atan2(dx,dy)) } ?: 1.0
            // Do not walk progress backwards one fix at a time during a U-turn.
            if (!route.trackOnly && direction < -0.75 && prev != null && candidate < prev-2) continue
            val hint=resumeHint?.let { min(8.0,abs(candidate-it)*.1) } ?: 0.0
            val score = lateral + gap*0.12 + (1-direction)*6 + hint
            if (score < best) {
                best = score
                along = candidate
                edge=i
                edgeT=t
                matchedFraction=(projected[i-1]+t*(projected[i]-projected[i-1]))/projected.last().coerceAtLeast(.01)
            }
        }
        if (!best.isFinite()) {
            if (route.trackOnly) {
                progress=null
                return Guidance(if (nearest.isFinite() && nearest>tolerance)
                    str(R.string.off_track,nearest.roundToInt()) else str(R.string.track_searching))
            }
            if (nextPause == null && besideDestination(fix, prev == null)) {
                visited = route.stops.size
                return arrival()
            }
            // BRouter snaps the requested origin to the next routable edge.
            // Repeating the request from the same courtyard cannot improve that match.
            if (prev == null && routedFrom != null && fix.position.distance(routedFrom) < 18) {
                val gap = fix.position.distance(points.first()).roundToInt()
                return Guidance(str(R.string.to_route_start,gap), remaining = route.meters)
            }
            if(Square.at(fix.position) !in Coverage.current.roads) {
                offStart=null
                misses=0
                return unsure(str(R.string.off_route_no_data),needsRoads=true)
            }
            // Isolated jumps and drift at a light must not restart guidance.
            // A small parallel offset needs longer evidence than a clear departure.
            if (fix.speed != null && fix.speed < 1.2) {
                offStart = null
                misses = 0
            }
            val origin = offStart ?: fix.also { offStart = it }
            misses++
            val elapsed = fix.time - origin.time
            val distance = origin.position.distance(fix.position)
            val accuracy = max(origin.accuracy, fix.accuracy)
            val reversing = nearest <= tolerance && fix.bearing != null && prev != null
            val ambiguous = !reversing && nearest < max(28.0,accuracy*2.5)
            val moving = distance >= max(if (ambiguous) 30.0 else 12.0,accuracy*2)
            val confirmed = misses >= 3 && moving && elapsed >= (if (ambiguous) 10000L else 4000L)
            return unsure(str(R.string.checking_route), reroute = confirmed)
        }
        resumeHint=null
        lastMatch = fix.time
        misses = 0
        offStart = null
        progress = along
        fraction=matchedFraction.coerceIn(0.0,1.0)
        val left = (lengths.last()-along).roundToInt()
        while (route.stops.getOrNull(visited)?.let { it.silent && lengths[it.index]-along<=5 }==true) visited++
        val seconds=secondsLeft(edge,edgeT,lengths.last()-along)
        if (nextPause != null && route.stops[visited]===nextPause && lengths[nextPause.index]-along <= 18 &&
            fix.position.distance(points[nextPause.index]) <= 22) {
            visited++
            return Guidance(str(R.string.stop_reached), "✓", remaining=left, seconds=seconds, announcement=str(R.string.stop_reached))
        }
        if (visited == route.stops.size && left <= 15 && fix.position.distance(points.last()) <= 18)
            return arrival()
        if (route.trackOnly) return Guidance(str(R.string.follow_track),remaining=left)
        val turn = route.turns.firstOrNull { it.index > first && lengths[it.index] >= along-4 &&
            (nextPause == null || it.index < nextPause.index) }
            ?: nextPause?.let { Turn(it.index, "◆", str(R.string.stop_at,it.place.title)) }
            ?: Turn(points.lastIndex, "◎", str(R.string.destination))
        val meters = (lengths[turn.index]-along).roundToInt().coerceAtLeast(0)
        val prepare=speed?.let { (it*14).roundToInt().coerceIn(45,180) } ?: 100
        val act=speed?.let { (it*4).roundToInt().coerceIn(14,48) } ?: 23
        val following=if(meters<=prepare) route.turns.firstOrNull {
            it.index>turn.index && (nextPause==null || it.index<nextPause.index) &&
                lengths[it.index]-lengths[turn.index]<=max(70,prepare)
        } else null
        val level = when { meters <= act -> 2; meters <= prepare -> 1; else -> 0 }
        val street=names[turn.index]
        val instruction=onto(turn.text,street)
        var ahead:String?=null
        if (turn.index > announced) {
            if(announced>=0 && meters>=1000) ahead=str(R.string.follow_road,spokenDistance(meters))
            announced = turn.index
            // This turn was already announced together with the previous one.
            stage = if(turn.index==grouped) 1 else 0
        }
        val gap=following?.let { lengths[it.index]-lengths[turn.index] }
        val speech = if (turn.index == announced && level > stage) {
            stage = level
            when {
                level == 1 -> str(R.string.turn_in,(meters/10.0).roundToInt()*10,instruction,instruction.replaceFirstChar(Char::lowercase))
                turn.arrow == "◎" -> null
                gap != null && gap <= max(35.0,(speed ?: 5.0)*6) -> {
                    grouped=following.index
                    str(R.string.turn_then,instruction,following.text.replaceFirstChar(Char::lowercase))
                }
                else -> instruction
            }
        } else ahead
        return Guidance(turn.text, turn.arrow, meters, left, announcement = speech,then=following,
            thenMeters=gap?.roundToInt(),street=street,seconds=seconds,act=speech!=null && speech!==ahead && level==2)
            .also { last=it.copy(announcement=null) }
    }
}

internal fun List<Position>.intersectsBlock(center: Position): Boolean {
    val scale = center.longitudeScale()
    for (i in 1 until size) {
        val x = (this[i-1].lon-center.lon)*scale
        val y = (this[i-1].lat-center.lat)*111250
        val dx = (this[i].lon-this[i-1].lon)*scale
        val dy = (this[i].lat-this[i-1].lat)*111250
        val t = (-(x*dx+y*dy)/(dx*dx+dy*dy).coerceAtLeast(.001)).coerceIn(0.0,1.0)
        if (hypot(x+dx*t,y+dy*t)<30) return true
    }
    return false
}
