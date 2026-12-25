package de.carnager.biker

import android.provider.Settings
import android.view.Window
import android.view.WindowManager
import androidx.compose.runtime.*
import kotlinx.coroutines.delay

// Only change this window while it is in the foreground. Leave system
// brightness, auto-brightness and the lock screen alone.
@Composable
internal fun AdaptiveDisplay(window:Window,enabled:Boolean,quiet:Boolean,touch:Int) {
    var dim by remember { mutableStateOf(false) }
    LaunchedEffect(enabled,quiet,touch) {
        dim=false
        if(enabled && quiet) {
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
    DisposableEffect(window,enabled && quiet && dim) {
        if(!enabled || !quiet || !dim) return@DisposableEffect onDispose {}
        val before=window.attributes.screenBrightness
        val normal=if(before>=0f) before else Settings.System.getInt(window.context.contentResolver,
            Settings.System.SCREEN_BRIGHTNESS,0).coerceIn(0,255)/255f
        if(normal<=.12f) return@DisposableEffect onDispose {}
        window.attributes=window.attributes.apply { screenBrightness=(normal*.4f).coerceIn(.1f,.32f) }
        onDispose { window.attributes=window.attributes.apply { screenBrightness=before } }
    }
}
