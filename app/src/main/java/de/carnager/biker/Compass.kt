package de.carnager.biker

import android.hardware.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import org.maplibre.android.maps.MapLibreMap
import kotlin.math.*

@Composable
internal fun deviceHeading(position:Position?):Double? {
    val view=LocalView.current
    var heading by remember { mutableStateOf<Double?>(null) }
    DisposableEffect(view,position!=null) {
        heading=null
        val manager=view.context.getSystemService(SensorManager::class.java)
        val sensor=manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
            ?: manager.getDefaultSensor(Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR)
        if(position==null || sensor==null) return@DisposableEffect onDispose {}
        val matrix=FloatArray(9)
        val correction=GeomagneticField(position.lat.toFloat(),position.lon.toFloat(),0f,System.currentTimeMillis()).declination
        val listener=object:SensorEventListener {
            override fun onAccuracyChanged(sensor:Sensor, accuracy:Int) {
                if(accuracy<SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM) heading=null
            }
            override fun onSensorChanged(e:SensorEvent) {
                if(e.accuracy<SensorManager.SENSOR_STATUS_ACCURACY_MEDIUM ||
                    (e.values.size>=5 && e.values[4]>.52f)) { heading=null; return }
                SensorManager.getRotationMatrixFromVector(matrix,e.values)
                // Project the upper screen edge onto the local east/north plane.
                val rotation=view.display?.rotation ?: return
                val next=screenHeading(matrix,rotation,correction)
                if(next==null) { heading=null; return }
                val old=heading
                if(old==null || abs(bearingDelta(old,next))>4) heading=smoothBearing(old,next)
            }
        }
        manager.registerListener(listener,sensor,100_000)
        onDispose { manager.unregisterListener(listener) }
    }
    return heading.takeIf { position!=null }
}

@Composable
internal fun NorthButton(map:MapLibreMap,north:Boolean,night:Boolean,modifier:Modifier,toggle:()->Unit) {
    var bearing by remember(map) { mutableFloatStateOf(map.cameraPosition.bearing.toFloat()) }
    DisposableEffect(map) {
        val listener=MapLibreMap.OnCameraMoveListener { bearing=map.cameraPosition.bearing.toFloat() }
        map.addOnCameraMoveListener(listener)
        onDispose { map.removeOnCameraMoveListener(listener) }
    }
    Surface(onClick=toggle,shape=CircleShape,color=if(night) Color(0xff223543) else Color.White,
        shadowElevation=4.dp, modifier=modifier.size(48.dp).semantics {
            contentDescription=if(north) str(R.string.heading_up_on) else str(R.string.face_north)
            stateDescription=if(north) str(R.string.north_up) else str(R.string.heading_up)
        }) {
        Canvas(Modifier.padding(7.dp)) {
            val r=size.width/2
            val base=if(night) Color(0xffe6f4ee) else forest
            rotate(-bearing) {
                repeat(12) { i -> rotate(i*30f) {
                    drawLine(base.copy(alpha=.45f),Offset(r,0f),Offset(r,r*.14f),1.dp.toPx())
                } }
                for(i in 0..1) rotate(i*180f) {
                    drawPath(Path().apply {
                        moveTo(r,0f); lineTo(1.34f*r,r); lineTo(.66f*r,r); close()
                    },if(i==0) Color(0xffed5344) else base)
                }
                drawCircle(if(night) forest else Color.White,r*.13f)
            }
        }
    }
}

// Draw only the moving marker on camera frames. Static route data stays native.
@Composable
internal fun Rider(map:MapLibreMap, position:Position, course:Double?, stale:Boolean, stationary:Boolean) {
    val phone=deviceHeading(position.takeIf { stationary && !stale && course==null })
    val direction=course ?: phone
    val target=remember(position) { org.maplibre.android.geometry.LatLng(position.lat,position.lon) }
    var pixel by remember(map) { mutableStateOf(Offset.Unspecified) }
    var rotation by remember(map) { mutableFloatStateOf(0f) }
    DisposableEffect(map,target) {
        val listener=MapLibreMap.OnCameraMoveListener {
            val p=map.projection.toScreenLocation(target)
            pixel=Offset(p.x,p.y)
            rotation=map.cameraPosition.bearing.toFloat()
        }
        listener.onCameraMove()
        map.addOnCameraMoveListener(listener)
        onDispose { map.removeOnCameraMoveListener(listener) }
    }
    Canvas(Modifier.fillMaxSize()) {
        val center=pixel
        if(!center.isSpecified) return@Canvas
        val r=18.dp.toPx()
        val blue=if(stale) Color(0xff677c86) else Color(0xff087aca)
        drawCircle(blue.copy(alpha=.20f),r*1.35f,center)
        if(direction==null || stale) {
            drawCircle(Color.White,r*.68f,center)
            drawCircle(blue,r*.51f,center)
        } else rotate(direction.toFloat()-rotation,center) {
            val arrow=Path().apply {
                moveTo(center.x,center.y-r*1.22f)
                lineTo(center.x+r*.80f,center.y+r*.88f)
                lineTo(center.x,center.y+r*.53f)
                lineTo(center.x-r*.80f,center.y+r*.88f)
                close()
            }
            drawPath(arrow,Color.White,style=androidx.compose.ui.graphics.drawscope.Stroke(6.dp.toPx(),join=StrokeJoin.Round))
            drawPath(arrow,blue)
        }
    }
}
