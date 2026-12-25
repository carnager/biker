package de.carnager.biker

import kotlin.math.*

internal fun normalizeDegrees(angle:Double) = ((angle%360)+360)%360
internal fun bearingDelta(from:Double,to:Double) = normalizeDegrees(to-from+180)-180

internal fun Position.bearingTo(other:Position):Double {
    val dx=bearingDelta(lon,other.lon)*cos(Math.toRadians((lat+other.lat)/2))
    return normalizeDegrees(Math.toDegrees(atan2(dx,other.lat-lat)))
}

// Only movement turns the map. Phone orientation is a separate, optional marker.
internal class CourseTracker {
    private var anchor:Fix?=null
    private var course:Double?=null
    private var lastMoving:Long?=null
    private var pending:Double?=null
    private var moving=false

    fun update(fix:Fix):Double? {
        if(fix.accuracy !in 0.0..25.0) return null
        val prev=anchor
        if(prev!=null && fix.time<=prev.time) return null
        val expired=lastMoving?.let { fix.time-it>12000 }==true
        if(expired) { course=null; moving=false;pending=null }
        val dt=prev?.let { (fix.time-it.time)/1000.0 } ?: 0.0
        val distance=prev?.position?.distance(fix.position) ?: 0.0
        val displaced=prev!=null && dt in 0.5..10.0 &&
            distance>=max(7.0,1.35*(prev.accuracy+fix.accuracy)) && distance/dt in 1.4..25.0
        if(prev==null || displaced || dt>10.0) anchor=fix
        val speed=fix.speed
        if(speed!=null && speed < (if(moving) 1.2 else 2.0)) {
            moving=false
            pending=null
            anchor=fix
            return null
        }
        val reported=fix.bearing?.takeIf { it.isFinite() && fix.accuracy<=18.0 &&
            (fix.bearingAccuracy==null || fix.bearingAccuracy in 0.0..28.0) }
        val next=when {
            reported!=null && (speed!=null || displaced) -> normalizeDegrees(reported)
            displaced -> prev!!.position.bearingTo(fix.position)
            else -> return course?.takeIf { moving && lastMoving?.let { fix.time-it<=5000 }==true }
        }
        val previous=course
        val delta=previous?.let { bearingDelta(it,next) } ?: 0.0
        if(abs(delta)>115 && pending?.let { abs(bearingDelta(it,next))<35 }!=true) {
            pending=next
            return null
        }
        pending=null
        moving=true
        lastMoving=fix.time
        course=when {
            previous==null || abs(delta)>115 -> next
            abs(delta)<3 -> previous
            else -> smoothBearing(previous,next)
        }
        return course
    }
}

// Columns of the device-to-world matrix, with display rotation in quarter turns.
// Equivalent to Android's axis remap followed by projection on geographic north.
internal fun screenHeading(matrix:FloatArray, rotation:Int, declination:Float):Double? {
    val axis=if(rotation%2==0) 1 else 0
    val sign=if(rotation==2 || rotation==3) -1 else 1
    val east=matrix[axis]*sign
    val north=matrix[axis+3]*sign
    if(!east.isFinite() || !north.isFinite() || hypot(east,north)<.33f) return null
    return normalizeDegrees(Math.toDegrees(atan2(east.toDouble(),north.toDouble()))+declination)
}
