package de.carnager.biker

import androidx.core.graphics.createBitmap

import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.style.expressions.Expression.*
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.PropertyFactory.lineGradient

internal fun MapLibreMap.fadeTravelled(fraction:Double,night:Boolean) {
    val past=if(night) 0xff566679 else 0xff9aa9b9
    val ahead=if(night) 0xff91afff else 0xff4145df
    style?.getLayerAs<LineLayer>("route")?.setProperties(
        lineGradient(step(lineProgress(),color(past.toInt()),stop(fraction,color(ahead.toInt()))))
    )
}

// A line-placed icon points right in its local frame. MapLibre rotates it with
// the line tangent, including westbound segments where text would flip upright.
internal fun directionIcon(night:Boolean):android.graphics.Bitmap {
    val bitmap=createBitmap(24,24)
    bitmap.density=android.util.DisplayMetrics.DENSITY_DEFAULT
    val canvas=android.graphics.Canvas(bitmap)
    val paint=android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color=if(night) 0xff15234c.toInt() else android.graphics.Color.WHITE
        style=android.graphics.Paint.Style.STROKE
        strokeWidth=5f
        strokeJoin=android.graphics.Paint.Join.ROUND
        strokeCap=android.graphics.Paint.Cap.ROUND
    }
    canvas.drawPath(android.graphics.Path().apply {
        moveTo(7f,5f);lineTo(16f,12f);lineTo(7f,19f)
    },paint)
    return bitmap
}
