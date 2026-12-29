package com.mix.retouch.core

import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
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
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.components.containers.NormalizedLandmark
import kotlin.math.max
import kotlin.math.min

data class FaceMasks(
    val skinMask: ByteArray,
    val eyesMask: ByteArray,
    val lipsMask: ByteArray,
    val hairMask: ByteArray,
    val personIsolationMask: ByteArray
)

class SkinAi(val blend: ByteArray, val heal: ByteArray)

class AiVisionPipeline(private val context: Context) {

    private var faceLandmarker: FaceLandmarker? = null
    private val ortEnv: OrtEnvironment? = runCatching { OrtEnvironment.getEnvironment() }.getOrNull()
    private val cache = HashMap<String, OrtSession?>()
    private val ok = HashSet<String>()
    private fun session(n: String) = cache.getOrPut(n) { load(n)?.also { ok.add(n) } }
    private val bisenetSession get() = session("bisenet_face_parsing.onnx")
    private val depthSession get() = session("depth_fp32.onnx")
    private val ormbgSession get() = session("ormbg.onnx")
    private val modnetSession get() = session("modnet.onnx")

    // Frees hundreds of MB, so Android is far less likely to kill the app in the background
    @Synchronized fun release() {
        cache.values.forEach { runCatching { it?.close() } }
        cache.clear()
    }

    private val handLandmarker by lazy {
        runCatching {
            HandLandmarker.createFromOptions(context, HandLandmarker.HandLandmarkerOptions.builder()
                .setBaseOptions(BaseOptions.builder().setModelAssetPath("models/hand_landmarker.task").build())
                .setRunningMode(RunningMode.IMAGE).setNumHands(4).setMinHandDetectionConfidence(0.3f).build())
        }.getOrNull()
    }

    @Synchronized fun circles(b: Bitmap): List<Spot> {
        val image = BitmapImageBuilder(b).build()
        val faces = runCatching { faceLandmarker?.detect(image)?.faceLandmarks() }.getOrNull().orEmpty()
        val hands = runCatching { handLandmarker?.detect(image)?.landmarks() }.getOrNull().orEmpty()
        fun circle(p: List<NormalizedLandmark>, kind: Float, grow: Float): Spot {
            val xs = p.map { it.x() * b.width }
            val ys = p.map { it.y() * b.height }
            return Spot((xs.min() + xs.max()) / 2 / b.width, (ys.min() + ys.max()) / 2 / b.height,
                max(xs.max() - xs.min(), ys.max() - ys.min()) * grow / min(b.width, b.height), kind)
        }
        return faces.map { circle(it, 0f, .55f) } + hands.map { circle(it, 1f, .65f) }
    }

    // ABPN (Alibaba DAMO, Apache-2.0): learned dodge-and-burn blend layer + blemish detector
    private val smoothNet by lazy { tfl("skin_smooth.tflite") }
    private val blemishNet by lazy { tfl("skin_blemish.tflite") }

    private fun tfl(name: String): Interpreter? = runCatching {
        val bytes = context.assets.open("models/$name").use { it.readBytes() }
        val buf = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buf.put(bytes)
        buf.rewind()
        Interpreter(buf, Interpreter.Options().setNumThreads(4))
    }.getOrNull()

    private fun tflRun(net: Interpreter, src: Bitmap, n: Int, ch: Int): FloatArray {
        val px = IntArray(n * n)
        Bitmap.createScaledBitmap(src, n, n, true).getPixels(px, 0, n, 0, 0, n, n)
        val input = ByteBuffer.allocateDirect(n * n * 12).order(ByteOrder.nativeOrder())
        for (p in px) {
            input.putFloat((p shr 16 and 0xFF) / 255f)
            input.putFloat((p shr 8 and 0xFF) / 255f)
            input.putFloat((p and 0xFF) / 255f)
        }
        input.rewind()
        val output = ByteBuffer.allocateDirect(n * n * ch * 4).order(ByteOrder.nativeOrder())
        net.run(input, output)
        output.rewind()
        return FloatArray(n * n * ch).also { output.asFloatBuffer().get(it) }
    }

    private fun sample(a: FloatArray, n: Int, ch: Int, c: Int, x: Float, y: Float): Float {
        val x0 = x.toInt()
        val y0 = y.toInt()
        val x1 = min(x0 + 1, n - 1)
        val y1 = min(y0 + 1, n - 1)
        val u = x - x0
        val v = y - y0
        return (a[(y0 * n + x0) * ch + c] * (1 - u) + a[(y0 * n + x1) * ch + c] * u) * (1 - v) +
            (a[(y1 * n + x0) * ch + c] * (1 - u) + a[(y1 * n + x1) * ch + c] * u) * v
    }

    @Synchronized
    fun skinAi(bitmap: Bitmap): SkinAi? = runCatching {
        val smooth = smoothNet!!
        val detect = blemishNet!!
        val w = bitmap.width
        val h = bitmap.height
        val faces = faceLandmarker?.detect(BitmapImageBuilder(bitmap).build())?.faceLandmarks().orEmpty()
        val blend = ByteArray(w * h * 3) { 128.toByte() }
        val heal = ByteArray(w * h)
        for (face in faces) {
            val xs = face.map { it.x() * w }
            val ys = face.map { it.y() * h }
            val side = (max(xs.max() - xs.min(), ys.max() - ys.min()) * 1.5f).toInt().coerceIn(16, min(w, h))
            val l = ((xs.max() + xs.min() - side) / 2).toInt().coerceIn(0, w - side)
            val t = ((ys.max() + ys.min() - side) / 2).toInt().coerceIn(0, h - side)
            val crop = Bitmap.createBitmap(bitmap, l, t, side, side)
            val mg = tflRun(smooth, crop, 512, 3)
            val spot = tflRun(detect, crop, 768, 1)
            for (y in 0 until side) for (x in 0 until side) {
                val edge = min(1f, min(min(x, side - 1 - x), min(y, side - 1 - y)) / (side * 0.08f))
                val i = (t + y) * w + l + x
                for (c in 0..2) {
                    val m = sample(mg, 512, 3, c, x * 511f / side, y * 511f / side)
                    blend[i * 3 + c] = ((0.5f + (m - 0.5f) * edge).coerceIn(0f, 1f) * 255).toInt().toByte()
                }
                val s = sample(spot, 768, 1, 0, x * 767f / side, y * 767f / side)
                heal[i] = (((s - 0.35f) * 3f).coerceIn(0f, 1f) * edge * 255).toInt().toByte()
            }
        }
        SkinAi(blend, heal)
    }.getOrNull()

    val status: String get() = if (ok.isEmpty()) "" else "AI: Cutout ${mark("ormbg.onnx" in ok || "modnet.onnx" in ok)}  Depth ${mark("depth_fp32.onnx" in ok)}  Face ${mark("bisenet_face_parsing.onnx" in ok)}  Retouch ${mark(smoothNet != null && blemishNet != null)}"
    private fun mark(x: Boolean) = if (x) "✓" else "✗"

    // Load from a file: big models overflow the Java heap as byte arrays
    private fun load(name: String): OrtSession? = runCatching {
        val f = java.io.File(context.filesDir, name)
        if (!f.exists()) {
            val tmp = java.io.File(f.path + ".tmp")
            context.assets.open("models/$name").use { i -> tmp.outputStream().use { i.copyTo(it) } }
            tmp.renameTo(f)
        }
        ortEnv!!.createSession(f.path, OrtSession.SessionOptions().apply { setIntraOpNumThreads(4) })
    }.getOrNull()

    init {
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

    @Synchronized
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
                    2, 3, 17 -> { hairMask[i] = 250.toByte(); personIsolationMask[i] = 255.toByte() }
                    in 2..18 -> personIsolationMask[i] = 240.toByte()
                }
            }
            addBodySkin(bitmap, bisenetParsed, skinMask)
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

    // Neck, arms, hands: person pixels whose chroma matches this face's skin
    private fun addBodySkin(b: Bitmap, parsed: ByteArray, skin: ByteArray) {
        val person = runCatching { matte(b) }.getOrNull() ?: return
        val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
        fun cb(p: Int) = -0.169f * (p shr 16 and 255) - 0.331f * (p shr 8 and 255) + 0.5f * (p and 255)
        fun cr(p: Int) = 0.5f * (p shr 16 and 255) - 0.419f * (p shr 8 and 255) - 0.081f * (p and 255)
        var u = 0.0; var v = 0.0; var n = 0
        for (i in px.indices) if (parsed[i].toInt() == 1) { u += cb(px[i]); v += cr(px[i]); n++ }
        if (n == 0) return
        for (i in px.indices) if (parsed[i].toInt() == 0 && (person[i].toInt() and 255) > 160 &&
            kotlin.math.abs(cb(px[i]) - u / n) < 10 && kotlin.math.abs(cr(px[i]) - v / n) < 9) skin[i] = 210.toByte()
    }

    // Sharp = the person plus anything at torso distance or closer (laptop, bag).
    // Blur grows with how far a pixel sits behind that plane.
    @Synchronized
    fun generateDepthMap(bitmap: Bitmap): ByteArray {
        val w = bitmap.width
        val h = bitmap.height
        val person = runCatching { matte(bitmap) }.getOrNull()
            ?.takeIf { m -> m.count { (it.toInt() and 0xFF) > 128 } > w * h / 50 }
        val depth = runCatching {
            val d = (infer(depthSession!!, bitmap, 518, IMEAN, ISTD) as Array<Array<FloatArray>>)[0]
            val lo = d.minOf { it.min() }
            val range = (d.maxOf { it.max() } - lo).coerceAtLeast(1e-5f)
            FloatArray(518 * 518) { (d[it / 518][it % 518] - lo) / range }
        }.getOrNull() ?: return person ?: generateAllMasks(bitmap).personIsolationMask
        fun at(i: Int) = sample(depth, 518, 1, 0, (i % w) * 517f / w, (i / w) * 517f / h)
        if (person == null) return ByteArray(w * h) { (at(it) * 255).toInt().toByte() }
        val hist = IntArray(256)
        var n = 0
        for (i in 0 until w * h) if ((person[i].toInt() and 0xFF) > 200) {
            hist[(at(i) * 255).toInt().coerceIn(0, 255)]++
            n++
        }
        var p = 0
        var seen = hist[0]
        while (p < 255 && seen < n * 0.3f) seen += hist[++p]
        val near = p / 255f - 0.05f
        return ByteArray(w * h) {
            val behind = ((near - at(it)) / 0.22f).coerceIn(0f, 1f)
            max(((1f - behind) * 255).toInt(), person[it].toInt() and 0xFF).toByte()
        }
    }

    // ormbg at 1024px first, MODNet as fallback
    private fun matte(bitmap: Bitmap): ByteArray? =
        alpha(ormbgSession, bitmap, 1024, floatArrayOf(0f, 0f, 0f), floatArrayOf(1f, 1f, 1f))
            ?: alpha(modnetSession, bitmap, 512, HALF, HALF)

    private fun alpha(s: OrtSession?, bitmap: Bitmap, n: Int, mean: FloatArray, std: FloatArray): ByteArray? = s?.let {
        runCatching {
            val a = (infer(it, bitmap, n, mean, std) as Array<Array<Array<FloatArray>>>)[0][0]
            val small = Bitmap.createBitmap(
                IntArray(n * n) { i -> (a[i / n][i % n].coerceIn(0f, 1f) * 255).toInt() or (0xFF shl 24) },
                n, n, Bitmap.Config.ARGB_8888)
            val w = bitmap.width
            val h = bitmap.height
            val px = IntArray(w * h)
            Bitmap.createScaledBitmap(small, w, h, true).getPixels(px, 0, w, 0, 0, w, h)
            ByteArray(px.size) { i -> px[i].toByte() }
        }.getOrNull()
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
