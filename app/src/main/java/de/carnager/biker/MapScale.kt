package de.carnager.biker

import android.graphics.PointF
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.*

internal fun scaleMeters(span:Double):Int {
    val step=10.0.pow(floor(log10(span.coerceAtLeast(1.0))))
    return (step*when {
        span>=5*step -> 5
        span>=2*step -> 2
        else -> 1
    }).roundToInt()
}

@Composable
fun MapScale(map:MapLibreMap, night:Boolean, modifier:Modifier) {
    val pixels=with(LocalDensity.current) { 96.dp.toPx() }
    var span by remember(map) { mutableDoubleStateOf(0.0) }
    DisposableEffect(map,pixels) {
        val listener=MapLibreMap.OnCameraMoveListener {
            val projection=map.projection
            val target=map.cameraPosition.target ?: return@OnCameraMoveListener
            val center=projection.toScreenLocation(target)
            val end=projection.fromScreenLocation(PointF(center.x+pixels,center.y))
            span=target.distanceTo(end)
        }
        listener.onCameraMove()
        map.addOnCameraMoveListener(listener)
        onDispose { map.removeOnCameraMoveListener(listener) }
    }
    if(!span.isFinite() || span<1.0) return
    val distance=scaleMeters(span)
    val color=if(night) Color.White else forest
    Surface(modifier,shape=RoundedCornerShape(8.dp),color=if(night) Color(0xdc10212a) else Color(0xe6ffffff)) {
        Column(Modifier.padding(horizontal=7.dp,vertical=4.dp)) {
            Text(if(distance>=1000) "${distance/1000} km" else "$distance m",fontSize=11.sp,lineHeight=14.sp,color=color)
            Canvas(Modifier.width((96*distance.toDouble()/span).dp).height(5.dp)) {
                val stroke=1.5.dp.toPx()
                val y=size.height-stroke/2
                drawLine(color,Offset(0f,y),Offset(size.width,y),stroke)
                for(x in listOf(stroke/2,size.width-stroke/2)) drawLine(color,Offset(x,0f),Offset(x,y),stroke)
            }
        }
    }
}
