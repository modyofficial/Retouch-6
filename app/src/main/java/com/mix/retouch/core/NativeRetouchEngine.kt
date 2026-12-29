package com.mix.retouch.core

import android.graphics.Bitmap

object NativeRetouchEngine {
    init {
        System.loadLibrary("retouch_engine")
    }

    external fun nativeFrequencySeparation(bitmap: Bitmap, skinMask: ByteArray?, strength: Float)
    external fun nativeBlemishHeal(bitmap: Bitmap, cx: Int, cy: Int, radius: Int)
    external fun nativeLiquifyWarp(
        srcBitmap: Bitmap,
        dstBitmap: Bitmap,
        cx: Float,
        cy: Float,
        dx: Float,
        dy: Float,
        radius: Float,
        strength: Float
    )
    external fun nativeHighPassDetails(bitmap: Bitmap, amount: Float)
    external fun nativeDepthBokeh(bitmap: Bitmap, depthMap: ByteArray?, aperture: Float, focusDepth: Float)
    external fun nativeGrade(bitmap: Bitmap, lut: Bitmap?, mix: Float, params: FloatArray)
    external fun nativeProRetouch(bitmap: Bitmap, skin: ByteArray?, eyes: ByteArray?, lips: ByteArray?, hair: ByteArray?, heal: ByteArray?, blend: ByteArray?, params: FloatArray)
    external fun nativeLensBlur(bitmap: Bitmap, depth: ByteArray?, brush: ByteArray?, bw: Int, bh: Int, params: FloatArray)
    external fun nativeApplyEyesPop(bitmap: Bitmap, eyesMask: ByteArray?, amount: Float)
    external fun nativeApplyLipsTint(bitmap: Bitmap, lipsMask: ByteArray?, amount: Float)
    external fun nativeApplyHairTone(bitmap: Bitmap, hairMask: ByteArray?, amount: Float, darkness: Float)
}
