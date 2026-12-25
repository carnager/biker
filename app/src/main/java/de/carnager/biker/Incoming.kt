package de.carnager.biker

import android.content.Intent
import android.net.Uri
import java.net.URLDecoder

// What another app asked us to open.
internal sealed interface Incoming {
    data class Point(val place:Place):Incoming
    data class Search(val text:String):Incoming
    data class Track(val uri:Uri):Incoming
}

private val pair=Regex("^\\s*(-?\\d{1,2}(?:\\.\\d+)?)\\s*,\\s*(-?\\d{1,3}(?:\\.\\d+)?)\\s*(?:\\((.*)\\))?\\s*$")
internal fun coordinatePlace(text:String,label:String?=null):Place? {
    val (lat,lon,name)=pair.find(text)?.destructured ?: return null
    val p=Position(lon.toDouble(),lat.toDouble())
    if(p.lat !in -85.051128..85.051128 || p.lon !in -180.0..180.0) return null
    return Place(p,name.ifBlank { label.orEmpty() }.ifBlank { "Kartenpunkt" }.take(80))
}

// geo:51.2,7.1?q=… per RFC 5870 with the label extension that Android apps use.
internal fun parseGeo(uri:String):Incoming? {
    val body=uri.substringAfter(':',"").removePrefix("//")
    val query=body.substringAfter('?',"").split('&').firstOrNull { it.startsWith("q=") }?.substring(2)
        ?.let { runCatching { URLDecoder.decode(it,"UTF-8") }.getOrNull() }?.trim()
    if(!query.isNullOrBlank()) return coordinatePlace(query)?.let { Incoming.Point(it) } ?: Incoming.Search(query.take(200))
    val place=coordinatePlace(body.substringBefore('?').substringBefore(';')) ?: return null
    return if(place.position==Position(0.0,0.0)) null else Incoming.Point(place)
}

@Suppress("DEPRECATION")
internal fun Intent.incoming():Incoming? = when(action) {
    Intent.ACTION_VIEW -> when(data?.scheme) {
        "geo" -> parseGeo(dataString.orEmpty())
        "content","file" -> data?.let { Incoming.Track(it) }
        else -> null
    }
    Intent.ACTION_SEND -> getParcelableExtra<Uri>(Intent.EXTRA_STREAM)?.let { Incoming.Track(it) }
        ?: getStringExtra(Intent.EXTRA_TEXT)?.trim()?.takeIf { it.isNotBlank() }?.let { text ->
            Regex("geo:\\S+").find(text)?.let { parseGeo(it.value) } ?: coordinatePlace(text)?.let { Incoming.Point(it) }
                // A shared address usually spans lines. Links cannot be resolved offline.
                ?: text.lines().filterNot { "://" in it }.joinToString(", ") { it.trim() }.trim(',',' ').take(200)
                    .takeIf { it.isNotBlank() }?.let { Incoming.Search(it) }
        }
    else -> null
}
