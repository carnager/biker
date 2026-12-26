package de.carnager.biker

import androidx.annotation.StringRes
import btools.router.OsmNodeNamed
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.searchPastIslands
import btools.router.turns
import btools.router.waypointIndices
import java.io.File
import kotlin.math.*

data class Position(val lon: Double, val lat: Double) : java.io.Serializable {
    val covered get() = Coverage.current.missing(this) == null

    fun waypoint(label: String) = OsmNodeNamed().apply {
        name = label
        ilon = ((lon + 180) * 1e6).roundToInt()
        ilat = ((lat + 90) * 1e6).roundToInt()
    }
}

data class Stop(val index: Int, val place: Place)

data class Route(val points: List<Position>, val meters: Int, val seconds: Int, val turns: List<Turn> = emptyList(),
                 val terrain: Terrain? = null, val via: List<Position> = emptyList(), val stops: List<Stop> = emptyList(), val trackOnly: Boolean = false,
                 val times: List<Float> = emptyList())

enum class Profile(@param:StringRes private val label: Int, @param:StringRes private val about: Int) {
    EVERYDAY(R.string.profile_everyday,R.string.profile_everyday_about),
    DIRECT(R.string.profile_direct,R.string.profile_direct_about),
    RELAXED(R.string.profile_relaxed,R.string.profile_relaxed_about),
    SPORT(R.string.profile_sport,R.string.profile_sport_about);
    val title get() = str(label)
    val description get() = str(about)
}

// Rider and bike figures feed the engine's speed model. The profile must not change them:
// it chooses the way, and Pace learns one factor per bike across all profiles. Rough values, refined by Pace.
enum class Bike(@param:StringRes private val label:Int, @param:StringRes private val about:Int, val mass:Int, val power:Int, val rolling:Double) {
    CITY(R.string.bike_city,R.string.bike_city_about,90,100,.01),
    EBIKE(R.string.bike_ebike,R.string.bike_ebike_about,110,160,.011),
    ROAD(R.string.bike_road,R.string.bike_road_about,85,140,.006),
    GRAVEL(R.string.bike_gravel,R.string.bike_gravel_about,90,115,.011),
    CARGO(R.string.bike_cargo,R.string.bike_cargo_about,150,110,.012);
    val title get()=str(label)
    val description get()=str(about)
    val carriesNothing get()=this==EBIKE || this==CARGO
}

data class Preferences(val flat: Boolean = false, val smooth: Boolean = false, val quiet: Boolean = false,
                       val preferred: List<Position> = emptyList(), val avoided: List<Position> = emptyList(),
                       val blocked: List<Position> = emptyList(), val sections: List<RoadSection> = emptyList(),
                       val bike: Bike = Bike.CITY, val noSteps: Boolean = false)

data class Options(val everyday: Route, val direct: Route, val relaxed: Route, val sport: Route) {
    val distinct get() = everyday.points != direct.points
    operator fun get(profile: Profile) = when (profile) {
        Profile.EVERYDAY -> everyday
        Profile.DIRECT -> direct
        Profile.RELAXED -> relaxed
        Profile.SPORT -> sport
    }

}

// One end lies on ways without a connection to the rest of the network.
internal class Stranded(message:String):IllegalStateException(message)

object Router {
    fun compare(directory: File, start: Position, end: Position, prefs: Preferences = Preferences(), stops: List<Place> = emptyList()): Options {
        val everyday = plan(directory,start,end,Profile.EVERYDAY,prefs,stops)
        return Options(everyday, faster(everyday, candidate(directory,start,end,Profile.DIRECT,prefs,stops)),
            plan(directory,start,end,Profile.RELAXED,prefs,stops), plan(directory,start,end,Profile.SPORT,prefs,stops))
    }

    // The planner publishes one complete route at a time. Reuse an existing
    // everyday result when comparing the direct profile against it.
    fun preview(directory:File, start:Position, end:Position, profile:Profile,
                prefs:Preferences, stops:List<Place>, everyday:Route?):Route =
        if (profile==Profile.DIRECT && everyday!=null)
            faster(everyday,candidate(directory,start,end,profile,prefs,stops))
        else plan(directory,start,end,profile,prefs,stops)

    // Other ways with the same profile, unlike every route in [known]. Stops and round
    // trips already fix the course, so there is nothing to vary.
    internal fun variant(directory:File, start:Position, end:Position, profile:Profile, prefs:Preferences,
                         index:Int, base:Route, known:Collection<Route>):Route? {
        val found=try { calculate(directory,start,end,profile.name.lowercase()+".brf",prefs,alternative=index) }
            catch(_:IllegalStateException) { return null }
        return found.takeIf { it.worthOffering(base,known) }
    }

    private fun faster(a: Route, b: Route) =
        if (b.seconds < a.seconds || b.seconds == a.seconds && b.meters < a.meters) b else a

    fun plan(directory: File, start: Position, end: Position, profile: Profile = Profile.EVERYDAY,
             prefs: Preferences = Preferences(), stops: List<Place> = emptyList(), course: Double? = null): Route {
        fun compute(behind: Position?): Route {
            val chosen = candidate(directory,start,end,profile,prefs,stops,course,behind)
            return if (profile == Profile.DIRECT)
                faster(candidate(directory,start,end,Profile.EVERYDAY,prefs,stops,course,behind),chosen) else chosen
        }
        val route = compute(null)
        if (course == null || !course.isFinite() || route.meters < 180 ||
            route.points.first().distance(start)>20 || stops.firstOrNull()?.position?.distance(start)?.let { it<90 }==true)
            return route
        fun deviation(r:Route):Double {
            val origin=r.points.first()
            val next=r.points.firstOrNull { origin.distance(it)>=18 } ?: return 180.0
            return abs(bearingDelta(course,origin.bearingTo(next)))
        }
        if (deviation(route)<125) return route
        // Some cycle routes have zero turn cost. Try a soft penalty just behind
        // the rider, never a compulsory point projected across a river or railway.
        val angle=Math.toRadians(course)
        val origin=route.points.first()
        val behind=Position(origin.lon-26*sin(angle)/(111320*cos(Math.toRadians(origin.lat))),
            origin.lat-26*cos(angle)/111250)
        val forward=try { compute(behind) } catch (_: IllegalStateException) { return route }
        return if (deviation(forward)<=65 && forward.meters<=route.meters+min(450,route.meters/5) &&
            forward.seconds<=route.seconds+min(120,route.seconds/4) &&
            forward.turns.none { it.arrow=="↶" && origin.distance(forward.points[it.index])<120 })
            forward else route
    }

    private fun candidate(directory: File, start: Position, end: Position, profile: Profile, prefs: Preferences, stops: List<Place>, course: Double? = null, behind: Position? = null): Route {
        val file = profile.name.lowercase()+".brf"
        val baseline = calculate(directory,start,end,file,prefs,stops=stops,course=course,behind=behind)
        val stretches=prefs.sections.filterNot { it.avoid }
        if (prefs.preferred.isEmpty() && stretches.isEmpty()) return baseline
        val measure=PathMeasure(baseline.points)
        val wishes=stretches.flatMap { PathMeasure(it.points).samples(160.0,5) }
        val exclusions=prefs.sections.filter { it.avoid }.map { PathMeasure(it.points) }
        // Try nearby points in route order, regardless of the order they were saved.
        val near = (prefs.preferred+wishes).distinct().filter { it.covered && start.distance(it)>80 && end.distance(it)>80 &&
            exclusions.none { path -> path.nearest(it).gap<35 } &&
            (prefs.avoided + prefs.blocked).none { avoid -> avoid.distance(it)<60 } }
            .map { p -> measure.nearest(p).let { Triple(p,it.along,it.gap) } }
            .filter { it.third in (if(it.first in wishes) 14.0 else 35.0)..800.0 }.sortedBy { it.third }.take(5)
        if (near.isEmpty()) return baseline
        val sequence = near.sortedBy { it.second }.map { it.first }
        val attempts = listOf(sequence,listOf(near.first().first)).distinct()
        for (points in attempts) {
            val via = try { calculate(directory,start,end,file,prefs,points,stops,baseline,course,behind) }
                catch (_: IllegalStateException) { continue }
            val result=PathMeasure(via.points)
            if (via.meters <= baseline.meters*1.2 && via.seconds <= baseline.seconds*1.3 &&
                points.all { p -> result.nearest(p).gap < (if(p in wishes) 14 else 40) } &&
                via.turns.none { it.arrow=="↶" }) return via
        }
        return baseline
    }

    private var lastSwitches: Map<String,String>? = null

    private fun parameters(prefs:Preferences,steps:Boolean):Map<String,String> {
        fun flag(on:Boolean)=if(on) "1" else "0"
        return mapOf("flat" to flag(prefs.flat),"smooth" to flag(prefs.smooth || prefs.bike==Bike.ROAD),
            "quiet" to flag(prefs.quiet),"rugged" to flag(prefs.bike==Bike.GRAVEL && !prefs.smooth),
            "allow_steps" to flag(steps),"bikerPower" to prefs.bike.power.toDouble().toString(),
            "totalMass" to prefs.bike.mass.toString(),"C_r" to prefs.bike.rolling.toString())
    }

    // Prefer a route without stairs. Accept them only where nothing else connects.
    internal fun calculate(directory: File, start: Position, end: Position, file: String,
                           prefs: Preferences = Preferences(), via: List<Position> = emptyList(),
                           stops: List<Place> = emptyList(), baseline: Route? = null, course: Double? = null, behind: Position? = null,
                           alternative: Int = 0): Route {
        fun run(steps:Boolean,patient:Boolean=false)=
            calculate(directory,start,end,file,prefs,via,stops,baseline,course,behind,steps,patient,alternative)
        val avoid=prefs.noSteps || prefs.bike.carriesNothing
        return try {
            if(!avoid) run(true) else try { run(false) } catch(_:IllegalStateException) { run(true) }
        } catch(e:Stranded) {
            // Last resort: connect the nearest way that leads anywhere. Not with a closure,
            // as the route could then begin on its far side. Optional points are just dropped.
            if(prefs.blocked.isNotEmpty() || via.isNotEmpty() || behind!=null || alternative>0) throw e
            if(!avoid) run(true,true) else try { run(false,true) } catch(_:IllegalStateException) { run(true,true) }
        }
    }

    @Synchronized
    private fun calculate(directory: File, start: Position, end: Position, file: String,
                           prefs: Preferences, via: List<Position>, stops: List<Place>, baseline: Route?,
                           course: Double?, behind: Position?, steps: Boolean, patient: Boolean, alternative: Int): Route {
        val roads=Coverage.current.roads
        require(Square.at(start) in roads && Square.at(end) in roads &&
            stops.all { Square.at(it.position) in roads } && (start != end || stops.isNotEmpty()))
        // BRouter 1.7.11 sums the parameter hashes. Swapping two flags can
        // otherwise reuse a compiled profile with different preferences.
        val switches = parameters(prefs,steps)
        if (switches != lastSwitches) {
            btools.router.ProfileCache.setSize(1)
            lastSwitches = switches
        }
        val context = RoutingContext().apply {
            localFunction = File(directory, file).absolutePath
            keyValues = switches
            val zones = (prefs.avoided.map { p ->
                p.waypoint("nogo45").apply { isNogo = true; radius = 45.0; nogoWeight = 12.0 }
            } + prefs.blocked.map { p ->
                p.waypoint("nogo30").apply { isNogo = true; radius = 30.0; nogoWeight = Double.NaN }
            }).toMutableList()
            for(section in prefs.sections.filter { it.avoid }) {
                PathMeasure(section.points).samples(24.0,150).forEach {
                    zones.add(it.waypoint("nogo16").apply { isNogo=true; radius=16.0; nogoWeight=4.0 })
                }
            }
            behind?.let { point ->
                zones.add(point.waypoint("nogo16").apply { isNogo=true; radius=16.0; nogoWeight=24.0 })
            }
            if (zones.isNotEmpty()) nogopoints = zones
            // Apply the observed approach angle as a turn cost on the first edge.
            // One-way restrictions, blocked areas and mandatory stops still apply.
            if (course != null && course.isFinite()) {
                startDirection = normalizeDegrees(course).roundToInt() % 360
                forceUseStartDirection = true
            }
            memoryclass = 64
            if (alternative>0) setAlternativeIdx(alternative)
            turnInstructionMode = 3
        }
        val points = mutableListOf(start.waypoint("from"))
        val measure=baseline?.let { PathMeasure(it.points) }
        val visits = stops.mapIndexed { i, stop ->
            Triple(measure?.lengths?.get(baseline.stops[i].index) ?: i.toDouble(),stop.position,stop)
        } + via.map { p -> Triple(measure!!.nearest(p).along,p,null) }
        val ordered = visits.sortedBy { it.first }
        ordered.forEachIndexed { index, visit -> points.add(visit.second.waypoint("via${index+1}")) }
        points.add(end.waypoint("to"))
        val engine = RoutingEngine(null, null, directory, points, context)
        engine.quite = true
        if(patient) engine.searchPastIslands()
        engine.doRun(30_000)
        engine.errorMessage?.let { message ->
            throw if("island" in message || "no track found" in message) Stranded(message) else IllegalStateException(message)
        }
        val track = checkNotNull(engine.foundTrack)
        check(track.nodes.size >= 2 && track.distance > 0)
        val path = track.nodes.map { Position(it.iLon / 1e6 - 180, it.iLat / 1e6 - 90) }
        // The engine may ignore a no-go circle containing an endpoint.
        check(prefs.blocked.none { path.intersectsBlock(it) })
        val scheduled = if (stops.isEmpty()) emptyList() else {
            val indices = track.waypointIndices()
            check(indices.size == ordered.size+2)
            ordered.mapIndexedNotNull { i, visit ->
                visit.third?.let { Stop(indices[i+1],it) }
            }.also { list ->
                check(list.all { it.index in 1 until path.lastIndex } && list.zipWithNext().all { it.first.index < it.second.index })
            }
        }
        return Route(path,
            track.distance, track.nodes.last().time.roundToInt(), track.turns(), track.terrain(path), via, scheduled,
            times=track.nodes.map { it.time.toFloat() }
        )
    }
}
