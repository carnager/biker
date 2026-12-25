package btools.router

import de.carnager.biker.Turn
import kotlin.math.abs

// BRouter 1.7.11 exposes the list and its node indices only within this package.
fun OsmTrack.turns(): List<Turn> = voiceHints?.list.orEmpty().mapNotNull { hint ->
    val (arrow, instruction) = when (hint.cmd) {
        VoiceHint.C -> "↑" to "Geradeaus"
        VoiceHint.TL -> "←" to "Links abbiegen"
        VoiceHint.TSLL -> "↖" to "Leicht links abbiegen"
        VoiceHint.TSHL -> "↙" to "Scharf links abbiegen"
        VoiceHint.TR -> "→" to "Rechts abbiegen"
        VoiceHint.TSLR -> "↗" to "Leicht rechts abbiegen"
        VoiceHint.TSHR -> "↘" to "Scharf rechts abbiegen"
        VoiceHint.KL -> "↖" to "Links halten"
        VoiceHint.KR -> "↗" to "Rechts halten"
        VoiceHint.EL -> "↖" to "Links ausfahren"
        VoiceHint.ER -> "↗" to "Rechts ausfahren"
        VoiceHint.TLU, VoiceHint.TRU, VoiceHint.TU -> "↶" to "Wenden"
        VoiceHint.RNDB, VoiceHint.RNLB -> "⟳" to if (hint.exitNumber == 0) "Kreisverkehr"
            else "Im Kreisverkehr die ${abs(hint.exitNumber)}. Ausfahrt nehmen"
        else -> return@mapNotNull null
    }
    Turn(hint.indexInTrack, arrow, instruction)
}.filter { it.index in 1 until nodes.lastIndex }.sortedBy { it.index }

fun OsmPathElement.wayTags(): String = message?.wayKeyValues.orEmpty()

// Includes origin and destination. Use the actual snapped waypoints so that
// crossings and repeated sections don't get mistaken for a scheduled stop.
fun OsmTrack.waypointIndices(): List<Int> = matchedWaypoints.map { it.indexInTrack }
