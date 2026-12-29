package com.mix.retouch.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory

class Look(val file: String, val name: String)

// Film LUTs: RawTherapee Film Simulation Collection (Pat David et al.), CC BY-SA 4.0
object Looks {
    val all = listOf(
        "portra160" to "Portra 160", "portra400" to "Portra 400", "portra800" to "Portra 800",
        "pro400h" to "Pro 400H", "astia" to "Astia", "provia" to "Provia", "velvia" to "Velvia",
        "ektar" to "Ektar", "kodachrome" to "Kodachrome", "superia" to "Superia",
        "hp5" to "HP5 B&W", "trix" to "Tri-X B&W", "acros" to "Acros B&W"
    ).map { Look(it.first, it.second) }

    private var cache: Pair<String, Bitmap>? = null

    @Synchronized
    fun lut(context: Context, file: String): Bitmap? {
        cache?.takeIf { it.first == file }?.let { return it.second }
        val bmp = runCatching {
            context.assets.open("luts/$file.png").use {
                BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inScaled = false })
            }?.let { b -> if (b.config == Bitmap.Config.ARGB_8888) b else b.copy(Bitmap.Config.ARGB_8888, false) }
        }.getOrNull()
        if (bmp != null) cache = file to bmp
        return bmp
    }
}

class Grade(val look: String?, val mix: Float, val params: FloatArray) {
    fun render(context: Context, target: Bitmap) {
        NativeRetouchEngine.nativeGrade(target, look?.let { Looks.lut(context, it) }, mix, params)
    }
}
