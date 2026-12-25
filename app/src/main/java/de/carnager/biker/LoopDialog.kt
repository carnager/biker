package de.carnager.biker

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal data class LoopPlan(val kilometers:Int=25,val heading:Double?=null,val seed:Int=0) : java.io.Serializable

@Composable
internal fun LoopDialog(plan:LoopPlan,start:String?,busy:Boolean,error:String?,locate:(Position)->Unit,
                        change:(LoopPlan)->Unit,dismiss:()->Unit,find:()->Unit) {
    AlertDialog(onDismissRequest=dismiss,title={Text("Rundtour")},text={
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            if(start==null) {
                Text("Wo geht es los?")
                CurrentPosition(automatic=true,choose=locate)
                Text("Oder schließen und einen Start auf der Karte wählen.",fontSize=13.sp)
            } else Text("Ab $start",maxLines=1)
            Text("${plan.kilometers} km",fontSize=30.sp,fontWeight=FontWeight.Bold)
            Slider(plan.kilometers.toFloat(),{ change(plan.copy(kilometers=(it/5).roundToInt()*5)) },
                valueRange=5f..100f,steps=18,enabled=!busy)
            Text("Richtung")
            Row(Modifier.horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                for((title,heading) in listOf("Egal" to null,"Nord" to 0.0,"Ost" to 90.0,"Süd" to 180.0,"West" to 270.0))
                    FilterChip(selected=plan.heading==heading,enabled=!busy,onClick={change(plan.copy(heading=heading))},label={Text(title)})
            }
            if(busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text("Suche ruhige Wege ohne doppelte Strecken …",fontSize=13.sp)
            } else Text(error ?: "Wird auf diesem Gerät berechnet und nutzt dein Routenprofil.",fontSize=13.sp,
                color=if(error!=null) bikerColors.error else bikerColors.onSurfaceVariant)
        }
    },confirmButton={Button(onClick=find,enabled=start!=null && !busy) { Text("Vorschlagen") }},
        dismissButton={TextButton(onClick=dismiss) { Text("Abbrechen") }})
}
