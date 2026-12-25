package de.carnager.biker

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalTime
import java.util.Locale
import kotlin.math.*

internal fun Modifier.switchDisplay(toggle:()->Unit) = pointerInput(Unit) {
    var dx=0f
    detectHorizontalDragGestures(onDragStart={dx=0f},onDragEnd={
        if(abs(dx)>52.dp.toPx()) toggle()
    }) { change,amount -> change.consume();dx+=amount }
}

private fun elapsed(millis:Long)=String.format(Locale.ROOT,"%d:%02d:%02d",millis/3600000,millis/60000%60,millis/1000%60)

@Composable
internal fun Computer(ride:Ride,night:Boolean,toggle:()->Unit) {
    val accent=if(night) lime else forest
    val panel=if(night) Color(0xff183641) else Color(0xffe6f4ee)
    val metrics=ride.metrics
    val speed=ride.fix?.speed
    val eta=ride.minutesLeft()?.let {
        clock(LocalTime.now().plusMinutes(it))
    }
    Column(Modifier.fillMaxSize().background(if(night) Color(0xff10212a) else Color.White)
        .switchDisplay(toggle).verticalScroll(rememberScrollState()).padding(horizontal=14.dp,vertical=8.dp)
        .padding(bottom=24.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            Text(str(R.string.computer),color=accent,style=MaterialTheme.typography.titleLarge,modifier=Modifier.weight(1f))
            FilledTonalButton(onClick=toggle) { Glyph(Symbol.Map);Text("  "+str(R.string.map)) }
        }
        Surface(color=forest,shape=RoundedCornerShape(24.dp)) {
            Column(Modifier.fillMaxWidth().padding(12.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                Text(speed?.let { decimal(it*3.6) } ?: "–",color=lime,fontSize=76.sp,
                    fontWeight=FontWeight.Bold,maxLines=1,lineHeight=80.sp)
                Text("km/h",color=Color.White,fontSize=20.sp)
            }
        }
        @Composable fun RowScope.stat(label:String,number:String) {
            Surface(Modifier.weight(1f),shape=RoundedCornerShape(19.dp),color=panel) {
                Column(Modifier.padding(12.dp)) {
                    Text(label,fontSize=14.sp,color=accent)
                    Text(number,color=accent,fontSize=25.sp,fontWeight=FontWeight.Bold)
                }
            }
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            stat(str(R.string.ridden),decimal(metrics.meters/1000)+" km")
            stat(str(R.string.ride_time),elapsed(metrics.millis))
        }
        Row(horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            stat(str(R.string.climb),metrics.ascent?.let { "${it.roundToInt()} m" } ?: "–")
            stat(str(R.string.arrival_time),eta ?: "–")
        }
        Text(str(R.string.swipe_to_map),color=accent,fontSize=14.sp,modifier=Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
internal fun Arrival(ride:Ride,recording:Boolean,finishRecording:()->Unit,close:()->Unit,back:()->Unit) {
    val metrics=ride.metrics
    Prompt(str(R.string.arrived),close,confirm={Button(onClick=close) {Text(str(R.string.done))}},cancel={TextButton(onClick=back) {Text(str(R.string.way_back))}}) {
        Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
            ride.destinationName?.let { Text(shownName(it),maxLines=2) }
            Text(tourDistance(metrics.meters)+" · "+elapsed(metrics.millis),style=MaterialTheme.typography.headlineSmall,fontWeight=FontWeight.Bold,color=accent)
            metrics.ascent?.let { Text(str(R.string.climb_metres,it.roundToInt()),color=bikerColors.onSurfaceVariant) }
            if(recording) FilledTonalButton(onClick=finishRecording) { Text(str(R.string.stop_recording)) }
        }
    }
}
