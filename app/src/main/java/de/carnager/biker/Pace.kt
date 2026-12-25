package de.carnager.biker

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit

// Learns one number per bike: how the rider's real time compares with the
// engine's estimate. No positions or individual rides are stored.
internal object Pace {
    // Observable, so shown times follow a change of bike.
    var factor by mutableDoubleStateOf(1.0)
        private set
    private fun prefs(context:Context)=context.getSharedPreferences("pace",0)
    fun load(context:Context,bike:Bike) {
        factor=prefs(context).getFloat(bike.name,1f).toDouble().coerceIn(.5,2.0)
    }
    fun learn(context:Context,bike:Bike,meter:PaceMeter) {
        val next=meter.settled(factor) ?: return
        factor=next
        prefs(context).edit { putFloat(bike.name,next.toFloat()) }
    }
    fun reset(context:Context,bike:Bike) {
        prefs(context).edit { remove(bike.name) }
        factor=1.0
    }
}

internal class PaceMeter {
    private var predicted=0.0
    private var actual=0.0
    private var lastLeft:Int?=null
    private var lastTime=0L
    fun update(guide:Guidance,time:Long) {
        val left=guide.seconds
        val before=lastLeft
        if(left!=null && before!=null && time>lastTime && time-lastTime<=10_000 && before-left in 0..60) {
            predicted+=before-left
            actual+=(time-lastTime)/1000.0
        }
        lastLeft=left
        lastTime=time
    }
    fun reset() { lastLeft=null }
    // Trust this ride more the longer it lasts.
    fun live(base:Double):Double {
        if(predicted<180) return base
        val weight=(predicted/2400).coerceAtMost(.7)
        return (base*(1-weight)+actual/predicted*weight).coerceIn(.5,2.5)
    }
    fun settled(base:Double):Double? =
        if(predicted<300) null else (base*.7+actual/predicted*.3).coerceIn(.5,2.0)
}
