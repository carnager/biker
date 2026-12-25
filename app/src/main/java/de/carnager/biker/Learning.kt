package de.carnager.biker

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray

internal fun RoadSection.json()=JSONArray().put(avoid).put(learned).put(
    JSONArray(points.map { JSONArray().put(it.lon).put(it.lat) }))
internal fun JSONArray.section():RoadSection {
    val path=getJSONArray(2)
    return RoadSection(List(path.length()) {
        val coords=path.getJSONArray(it)
        Position(coords.getDouble(0),coords.getDouble(1))
    },getBoolean(0),getBoolean(1))
}

internal data class Suggestion(val section:RoadSection,val count:Int,val lastRide:String,val dismissed:Boolean=false) {
    fun matches(other:RoadSection):Boolean {
        if(section.avoid!=other.avoid) return false
        val path=PathMeasure(other.points)
        val samples=PathMeasure(section.points).samples(30.0,6)
        return samples.count { path.nearest(it).gap<16 }*3>=samples.size*2
    }
}

internal fun List<Suggestion>.observe(section:RoadSection,rideId:String):List<Suggestion> {
    val old=firstOrNull { it.matches(section) }
    if(old!=null && (old.dismissed || old.lastRide==rideId)) return this
    val item=Suggestion(old?.section ?: section,(old?.count ?: 0)+1,rideId)
    return (listOf(item)+filterNot { it===old }).take(80)
}

internal class Learning(context:Context) {
    private val store=context.getSharedPreferences("route-learning",0)
    var enabled:Boolean
        get()=store.getBoolean("on",false)
        set(value) {
            store.edit {
                putBoolean("on",value)
                if(!value) remove("examples")
            }
        }
    fun read():List<Suggestion> {
        val data=JSONArray(store.getString("examples","[]"))
        return List(data.length()) {
            val row=data.getJSONArray(it)
            Suggestion(row.getJSONArray(0).section(),row.getInt(1),row.getString(2),row.getBoolean(3))
        }
    }
    private fun save(items:List<Suggestion>) {
        val value=JSONArray(items.map { JSONArray().put(it.section.json()).put(it.count).put(it.lastRide).put(it.dismissed) })
        store.edit { putString("examples",value.toString()) }
    }
    fun dismiss(item:Suggestion) = save(read().map { if(it==item) it.copy(dismissed=true) else it })
    fun record(pair:List<RoadSection>,key:String) {
        if(enabled) save(pair.fold(read()) { result,section -> result.observe(section,key) })
    }
}

// Compare short pieces of the two planned geometries only after the new
// route was actually followed. Never persist raw positions or timestamps.
internal class Deviation {
    private var pending:List<RoadSection> = emptyList()
    private var matches=0
    fun reset() { pending=emptyList(); matches=0 }
    fun start(old:Ride,new:Route) {
        reset()
        val before=PathMeasure(old.route.points)
        val after=PathMeasure(new.points)
        val offset=before.total*old.fraction
        if(old.fraction<=0 || before.total-offset<200 || after.total<200) return
        val skipped=before.slice(offset+15,offset+175)
        val taken=after.slice(0.0,160.0)
        if(PathMeasure(taken).samples(30.0,6).count { before.nearest(it).gap>25 }<4) return
        pending=listOf(RoadSection(taken,false,true),RoadSection(skipped,true,true))
    }
    fun match(ride:Ride):List<RoadSection> {
        if(pending.isEmpty()) return emptyList()
        val fix=ride.fix
        if(fix==null || fix.accuracy>12 || ride.guidance.remaining==null || ride.updating) {
            reset()
            return emptyList()
        }
        if((fix.speed ?: 2.0)>=1.2) matches++
        val meters=ride.fraction*ride.route.meters
        if(meters>220) reset()
        if(matches<5 || meters<125) return emptyList()
        return pending.also { reset() }
    }
}
