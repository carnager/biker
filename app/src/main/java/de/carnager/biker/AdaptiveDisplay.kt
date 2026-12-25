package de.carnager.biker

import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.*
import kotlinx.coroutines.delay

// Only change this window while it is in the foreground. Leave system
// brightness, auto-brightness and the lock screen alone.
@Composable
internal fun AdaptiveDisplay(window:Window,keepOn:Boolean,dimming:Boolean,quiet:Boolean,touch:Int) {
    val enabled=keepOn || dimming
    // A dimmed display is unreadable in daylight, so the light sensor has a veto.
    var bright by remember { mutableStateOf(false) }
    DisposableEffect(window,dimming) {
        val sensors=window.context.getSystemService(SensorManager::class.java)
        val light=sensors.getDefaultSensor(Sensor.TYPE_LIGHT)
        if(!dimming || light==null) return@DisposableEffect onDispose { bright=false }
        val listener=object:SensorEventListener {
            override fun onAccuracyChanged(sensor:Sensor?,accuracy:Int) {}
            override fun onSensorChanged(event:SensorEvent) {
                bright=event.values[0]>(if(bright) 700f else 1200f)
            }
        }
        sensors.registerListener(listener,light,SensorManager.SENSOR_DELAY_NORMAL)
        onDispose { sensors.unregisterListener(listener);bright=false }
    }
    var dim by remember { mutableStateOf(false) }
    LaunchedEffect(dimming,quiet,touch,bright) {
        dim=false
        if(dimming && quiet && !bright) {
            delay(15000)
            dim=true
        }
    }
    DisposableEffect(window,enabled) {
        if(!enabled) return@DisposableEffect onDispose {}
        val flag=WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        val alreadyOn=window.attributes.flags and flag!=0
        window.addFlags(flag)
        onDispose { if(!alreadyOn) window.clearFlags(flag) }
    }
    DisposableEffect(window,dimming && quiet && dim) {
        if(!dimming || !quiet || !dim) return@DisposableEffect onDispose {}
        val before=window.attributes.screenBrightness
        val normal=if(before>=0f) before else Settings.System.getInt(window.context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,0).coerceIn(0,255)/255f
        if(normal<=.12f) return@DisposableEffect onDispose {}
        window.attributes=window.attributes.apply { screenBrightness=(normal*.4f).coerceIn(.1f,.32f) }
        onDispose { window.attributes=window.attributes.apply { screenBrightness=before } }
    }
}
