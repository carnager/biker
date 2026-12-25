package de.carnager.biker

import androidx.annotation.StringRes
import java.time.Instant
import java.time.ZoneOffset
import kotlin.math.*

enum class Lighting(@param:StringRes private val label: Int) {
    AUTO(R.string.automatic), DAY(R.string.day), NIGHT(R.string.night);
    val title get() = str(label)
}

// Approximate solar altitude from UTC and position, independent of the phone's time zone.
fun isNight(p: Position, instant: Instant): Boolean {
    val utc = instant.atZone(ZoneOffset.UTC)
    val hour = utc.hour + utc.minute/60.0
    val phase = 2*PI/utc.toLocalDate().lengthOfYear() * (utc.dayOfYear-1+(hour-12)/24)
    val declination = 0.006918 - 0.399912*cos(phase) + 0.070257*sin(phase) -
        0.006758*cos(2*phase) + 0.000907*sin(2*phase) - 0.002697*cos(3*phase) + 0.00148*sin(3*phase)
    val correction = 229.18*(0.000075+0.001868*cos(phase)-0.032077*sin(phase)-
        0.014615*cos(2*phase)-0.040849*sin(2*phase))
    val angle = Math.toRadians(15*(hour-12)+p.lon+correction/4)
    val lat = Math.toRadians(p.lat)
    return sin(lat)*sin(declination)+cos(lat)*cos(declination)*cos(angle) < sin(Math.toRadians(-3.0))
}

fun rideZoom(distance: Int?): Double = when {
    distance == null -> 16.0
    distance <= 35 -> 17.8
    distance >= 450 -> 15.65
    else -> 17.8 - 2.15 * ln(distance/35.0) / ln(450.0/35)
}

fun smoothBearing(previous: Double?, next: Double?): Double {
    if (previous == null) return next ?: 0.0
    if (next == null) return previous
    val delta = (next-previous+540)%360-180
    return (previous+delta*(if (abs(delta)>60) .8 else .45)+360)%360
}

private val palette = mapOf(
    "#00876b" to "#38cda4", "#e9cd9f" to "#936d47", "#88572b" to "#ffcc88", "#a83f33" to "#ff8777",
    "#877b91" to "#a298b6", "#e3ab61" to "#b98e56",
    "#aed8e4" to "#0b293e", "#f2efe9" to "#17232e", "#babcb4" to "#526175",
    "#98cfe0" to "#0d3a55", "#cde4c8" to "#193b35", "#91d2e7" to "#0c405d",
    "#85c8e2" to "#0c405d", "#e0dbd2" to "#253444", "#fff" to "#526476",
    "#ffffff" to "#526476", "#cabfaf" to "#596577", "#d8d1c5" to "#586675",
    "#f8cf89" to "#a47c51", "#129577" to "#3ecba5", "#77bba4" to "#47b097",
    "#505750" to "#cad9e6", "#37554f" to "#d7e3ed", "#555952" to "#c0cfde",
    "#00624c" to "#85efcc", "#fffdfa" to "#14202a", "#4145df" to "#91afff",
    "#0978ca" to "#12baff", "#db4633" to "#ff705e"
)
fun nightStyle(style: String): String = Regex("\"#[a-fA-F0-9]{3,6}\"").replace(style) {
    val color = it.value.trim('"')
    "\""+(palette[color] ?: color)+"\""
}.replace("\"text-halo-color\": \"#526476\"", "\"text-halo-color\": \"#14202a\"")
    .replace("\"circle-stroke-color\": \"#526476\"", "\"circle-stroke-color\": \"#f0f8ff\"")
