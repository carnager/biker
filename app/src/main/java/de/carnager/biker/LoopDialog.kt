package de.carnager.biker

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

internal data class LoopPlan(val kilometers:Int=25,val heading:Double?=null,val seed:Int=0) : java.io.Serializable

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LoopDialog(plan:LoopPlan,start:String?,busy:Boolean,error:String?,locate:(Position)->Unit,
                        change:(LoopPlan)->Unit,dismiss:()->Unit,find:()->Unit) {
    Sheet(str(R.string.round_trip),dismiss) {
        Column(Modifier.verticalScroll(rememberScrollState()),verticalArrangement=Arrangement.spacedBy(6.dp)) {
            if(start==null) {
                CurrentPosition(automatic=true,choose=locate)
                Text(str(R.string.loop_hint),fontSize=13.sp,color=bikerColors.onSurfaceVariant)
            } else Text(str(R.string.loop_from,start),maxLines=1,color=bikerColors.onSurfaceVariant)
            Text("${plan.kilometers} km",fontSize=34.sp,fontWeight=FontWeight.Bold,color=accent)
            Slider(plan.kilometers.toFloat(),{ change(plan.copy(kilometers=(it/5).roundToInt()*5)) },
                valueRange=5f..100f,steps=18,enabled=!busy,colors=SliderDefaults.colors(
                    inactiveTrackColor=bikerColors.surfaceContainerHighest,activeTickColor=Color.Transparent,inactiveTickColor=Color.Transparent))
            Heading(str(R.string.direction))
            FlowRow(horizontalArrangement=Arrangement.spacedBy(7.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                for((title,heading) in listOf(str(R.string.any_direction) to null,str(R.string.north) to 0.0,str(R.string.east) to 90.0,str(R.string.south) to 180.0,str(R.string.west) to 270.0))
                    Choice(title,plan.heading==heading,enabled=!busy) { change(plan.copy(heading=heading)) }
            }
            if(busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(if(busy) str(R.string.loop_searching) else error ?: str(R.string.loop_about),
                fontSize=13.sp,color=if(error!=null && !busy) bikerColors.error else bikerColors.onSurfaceVariant)
            Button(onClick=find,enabled=start!=null && !busy,modifier=Modifier.fillMaxWidth().padding(top=6.dp).heightIn(min=50.dp)) { Text(str(R.string.suggest)) }
        }
    }
}
