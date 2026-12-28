package com.mix.retouch.core

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import java.nio.FloatBuffer
import kotlin.math.max
import kotlin.math.min

data class FaceMasks(
    val skinMask: ByteArray,
    val eyesMask: ByteArray,
    val lipsMask: ByteArray,
    val hairMask: ByteArray,
    val personIsolationMask: ByteArray
)

class AiVisionPipeline(private val context: Context) {

    private var faceLandmarker: FaceLandmarker? = null
    private var ortEnv: OrtEnvironment? = null
    private var bisenetSession: OrtSession? = null
    private var depthSession: OrtSession? = null
    private var modnetSession: OrtSession? = null

    init {
        runCatching {
            context.assets.open("models/modnet.onnx").use {
                modnetSession = OrtEnvironment.getEnvironment().createSession(it.readBytes())
            }
        }
        runCatching {
            ortEnv = OrtEnvironment.getEnvironment()
            val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) }
            context.assets.open("models/bisenet_face_parsing.onnx").use {
                bisenetSession = ortEnv?.createSession(it.readBytes(), options)
            }
        }
        runCatching {
            val options = OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) }
            context.assets.open("models/depth_anything_v2.onnx").use {
                depthSession = ortEnv?.createSession(it.readBytes(), options)
            }
        }
        runCatching {
            val baseOptions = BaseOptions.builder()
                .setModelAssetPath("models/face_landmarker.task")
                .build()
            val options = FaceLandmarker.FaceLandmarkerOptions.builder()
                .setBaseOptions(baseOptions)
                .setRunningMode(RunningMode.IMAGE)
                .setNumFaces(5)
                .setMinFaceDetectionConfidence(0.25f)
                .build()
            faceLandmarker = FaceLandmarker.createFromOptions(context, options)
        }
    }

    fun generateAllMasks(bitmap: Bitmap): FaceMasks {
        val w = bitmap.width
        val h = bitmap.height
        val total = w * h

        val skinMask = ByteArray(total)
        val eyesMask = ByteArray(total)
        val lipsMask = ByteArray(total)
        val hairMask = ByteArray(total)
        val personIsolationMask = ByteArray(total)

        // 1. Try BiSeNet ONNX real logits decoding (CelebAMask-HQ classes)
        val bisenetParsed = runCatching { decodeBiSeNetClasses(bitmap) }.getOrNull()
        if (bisenetParsed != null) {
            for (i in 0 until total) {
                val cls = bisenetParsed[i].toInt() and 0xFF
                when (cls) {
                    1, 7, 8, 10, 14 -> { skinMask[i] = 240.toByte(); personIsolationMask[i] = 255.toByte() }
                    4, 5 -> { eyesMask[i] = 240.toByte(); personIsolationMask[i] = 255.toByte() }
                    12, 13 -> { lipsMask[i] = 240.toByte(); personIsolationMask[i] = 255.toByte() }
                    17 -> { hairMask[i] = 250.toByte(); personIsolationMask[i] = 255.toByte() }
                    in 2..18 -> personIsolationMask[i] = 240.toByte()
                }
            }
            return FaceMasks(skinMask, eyesMask, lipsMask, hairMask, personIsolationMask)
        }

        // 2. MediaPipe 478 Landmarks (eyes, lips, hair region, skin, isolation)
        val mpImage = BitmapImageBuilder(bitmap).build()
        val result = runCatching { faceLandmarker?.detect(mpImage) }.getOrNull()
        val landmarks = result?.faceLandmarks()?.firstOrNull()

        if (landmarks != null && landmarks.isNotEmpty()) {
            val minX = (landmarks.minOf { it.x() } * w).toInt().coerceIn(0, w - 1)
            val maxX = (landmarks.maxOf { it.x() } * w).toInt().coerceIn(0, w - 1)
            val minY = (landmarks.minOf { it.y() } * h).toInt().coerceIn(0, h - 1)
            val maxY = (landmarks.maxOf { it.y() } * h).toInt().coerceIn(0, h - 1)
            val cx = (minX + maxX) / 2f
            val cy = (minY + maxY) / 2f
            val rx = ((maxX - minX) / 2f).coerceAtLeast(1f)
            val ry = ((maxY - minY) / 2f).coerceAtLeast(1f)

            fun paintEllipse(target: ByteArray, eCx: Float, eCy: Float, eRx: Float, eRy: Float, value: Byte) {
                val x0 = (eCx - eRx).toInt().coerceIn(0, w - 1)
                val x1 = (eCx + eRx).toInt().coerceIn(0, w - 1)
                val y0 = (eCy - eRy).toInt().coerceIn(0, h - 1)
                val y1 = (eCy + eRy).toInt().coerceIn(0, h - 1)
                for (y in y0..y1) {
                    for (x in x0..x1) {
                        val dx = (x - eCx) / eRx.coerceAtLeast(1f)
                        val dy = (y - eCy) / eRy.coerceAtLeast(1f)
                        if (dx * dx + dy * dy <= 1.0f) target[y * w + x] = value
                    }
                }
            }

            // Skin & Isolation
            paintEllipse(skinMask, cx, cy, rx * 0.95f, ry * 1.05f, 230.toByte())
            paintEllipse(personIsolationMask, cx, cy + ry * 0.45f, rx * 1.45f, ry * 2.1f, 255.toByte())

            // Hair crown above forehead
            paintEllipse(hairMask, cx, minY - ry * 0.45f, rx * 1.15f, ry * 0.65f, 235.toByte())

            // Eyes (MediaPipe indices 33/133 left, 362/263 right)
            val lEye = landmarks.getOrNull(33)
            val rEye = landmarks.getOrNull(263)
            if (lEye != null) paintEllipse(eyesMask, lEye.x() * w, lEye.y() * h, rx * 0.22f, ry * 0.11f, 245.toByte())
            if (rEye != null) paintEllipse(eyesMask, rEye.x() * w, rEye.y() * h, rx * 0.22f, ry * 0.11f, 245.toByte())

            // Lips (MediaPipe index 13 upper lip)
            val lip = landmarks.getOrNull(13)
            if (lip != null) paintEllipse(lipsMask, lip.x() * w, lip.y() * h, rx * 0.26f, ry * 0.11f, 245.toByte())

            // Exclude eyes and lips from skin smoothing
            for (i in 0 until total) {
                if (eyesMask[i] != 0.toByte() || lipsMask[i] != 0.toByte()) {
                    skinMask[i] = 0.toByte()
                }
            }
            return FaceMasks(skinMask, eyesMask, lipsMask, hairMask, personIsolationMask)
        }

        // 3. YCbCr Skin Tone Fallback
        val pixels = IntArray(total)
        bitmap.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val cb = 128 - 0.168736f * r - 0.331264f * g + 0.5f * b
            val cr = 128 + 0.5f * r - 0.418688f * g - 0.081312f * b
            if (cb in 77f..127f && cr in 133f..173f) {
                skinMask[i] = 220.toByte()
                personIsolationMask[i] = 240.toByte()
            }
        }
        return FaceMasks(skinMask, eyesMask, lipsMask, hairMask, personIsolationMask)
    }

    fun generateDepthMap(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val matte = runCatching { matte(bitmap) }.getOrNull()
            ?.takeIf { m -> m.count { (it.toInt() and 0xFF) > 128 } > w * h / 50 }
        val depth = runCatching {
            val d = (infer(depthSession!!, bitmap, 518, IMEAN, ISTD) as Array<Array<FloatArray>>)[0]
            val lo = d.minOf { it.min() }
            val range = (d.maxOf { it.max() } - lo).coerceAtLeast(1e-5f)
            ByteArray(w * h) { ((d[(it / w) * 518 / h][(it % w) * 518 / w] - lo) / range * 255f).toInt().toByte() }
        }.getOrNull()
        val fg = matte ?: if (depth != null) return depth else generateAllMasks(bitmap).personIsolationMask
        return ByteArray(w * h) {
            val a = fg[it].toInt() and 0xFF
            val d = depth?.let { m -> m[it].toInt() and 0xFF } ?: 0
            (a + d * (255 - a) * 4 / 1275).toByte()
        }
    }

    // MODNet portrait matting: soft hair-level alpha
    private fun matte(bitmap: Bitmap): ByteArray? {
        val s = modnetSession ?: return null
        val a = (infer(s, bitmap, 512, HALF, HALF) as Array<Array<Array<FloatArray>>>)[0][0]
        val small = Bitmap.createBitmap(
            IntArray(512 * 512) { (a[it / 512][it % 512].coerceIn(0f, 1f) * 255).toInt() or (0xFF shl 24) },
            512, 512, Bitmap.Config.ARGB_8888)
        val w = bitmap.width
        val h = bitmap.height
        val px = IntArray(w * h)
        Bitmap.createScaledBitmap(small, w, h, true).getPixels(px, 0, w, 0, 0, w, h)
        return ByteArray(px.size) { px[it].toByte() }
    }

    private fun infer(s: OrtSession, src: Bitmap, size: Int, mean: FloatArray, std: FloatArray): Any {
        val px = IntArray(size * size)
        Bitmap.createScaledBitmap(src, size, size, true).getPixels(px, 0, size, 0, 0, size, size)
        val buf = FloatBuffer.allocate(3 * size * size)
        for (c in 0..2) for (p in px) buf.put((((p shr (16 - 8 * c)) and 0xFF) / 255f - mean[c]) / std[c])
        buf.rewind()
        return OnnxTensor.createTensor(ortEnv!!, buf, longArrayOf(1, 3, size.toLong(), size.toLong())).use { t ->
            s.run(mapOf(s.inputNames.first() to t)).use { it[0].value }
        }
    }

    // Face parsing on a crop around each face (far sharper than the whole photo)
    private fun decodeBiSeNetClasses(bitmap: Bitmap): ByteArray? {
        val session = bisenetSession ?: return null
        val faces = faceLandmarker?.detect(BitmapImageBuilder(bitmap).build())?.faceLandmarks().orEmpty()
        if (faces.isEmpty()) return null
        val w = bitmap.width
        val h = bitmap.height
        val out = ByteArray(w * h)
        for (face in faces) {
            val xs = face.map { it.x() * w }
            val ys = face.map { it.y() * h }
            val half = max(xs.max() - xs.min(), ys.max() - ys.min()) * 0.9f
            val cx = (xs.max() + xs.min()) / 2
            val cy = (ys.max() + ys.min()) / 2 - half * 0.1f
            val l = (cx - half).toInt().coerceIn(0, w - 1)
            val t = (cy - half).toInt().coerceIn(0, h - 1)
            val cw = min(w, (cx + half).toInt()) - l
            val ch = min(h, (cy + half).toInt()) - t
            if (cw < 16 || ch < 16) continue
            val crop = Bitmap.createBitmap(bitmap, l, t, cw, ch)
            val logits = (infer(session, crop, 512, IMEAN, ISTD) as Array<Array<Array<FloatArray>>>)[0]
            val cls = ByteArray(512 * 512) { i ->
                var best = 0
                for (c in 1 until logits.size) if (logits[c][i / 512][i % 512] > logits[best][i / 512][i % 512]) best = c
                best.toByte()
            }
            for (y in 0 until ch) for (x in 0 until cw) {
                val v = cls[(y * 512 / ch) * 512 + x * 512 / cw]
                if (v != 0.toByte()) out[(t + y) * w + l + x] = v
            }
        }
        return out
    }

    private companion object {
        val IMEAN = floatArrayOf(0.485f, 0.456f, 0.406f)
        val ISTD = floatArrayOf(0.229f, 0.224f, 0.225f)
        val HALF = floatArrayOf(0.5f, 0.5f, 0.5f)
    }
}
