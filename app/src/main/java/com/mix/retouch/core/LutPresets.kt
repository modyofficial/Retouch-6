package com.mix.retouch.core

import android.graphics.ColorMatrix

data class ProFilter(val id: String, val name: String, val matrix: ColorMatrix)

object LutPresets {
    val top10: List<ProFilter> = listOf(
        ProFilter("teal_orange", "Teal & Orange", ColorMatrix(floatArrayOf(
            1.18f, -0.05f, -0.05f, 0f, 8f,
            0.00f,  1.05f,  0.02f, 0f, 0f,
            -0.08f, 0.08f,  1.22f, 0f, 10f,
            0f, 0f, 0f, 1f, 0f
        ))),
        ProFilter("moody_dark", "Moody Dark", ColorMatrix(floatArrayOf(
            0.90f, 0.05f, 0.00f, 0f, -14f,
            0.02f, 0.92f, 0.04f, 0f, -12f,
            0.00f, 0.06f, 0.98f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f
        ))),
        ProFilter("kodak_portra", "Kodak Portra", ColorMatrix(floatArrayOf(
            1.10f, 0.06f, -0.02f, 0f, 10f,
            0.02f, 1.06f, 0.00f, 0f, 6f,
            -0.02f, 0.02f, 0.95f, 0f, 4f,
            0f, 0f, 0f, 1f, 0f
        ))),
        ProFilter("golden_hour", "Golden Hour", ColorMatrix(floatArrayOf(
            1.22f, 0.08f, -0.04f, 0f, 14f,
            0.04f, 1.08f, -0.04f, 0f, 4f,
            -0.06f, -0.02f, 0.85f, 0f, -8f,
            0f, 0f, 0f, 1f, 0f
        ))),
        ProFilter("cyber_blue", "Cyber Blue", ColorMatrix(floatArrayOf(
            0.88f, 0.00f, 0.12f, 0f, -10f,
            0.00f, 1.02f, 0.14f, 0f, 0f,
            0.08f, 0.12f, 1.32f, 0f, 16f,
            0f, 0f, 0f, 1f, 0f
        ))),
        ProFilter("noir_bw", "Leica Noir B&W", ColorMatrix().apply { setSaturation(0f) }),
        ProFilter("matte_film", "Matte Film", ColorMatrix(floatArrayOf(
            1.02f, 0.02f, 0.02f, 0f, 16f,
            0.02f, 1.00f, 0.02f, 0f, 14f,
            0.02f, 0.02f, 1.05f, 0f, 18f,
            0f, 0f, 0f, 1f, 0f
        ))),
        ProFilter("urban_grit", "Urban Grit", ColorMatrix(floatArrayOf(
            1.08f, -0.04f, 0.02f, 0f, -10f,
            -0.02f, 1.04f, 0.02f, 0f, -8f,
            0.02f, 0.02f, 1.08f, 0f, -6f,
            0f, 0f, 0f, 1f, 0f
        ))),
        ProFilter("fuji_velvia", "Fuji Velvia", ColorMatrix(floatArrayOf(
            1.16f, 0.04f, -0.04f, 0f, 0f,
            -0.02f, 1.18f, -0.02f, 0f, 0f,
            -0.04f, 0.02f, 1.18f, 0f, 4f,
            0f, 0f, 0f, 1f, 0f
        ))),
        ProFilter("clean_editorial", "Editorial Clean", ColorMatrix(floatArrayOf(
            1.06f, 0.00f, 0.00f, 0f, 6f,
            0.00f, 1.06f, 0.00f, 0f, 6f,
            0.00f, 0.00f, 1.08f, 0f, 8f,
            0f, 0f, 0f, 1f, 0f
        )))
    )
}
