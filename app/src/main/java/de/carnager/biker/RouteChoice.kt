package de.carnager.biker

import java.util.Locale
import kotlin.math.*

internal fun planOrder(selected: Profile) = listOf(selected) + Profile.entries.filter { it != selected }

// Only Sport uses a different rider power in the bundled routing profiles.
internal val Profile.watts get() = if (this==Profile.SPORT) 165 else 100
internal val Route.minutes get() = (seconds*Pace.factor/60.0).roundToInt().coerceAtLeast(1)
// Share of the route away from noticeable car traffic.
internal val Route.calmShare get() = terrain?.takeIf { it.comfort.isNotEmpty() }?.let {
    (100.0*it.calmMeters/meters.coerceAtLeast(1)).roundToInt().coerceAtMost(100)
}
internal val Route.cycleShare get() = terrain?.let { (100.0*it.cycleMeters/meters.coerceAtLeast(1)).roundToInt() }

internal fun routeLength(m:Int) =
    if(m<1000) "$m m" else String.format(Locale.GERMANY,"%.1f km",m/1000.0)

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
            val time=if (choice.watts==selected.watts) (base.seconds-r.seconds)/60.0 else 0.0
            choice to time + (base.meters-r.meters)/650.0 + roads + climb/12.0
        }.filter { it.second>=1.0 }.maxByOrNull { it.second }?.first
}

internal fun Route.changesFrom(base:Route, profile:Profile, selected:Profile):String {
    val time=minutes-base.minutes
    val details=mutableListOf<String>()
    val a=base.terrain
    val b=terrain
    if(a!=null && b!=null) {
        val road=b.majorMeters-a.majorMeters
        if(abs(road)>=50) details += routeLength(abs(road)) +
            if(road<0) " weniger Hauptstraße" else " mehr Hauptstraße"
        if(a.climb!=null && b.climb!=null) {
            val rise=b.climb-a.climb
            if(abs(rise)>=5) details += "${abs(rise)} m " + if(rise<0) "weniger Anstieg" else "mehr Anstieg"
        }
        val gravel=(b.surfaces[SurfaceKind.GRAVEL] ?: 0)-(a.surfaces[SurfaceKind.GRAVEL] ?: 0)
        if(abs(gravel)>=100) details += routeLength(abs(gravel)) +
            if(gravel<0) " weniger Naturwege" else " mehr Naturwege"
        val bikes=cycleShare!!-base.cycleShare!!
        if(abs(bikes)>=5) details += "${cycleShare} % Radwege"
    }
    if(details.isEmpty() && abs(meters-base.meters)>=40)
        details += routeLength(abs(meters-base.meters)) + if(meters<base.meters) " kürzer" else " länger"
    val duration=when {
        profile.watts!=selected.watts -> "$minutes Min. bei ${profile.watts} W"
        time>0 -> "+$time Min."
        time<0 -> "−${-time} Min."
        else -> "Ähnliche Fahrzeit"
    }
    return (listOf(duration)+details.take(2)).joinToString(" · ")
}
