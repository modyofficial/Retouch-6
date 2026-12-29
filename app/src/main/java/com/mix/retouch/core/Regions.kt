package com.mix.retouch.core

import android.graphics.Bitmap
import kotlin.math.*

// Normalised coords. Circles: v 0 = face, 1 = hand. Brush stamps: v = strength, 0 = erase.
data class Spot(val x: Float, val y: Float, val r: Float, val v: Float)

data class Regions(val circles: List<Spot>, val strokes: List<Spot>, val face: Float, val hand: Float) {
    fun render(b: Bitmap, m: FaceMasks?, heal: ByteArray?) {
        if (circles.isEmpty() && strokes.isEmpty()) return
        val w = b.width
        val h = b.height
        val mask = ByteArray(w * h)
        val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        val skip = listOfNotNull(m?.eyesMask, m?.lipsMask, m?.hairMask).filter { it.size == w * h }
        fun skin(i: Int): Float {
            if (skip.any { it[i] != 0.toByte() }) return 0f
            val r = px[i] shr 16 and 255
            val g = px[i] shr 8 and 255
            val bl = px[i] and 255
            val cb = 128 - .169f * r - .331f * g + .5f * bl
            val cr = 128 + .5f * r - .419f * g - .081f * bl
            return (1f - max(abs(cb - 102f) - 25f, abs(cr - 153f) - 20f) / 8f).coerceIn(0f, 1f)
        }
        fun dab(s: Spot, value: Float, erase: Boolean, gate: Boolean) {
            val x = s.x * w
            val y = s.y * h
            val r = max(1f, s.r * min(w, h))
            for (j in max(0, (y - r).toInt())..min(h - 1, (y + r).toInt()))
                for (k in max(0, (x - r).toInt())..min(w - 1, (x + r).toInt())) {
                    val soft = ((1f - hypot(k - x, j - y) / r) * 2.5f).coerceIn(0f, 1f)
                    if (soft <= 0f) continue
                    val i = j * w + k
                    val old = mask[i].toInt() and 255
                    mask[i] = (if (erase) (old * (1 - soft)).toInt()
                        else max(old, (value * soft * (if (gate) skin(i) else 1f) * 255).toInt())).toByte()
                }
        }
        circles.forEach { dab(it, if (it.v > .5f) hand else face, false, true) }
        strokes.forEach { dab(it, it.v, it.v == 0f, false) }
        NativeRetouchEngine.nativeFrequencySeparation(b, mask, 1f)
        NativeRetouchEngine.nativeProRetouch(b, mask, null, null, null, heal?.takeIf { it.size == w * h }, null,
            floatArrayOf(.85f, .35f, 0f, 0f, 0f, 0f))
    }
}
