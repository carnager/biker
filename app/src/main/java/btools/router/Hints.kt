package btools.router

import de.carnager.biker.Turn
import kotlin.math.abs

// BRouter 1.7.11 exposes the list and its node indices only within this package.
// The instruction is a key, so a saved ride can change its language. See Turn.text.
fun OsmTrack.turns(): List<Turn> = voiceHints?.list.orEmpty().mapNotNull { hint ->
    val (arrow, instruction) = when (hint.cmd) {
        VoiceHint.C -> "↑" to "straight"
        VoiceHint.TL -> "←" to "left"
        VoiceHint.TSLL -> "↖" to "slight_left"
        VoiceHint.TSHL -> "↙" to "sharp_left"
        VoiceHint.TR -> "→" to "right"
        VoiceHint.TSLR -> "↗" to "slight_right"
        VoiceHint.TSHR -> "↘" to "sharp_right"
        VoiceHint.KL -> "↖" to "keep_left"
        VoiceHint.KR -> "↗" to "keep_right"
        VoiceHint.EL -> "↖" to "exit_left"
        VoiceHint.ER -> "↗" to "exit_right"
        VoiceHint.TLU, VoiceHint.TRU, VoiceHint.TU -> "↶" to "u_turn"
        VoiceHint.RNDB, VoiceHint.RNLB -> "⟳" to if (hint.exitNumber == 0) "roundabout"
            else "roundabout:${abs(hint.exitNumber)}"
        else -> return@mapNotNull null
    }
    Turn(hint.indexInTrack, arrow, "@$instruction")
}.filter { it.index in 1 until nodes.lastIndex }.sortedBy { it.index }

fun OsmPathElement.wayTags(): String = message?.wayKeyValues.orEmpty()

// Includes origin and destination. Use the actual snapped waypoints so that
// crossings and repeated sections don't get mistaken for a scheduled stop.
fun OsmTrack.waypointIndices(): List<Int> = matchedWaypoints.map { it.indexInTrack }
