package de.carnager.biker

import kotlin.math.*

data class Metrics(val meters:Double=0.0,val millis:Long=0,val ascent:Double?=null)

internal class Meter(initial:Metrics) {
    var value=initial
        private set
    private var anchor:Fix?=null
    private var last:Long?=null
    private var altitude:Double?=null
    fun reset() { anchor=null; last=null; altitude=null }
    fun update(fix:Fix) {
        if(fix.accuracy !in 0.0..25.0) { reset(); return }
        val dt=last?.let { fix.time-it } ?: 0
        if(dt<0) return
        last=fix.time
        if(dt>10000) { anchor=null; altitude=null }
        else value=value.copy(millis=value.millis+dt)
        val old=anchor
        if(old==null || (fix.speed ?: 2.0)<.8) {
            anchor=fix
            altitude=fix.elevation ?: altitude
            return
        }
        val meters=old.position.distance(fix.position)
        if(meters<max(3.0,fix.accuracy*.65)) return
        anchor=fix
        if(meters>25*(fix.time-old.time)/1000.0+5) { altitude=null; return }
        var climb=value.ascent
        fix.elevation?.let { h ->
            if(climb==null) climb=0.0
            val change=h-(altitude ?: h)
            if(altitude==null || abs(change)>=5) {
                if(change in 5.0..35.0) climb=climb+change
                altitude=h
            }
        }
        value=Metrics(value.meters+meters,value.millis,climb)
    }
}

internal fun pulse(guide:Guidance):LongArray? {
    if(guide.announcement==null || !guide.act && guide.text!=guide.announcement) return null
    return when(guide.arrow) {
        "←","↖","↙" -> longArrayOf(0,350)
        "→","↗","↘" -> longArrayOf(0,145,120,145)
        "↶","⟳" -> longArrayOf(0,150,100,150,100,150)
        else -> null
    }
}
