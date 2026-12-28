package com.mix.retouch.core

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.OutputStream

data class ExportSettings(
    val retouchStrength: Float,
    val eyesAmount: Float,
    val lipsAmount: Float,
    val hairAmount: Float,
    val bokehAperture: Float,
    val detailsAmount: Float,
    val selectedFilter: ProFilter?
)

object FullResExporter {

    suspend fun exportFullResolution(
        context: Context,
        sourceUri: Uri,
        aiPipeline: AiVisionPipeline,
        settings: ExportSettings,
        filePrefix: String = "RETOUCH_FULL"
    ): Uri? = withContext(Dispatchers.IO) {
        val fullBitmap = decodeFullResolutionBitmap(context, sourceUri) ?: return@withContext null
        val working = fullBitmap.copy(Bitmap.Config.ARGB_8888, true)

        val masks = aiPipeline.generateAllMasks(working)
        val depthMap = if (settings.bokehAperture > 0.01f) {
            aiPipeline.generateDepthMap(working)
        } else {
            null
        }

        if (settings.retouchStrength > 0.01f) {
            NativeRetouchEngine.nativeFrequencySeparation(working, masks.skinMask, settings.retouchStrength)
        }
        if (settings.eyesAmount > 0.01f) {
            NativeRetouchEngine.nativeApplyEyesPop(working, masks.eyesMask, settings.eyesAmount)
        }
        if (settings.lipsAmount > 0.01f) {
            NativeRetouchEngine.nativeApplyLipsTint(working, masks.lipsMask, settings.lipsAmount)
        }
        if (settings.hairAmount > 0.01f) {
            NativeRetouchEngine.nativeApplyHairTone(working, masks.hairMask, settings.hairAmount, 0.8f)
        }
        if (settings.detailsAmount > 0.01f) {
            NativeRetouchEngine.nativeHighPassDetails(working, settings.detailsAmount)
        }
        if (settings.bokehAperture > 0.01f) {
            NativeRetouchEngine.nativeDepthBokeh(working, depthMap, settings.bokehAperture, 1.0f)
        }
        settings.selectedFilter?.let { filter ->
            val canvas = Canvas(working)
            val paint = Paint().apply {
                colorFilter = ColorMatrixColorFilter(filter.matrix)
            }
            canvas.drawBitmap(working, 0f, 0f, paint)
        }

        val savedUri = saveBitmapToGallery(context, working, filePrefix)
        if (working != fullBitmap) working.recycle()
        fullBitmap.recycle()
        savedUri
    }

    // ImageDecoder applies EXIF rotation
    fun decodeFullResolutionBitmap(context: Context, uri: Uri): Bitmap? = runCatching {
        val bmp = if (Build.VERSION.SDK_INT >= 28) {
            android.graphics.ImageDecoder.decodeBitmap(
                android.graphics.ImageDecoder.createSource(context.contentResolver, uri)
            ) { d, _, _ -> d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE }
        } else {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        }
        bmp?.copy(Bitmap.Config.ARGB_8888, true)
    }.getOrNull()

    private fun saveBitmapToGallery(context: Context, bitmap: Bitmap, filePrefix: String): Uri? {
        val displayName = "${filePrefix}_${System.currentTimeMillis()}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MIX_RETOUCH")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val itemUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return null

        return try {
            val out: OutputStream? = resolver.openOutputStream(itemUri)
            if (out != null) {
                out.use { stream ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, 100, stream)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                values.clear()
                values.put(MediaStore.Images.Media.IS_PENDING, 0)
                resolver.update(itemUri, values, null, null)
            }
            itemUri
        } catch (_: Exception) {
            resolver.delete(itemUri, null, null)
            null
        }
    }
}
