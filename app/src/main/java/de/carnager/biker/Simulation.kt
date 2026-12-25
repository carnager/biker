package de.carnager.biker

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import kotlin.math.*

internal class SimulationState : ViewModel() {
    var session by mutableStateOf<Simulation?>(null)
}

// Virtual fixes arrive one second apart at 18 km/h regardless of replay rate.
// No location provider, recorder, service intents or persisted ride state.
internal class Simulation(val original:Ride) {
    var ride by mutableStateOf(original)
        private set
    var rate by mutableIntStateOf(4)
    var paused by mutableStateOf(false)
    var menu by mutableStateOf(false)
    var status by mutableStateOf("")
        private set
    private var nav=Navigator(original.route)
    private var course=CourseTracker()
    private var distance=0.0
    private var clock=0L
    private var completedMeters=0.0
    private var lengths=lengths(original.route)
    private var drift=0
    private var miss:Double?=null
    private var heldCourse=0.0
    private var returnTo=0.0
    private var problem=false
    private var statusUntil=0L
    val needsRoute get()=ride.guidance.reroute && !problem
    val canTest get()=!problem && !needsRoute && !ride.guidance.arrived && miss==null && drift==0

    init { sample() }

    private fun lengths(route:Route)=DoubleArray(route.points.size).apply {
        for(i in 1..lastIndex) this[i]=this[i-1]+route.points[i-1].distance(route.points[i])
    }

    private fun point(m:Double):Position {
        val path=ride.route.points
        if(m<=0) return path.first()
        if(m>=lengths.last()) return path.last()
        val index=lengths.binarySearch(m)
        if(index>=0) return path[index]
        val i=index.inv()
        val t=(m-lengths[i-1])/(lengths[i]-lengths[i-1])
        val a=path[i-1]
        val b=path[i]
        return Position(a.lon+t*(b.lon-a.lon),a.lat+t*(b.lat-a.lat))
    }

    private fun Position.offset(degrees:Double,meters:Double):Position {
        val angle=Math.toRadians(degrees)
        return Position(lon+meters*sin(angle)/(111320*cos(Math.toRadians(lat))),lat+meters*cos(angle)/111250)
    }

    // Do not jump across an unvisited stop, even on a looping route.
    fun nextTurn():Turn? {
        val limit=ride.route.stops.getOrNull(ride.visited)?.index ?: ride.route.points.lastIndex
        return ride.route.turns.firstOrNull {
            it.index<limit && it.arrow!="↑" && lengths[it.index]>distance+1
        }
    }

    private fun seek(m:Double) {
        distance=m
        course=CourseTracker()
        nav=Navigator(ride.route).apply {
            restore(ride.visited,(distance/lengths.last().coerceAtLeast(.01)).coerceIn(0.0,1.0))
            names=this@Simulation.names
        }
        sample()
    }

    fun approach(skip:Boolean) {
        if(!canTest) return
        val turn=nextTurn() ?: return
        val at=lengths[turn.index]
        if(skip) {
            miss=at
            heldCourse=point(at-12).bearingTo(point(at))
            status=str(R.string.sim_straight)
        }
        seek(max(distance,at-if(skip) 15.0 else 55.0))
        paused=false
    }

    fun drift() {
        if(!canTest) return
        drift=6
        status=str(R.string.sim_offset)
        paused=false
    }

    fun advance() {
        if(paused || needsRoute || ride.guidance.arrived || problem) return
        distance+=5.0
        sample()
    }

    private fun sample() {
        clock+=1000
        val at=miss
        val off=at!=null && distance>=at
        var position=if(off) point(at).offset(heldCourse,distance-at) else point(distance)
        val bearing=if(off) heldCourse else point(distance-2).bearingTo(point(distance+2))
        if(drift>0) {
            position=position.offset(bearing+90,18.0)
            drift--
        } else if(at==null && clock>=statusUntil) status=""
        val raw=Fix(position,4.0,clock,bearing,5.0,5.0)
        val fix=raw.copy(bearing=course.update(raw))
        val guidance=nav.update(fix)
        val ridden=completedMeters+distance
        ride=ride.copy(fix=fix,guidance=guidance,visited=nav.visited,fraction=nav.fraction,
            metrics=Metrics(ridden,(ridden*200).toLong(),ride.route.terrain?.climb?.times(nav.fraction)))
        when {
            guidance.arrived -> { paused=true; status=str(R.string.arrived) }
            guidance.needsRoads -> fail(str(R.string.routing_missing))
            guidance.reroute -> status=str(R.string.sim_rerouting)
            off && distance-at>140 -> fail(str(R.string.sim_none))
            at==null && distance>lengths.last()+25 -> fail(str(R.string.sim_end))
        }
    }

    private fun fail(reason:String) {
        status=reason
        problem=true
        paused=true
        returnTo=miss ?: min(distance,lengths.last())
    }

    fun continueOnRoute() {
        if(!problem) return
        miss=null
        drift=0
        problem=false
        status=""
        paused=false
        seek(returnTo)
    }

    val blocked get()=problem

    var names:Map<Int,String> = emptyMap()
        set(value) { field=value; nav.names=value }

    fun rerouted(path:Route?) {
        if(!needsRoute) return
        if(path==null) { fail(str(R.string.sim_no_route)); return }
        completedMeters+=distance
        ride=ride.copy(route=path,visited=0)
        lengths=lengths(path)
        nav=Navigator(path)
        names=emptyMap()
        course=CourseTracker()
        distance=0.0
        drift=0
        miss=null
        status=str(R.string.sim_rerouted)
        statusUntil=clock+12000
        sample()
    }
}
