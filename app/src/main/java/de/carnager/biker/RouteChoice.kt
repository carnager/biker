package de.carnager.biker

import kotlin.math.*

internal fun planOrder(selected: Profile) = listOf(selected) + Profile.entries.filter { it != selected }

internal val Route.minutes get() = (seconds*Pace.factor/60.0).roundToInt().coerceAtLeast(1)
// Share of the route away from noticeable car traffic.
internal val Route.calmShare get() = terrain?.takeIf { it.comfort.isNotEmpty() }?.let {
    (100.0*it.calmMeters/meters.coerceAtLeast(1)).roundToInt().coerceAtMost(100)
}
internal val Route.cycleShare get() = terrain?.let { (100.0*it.cycleMeters/meters.coerceAtLeast(1)).roundToInt() }

// A route on the map: a profile's own or another way with the same profile.
internal data class Pick(val profile:Profile,val variant:Route?=null)

internal fun variantTitle(index:Int,count:Int)=if(count<2) str(R.string.alternative) else str(R.string.alternative_n,index+1)

internal val Route.busyMeters get() = terrain?.comfort?.withIndex()?.filter { it.value==Comfort.BUSY }
    ?.sumOf { (i,_) -> points[i].distance(points[i+1]) } ?: 0.0

// Share of this route that runs along the other one. A path beside the road is the same way.
internal fun Route.sharedWith(other:Route):Double {
    val path=PathMeasure(other.points)
    val samples=PathMeasure(points).samples(50.0,250)
    return samples.count { path.nearest(it).gap<35 }.toDouble()/samples.size
}

// The engine only promises another way. Offer it if someone could sensibly prefer it.
internal fun Route.worthOffering(base:Route,known:Collection<Route>)=
    seconds<=base.seconds*1.25 && meters<=base.meters*1.25 && turns.none { it.arrow=="↶" } &&
        busyMeters<=base.busyMeters+meters*.1 && (terrain?.stairs ?: 0)<=(base.terrain?.stairs ?: 0) &&
        known.all { sharedWith(it)<.6 }

// The route begins and ends on a road. Say so when that is far from the chosen point.
internal fun Route.accessHint(start:Position,end:Position):String? {
    fun text(id:Int,gap:Double)=if(gap<75) null else str(id,routeLength((gap/10).roundToInt()*10))
    return text(R.string.ends_before,points.last().distance(end)) ?: text(R.string.starts_away,points.first().distance(start))
}

internal fun routeLength(m:Int) =
    if(m<1000) "$m m" else "${decimal(m/1000.0)} km"

internal fun Route.differsFrom(base:Route):Boolean {
    if (points==base.points) return false
    val a=base.terrain
    val b=terrain
    if (abs(base.meters-meters)>=40 || a==null || b==null) return true
    if (a.climb!=null && b.climb!=null && abs(a.climb-b.climb)>=5) return true
    return abs(a.majorMeters-b.majorMeters)>=50 || abs(base.cycleShare!!-cycleShare!!)>=5 ||
        SurfaceKind.entries.any { abs((a.surfaces[it] ?: 0)-(b.surfaces[it] ?: 0))>=100 }
}

// Score the benefit of the change, never the number of points that happen to differ.
// Use cycleway share so an extra kilometre of detour is not a benefit in itself.
internal fun Map<Profile,Route>.bestAlternative(selected:Profile):Profile? {
    val base = this[selected] ?: return null
    return entries.filter { it.key!=selected && it.value.differsFrom(base) }
        .map { (choice,r) ->
            val a=base.terrain
            val b=r.terrain
            val climb=if (a?.climb!=null && b?.climb!=null) a.climb-b.climb else 0
            val roads=if (a!=null && b!=null) (a.majorMeters-b.majorMeters)/200.0 +
                (r.cycleShare!!-base.cycleShare!!)/10.0 else 0.0
            val time=(base.seconds-r.seconds)/60.0
            choice to time + (base.meters-r.meters)/650.0 + roads + climb/12.0
        }.filter { it.second>=1.0 }.maxByOrNull { it.second }?.first
}

internal fun Route.changesFrom(base:Route):String {
    val time=minutes-base.minutes
    val details=mutableListOf<String>()
    val a=base.terrain
    val b=terrain
    if(a!=null && b!=null) {
        val road=b.majorMeters-a.majorMeters
        if(abs(road)>=50) details += str(if(road<0) R.string.less_main_road else R.string.more_main_road,routeLength(abs(road)))
        if(a.climb!=null && b.climb!=null) {
            val rise=b.climb-a.climb
            if(abs(rise)>=5) details += str(if(rise<0) R.string.less_climb else R.string.more_climb,"${abs(rise)} m")
        }
        val gravel=(b.surfaces[SurfaceKind.GRAVEL] ?: 0)-(a.surfaces[SurfaceKind.GRAVEL] ?: 0)
        if(abs(gravel)>=100) details += str(if(gravel<0) R.string.less_gravel else R.string.more_gravel,routeLength(abs(gravel)))
        val bikes=cycleShare!!-base.cycleShare!!
        if(abs(bikes)>=5) details += str(R.string.cycle_share,cycleShare)
    }
    if(details.isEmpty() && abs(meters-base.meters)>=40)
        details += str(if(meters<base.meters) R.string.shorter else R.string.longer,routeLength(abs(meters-base.meters)))
    val duration=when {
        time>0 -> "+"+str(R.string.minutes,time)
        time<0 -> "−"+str(R.string.minutes,-time)
        else -> str(R.string.similar_time)
    }
    return (listOf(duration)+details.take(2)).joinToString(" · ")
}
