package com.mix.retouch.core
import android.graphics.*
data class Dot(val x: Float, val y: Float, val r: Float, val mode: Int)
fun applyDots(b: Bitmap, dots: List<Dot>) = dots.forEach { d ->
    val x = d.x * b.width; val y = d.y * b.height; val r = d.r * minOf(b.width, b.height)
    if (d.mode == 0) NativeRetouchEngine.nativeBlemishHeal(b, x.toInt(), y.toInt(), r.toInt())
    else Canvas(b).drawCircle(x, y, r, Paint().apply {
        shader = RadialGradient(x, y, r, if (d.mode == 1) 0x60FFFFFF else 0x60000000, 0, Shader.TileMode.CLAMP)
        xfermode = PorterDuffXfermode(PorterDuff.Mode.OVERLAY)
    })
}
