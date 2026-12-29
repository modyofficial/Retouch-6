package com.mix.retouch.ui.editor

import android.graphics.Bitmap
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.foundation.*
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sqrt
import androidx.compose.ui.graphics.drawscope.Stroke
import com.mix.retouch.core.Regions
import com.mix.retouch.core.Session
import com.mix.retouch.core.Spot
import androidx.compose.animation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import com.composables.icons.lucide.*
import com.mix.retouch.ui.*
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mix.retouch.core.AiVisionPipeline
import com.mix.retouch.core.BlurSettings
import com.mix.retouch.core.SkinAi
import com.mix.retouch.core.Grade
import com.mix.retouch.core.Dot
import com.mix.retouch.core.applyDots
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import com.mix.retouch.core.Looks
import androidx.compose.ui.graphics.ImageBitmap
import com.mix.retouch.core.ExportSettings
import com.mix.retouch.core.FaceMasks
import com.mix.retouch.core.FullResExporter
import com.mix.retouch.core.LutPresets
import com.mix.retouch.core.NativeRetouchEngine
import com.mix.retouch.core.ProFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ToolTab(val label: String, val icon: ImageVector) {
    PRO("Pro", Lucide.Star), RETOUCH("Skin", Lucide.Sparkles), EYES("Eyes", Lucide.Eye), LIPS("Fix", Lucide.Sparkles),
    HAIR("Hair", Lucide.Scissors), BOKEH("Blur", Lucide.Aperture),
    DETAILS("Sharpen", Lucide.Focus), FILTERS("Looks", Lucide.Palette)
}

private val presets = listOf(
    "Teal Orange" to floatArrayOf(0.0f, 0.2f, -0.3f, 0.2f, 0.15f, -0.08f, -0.05f, 0.3f, 0.0f, 0.15f, 0.0f),
    "Moody" to floatArrayOf(-0.2f, 0.25f, -0.4f, -0.1f, -0.05f, 0.0f, -0.3f, 0.1f, 0.15f, 0.35f, 0.1f),
    "Light Airy" to floatArrayOf(0.3f, -0.2f, -0.3f, 0.4f, 0.05f, 0.05f, -0.1f, 0.2f, 0.1f, 0.0f, 0.0f),
    "Warm Film" to floatArrayOf(0.05f, 0.1f, -0.25f, 0.2f, 0.3f, 0.05f, -0.1f, 0.15f, 0.25f, 0.15f, 0.3f),
    "Dark Green" to floatArrayOf(-0.15f, 0.2f, -0.35f, 0.1f, -0.1f, -0.3f, -0.25f, 0.1f, 0.1f, 0.25f, 0.1f),
    "Golden" to floatArrayOf(0.1f, 0.1f, -0.2f, 0.15f, 0.45f, 0.1f, 0.1f, 0.2f, 0.0f, 0.2f, 0.0f),
    "Clean Portrait" to floatArrayOf(0.1f, 0.05f, -0.2f, 0.2f, 0.05f, 0.03f, -0.05f, 0.15f, 0.0f, 0.0f, 0.0f),
    "Matte" to floatArrayOf(0.0f, -0.15f, -0.2f, 0.25f, 0.0f, 0.0f, -0.15f, 0.1f, 0.45f, 0.1f, 0.1f),
    "Cold Cinema" to floatArrayOf(-0.05f, 0.25f, -0.25f, 0.0f, -0.3f, 0.0f, -0.2f, 0.15f, 0.1f, 0.3f, 0.15f),
    "Vivid" to floatArrayOf(0.05f, 0.25f, -0.15f, 0.1f, 0.0f, 0.0f, 0.2f, 0.4f, 0.0f, 0.1f, 0.0f),
    "B&W Film" to floatArrayOf(0.0f, 0.35f, -0.2f, 0.1f, 0.0f, 0.0f, -1.0f, 0.0f, 0.1f, 0.25f, 0.35f),
    "Vintage" to floatArrayOf(0.0f, -0.1f, -0.3f, 0.15f, 0.2f, 0.1f, -0.25f, 0.0f, 0.35f, 0.3f, 0.4f)
)

@Composable
private fun GlassButton(haze: HazeState, icon: ImageVector, label: String, modifier: Modifier, tint: Color = Ink) {
    Box(Modifier.size(48.dp).glass(haze, CircleShape).then(modifier), Alignment.Center) {
        Icon(icon, label, Modifier.size(20.dp), tint)
    }
}

@Composable
private fun Ctl(label: String, value: Float, range: ClosedFloatingPointRange<Float> = 0f..1f, onChange: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(92.dp), fontSize = 12.sp, color = Muted)
        Slider(value, onChange, Modifier.weight(1f).height(32.dp), valueRange = range)
    }
}

@Composable
private fun Chip(t: String, on: Boolean, onClick: () -> Unit) =
    Text(t, Modifier.clip(CircleShape).background(if (on) Accent else Color.White.copy(alpha = .1f))
        .clickable(onClick = onClick).padding(12.dp, 8.dp), fontSize = 12.sp, maxLines = 1)

@Composable
fun EditorScreen(imageUri: Uri, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val aiPipeline = remember(context) { AiVisionPipeline(context) }

    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var displayBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var faceMasks by remember { mutableStateOf<FaceMasks?>(null) }
    var depthMap by remember { mutableStateOf<ByteArray?>(null) }
    var activeTab by remember { mutableStateOf<ToolTab?>(ToolTab.RETOUCH) }
    var dots by remember { mutableStateOf(listOf<Dot>()) }
    var dotMode by remember { mutableStateOf(0) }
    var selectedFilter by remember { mutableStateOf<ProFilter?>(null) }

    var retouchStrength by remember { mutableFloatStateOf(0f) }
    var eyesAmount by remember { mutableFloatStateOf(0f) }
    var lipsAmount by remember { mutableFloatStateOf(0f) }
    var hairAmount by remember { mutableFloatStateOf(0f) }
    var bokehAperture by remember { mutableFloatStateOf(0f) }
    var detailsAmount by remember { mutableFloatStateOf(0f) }

    var focus by remember { mutableStateOf(1f) }
    var range by remember { mutableStateOf(0.08f) }
    var feather by remember { mutableStateOf(0f) }
    var light by remember { mutableStateOf(0f) }
    var expand by remember { mutableStateOf(0f) }
    var brushMode by remember { mutableStateOf(0) } // 0 adjust, 1 keep sharp, 2 add blur
    var brushSize by remember { mutableStateOf(0.06f) }
    var brushPower by remember { mutableStateOf(0.6f) }
    var brushMask by remember { mutableStateOf<ByteArray?>(null) }
    var maskVersion by remember { mutableStateOf(0) }
    var pro by remember { mutableStateOf(FloatArray(6)) }
    var skinAi by remember { mutableStateOf<SkinAi?>(null) }
    var look by remember { mutableStateOf<String?>(null) }
    var mix by remember { mutableStateOf(1f) }
    var adj by remember { mutableStateOf(FloatArray(11)) }
    val thumbs = remember { mutableStateMapOf<String, ImageBitmap>() }
    var autoSaveEnabled by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var autoSaveJob by remember { mutableStateOf<Job?>(null) }
    var hasUserEdited by remember { mutableStateOf(false) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    var circles by remember { mutableStateOf(listOf<Spot>()) }
    var strokes by remember { mutableStateOf(listOf<Spot>()) }
    var faceAmt by remember { mutableFloatStateOf(.6f) }
    var handAmt by remember { mutableFloatStateOf(.6f) }
    var skinMode by remember { mutableStateOf(0) } // 0 all skin, 1 face, 2 hand, 3 brush, 4 erase
    var selected by remember { mutableStateOf(-1) }
    val live = remember { mutableStateListOf<Spot>() }
    fun regions() = Regions(circles, strokes, faceAmt, handAmt)

    fun blurParams() = floatArrayOf(bokehAperture, focus, range, feather, light, expand)

    fun paint(bmp: Bitmap, x: Float, y: Float) {
        val w = bmp.width
        val h = bmp.height
        val m = brushMask ?: ByteArray(w * h) { 128.toByte() }.also { brushMask = it }
        val r = brushSize * min(w, h)
        for (py in (y - r).toInt().coerceAtLeast(0)..(y + r).toInt().coerceAtMost(h - 1))
            for (px in (x - r).toInt().coerceAtLeast(0)..(x + r).toInt().coerceAtMost(w - 1)) {
                val soft = min(1f, (1f - hypot(px - x, py - y) / r) * 2f)
                if (soft <= 0f) continue
                val i = py * w + px
                val old = m[i].toInt() and 0xFF
                val new = if (brushMode == 1) min(old, (128 - brushPower * 128 * soft).toInt())
                          else maxOf(old, (128 + brushPower * 127 * soft).toInt())
                m[i] = new.toByte()
            }
    }

    fun grade() = if (look != null || adj.any { it != 0f }) Grade(look, mix, adj) else null

    LaunchedEffect(originalBitmap) {
        val b = originalBitmap ?: return@LaunchedEffect
        withContext(Dispatchers.Default) {
            val side = min(b.width, b.height)
            val square = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
            val small = Bitmap.createScaledBitmap(square, 128, 128, true)
            Looks.all.forEach { item ->
                val t = small.copy(Bitmap.Config.ARGB_8888, true)
                if (Looks.lut(context, item.file) != null) {
                    Grade(item.file, 1f, FloatArray(11)).render(context, t)
                    thumbs[item.file] = t.asImageBitmap()
                }
            }
        }
    }

    fun currentExportSettings() = ExportSettings(
        retouchStrength = retouchStrength,
        eyesAmount = eyesAmount,
        lipsAmount = lipsAmount,
        hairAmount = hairAmount,
        bokehAperture = bokehAperture,
        detailsAmount = detailsAmount,
        selectedFilter = selectedFilter,
        dots = dots,
        regions = regions(),
        grade = grade(),
        pro = pro.takeIf { a -> a.any { it > 0.01f } },
        blur = originalBitmap?.takeIf { bokehAperture > 0.01f }?.let { BlurSettings(blurParams(), brushMask?.clone(), it.width, it.height) }
    )

    fun scheduleAutoSave() {
        if (!autoSaveEnabled || !hasUserEdited) return
        autoSaveJob?.cancel()
        val snapshot = currentExportSettings()
        autoSaveJob = scope.launch {
            delay(1800)
            isExporting = true
            statusMessage = "Auto-saving…"
            val saved = FullResExporter.exportFullResolution(
                context = context,
                sourceUri = imageUri,
                aiPipeline = aiPipeline,
                settings = snapshot,
                filePrefix = "RETOUCH_AUTO"
            )
            isExporting = false
            statusMessage = if (saved != null) "Auto-saved" else "Auto-save failed"
        }
    }

    LaunchedEffect(imageUri) {
        withContext(Dispatchers.IO) {
            FullResExporter.decodeFullResolutionBitmap(context, imageUri)?.let { full ->
                val k = minOf(1f, 1600f / maxOf(full.width, full.height))
                val bmp = Bitmap.createScaledBitmap(full, (full.width * k).toInt(), (full.height * k).toInt(), true)
                originalBitmap = bmp
                displayBitmap = bmp
                val n = bmp.width * bmp.height
                val c = Session.loadAnalysis(context)?.takeIf { it[0].size == n }
                if (c != null) {
                    faceMasks = FaceMasks(c[0], c[1], c[2], c[3], c[4])
                    skinAi = c[6].takeIf { it.size == n * 3 }?.let { SkinAi(it, c[7]) }
                    depthMap = c[5]
                } else {
                    val m = aiPipeline.generateAllMasks(bmp)
                    val d = aiPipeline.generateDepthMap(bmp)
                    val ai = aiPipeline.skinAi(bmp)
                    Session.saveAnalysis(context, listOf(m.skinMask, m.eyesMask, m.lipsMask, m.hairMask, m.personIsolationMask,
                        d, ai?.blend ?: ByteArray(0), ai?.heal ?: ByteArray(0)))
                    faceMasks = m
                    skinAi = ai
                    depthMap = d
                    aiPipeline.release()
                }
            }
        }
    }

    fun state() = listOf<Any?>(retouchStrength, eyesAmount, hairAmount, bokehAperture, detailsAmount, focus, range, feather, light, expand, pro, look, mix, adj, dots, circles, strokes, faceAmt, handAmt)
    val history = remember { mutableStateListOf<List<Any?>>() }
    LaunchedEffect(Unit) { snapshotFlow { state() }.collectLatest { delay(350); if (history.lastOrNull() != it) history.add(it); withContext(Dispatchers.IO) { Session.save(context, it) } } }
    LaunchedEffect(maskVersion) { if (maskVersion > 0) withContext(Dispatchers.IO) { Session.saveMask(context, brushMask) } }
    @Suppress("UNCHECKED_CAST")
    fun restore(s: List<Any?>) {
        fun f(i: Int) = s[i] as Float
        retouchStrength = f(0); eyesAmount = f(1); hairAmount = f(2); bokehAperture = f(3); detailsAmount = f(4)
        focus = f(5); range = f(6); feather = f(7); light = f(8); expand = f(9)
        pro = s[10] as FloatArray; look = s[11] as String?; mix = f(12); adj = s[13] as FloatArray; dots = s[14] as List<Dot>
        circles = s[15] as List<Spot>; strokes = s[16] as List<Spot>; faceAmt = f(17); handAmt = f(18)
    }
    fun undo() {
        if (history.size < 2) return
        history.removeAt(history.lastIndex); restore(history.last())
    }
    remember { Session.load(context)?.let { restore(it) }; brushMask = Session.loadMask(context); true }

    fun ensure(kind: Float) {
        val b = originalBitmap ?: return
        if (circles.any { it.v == kind }) return
        scope.launch {
            val found = withContext(Dispatchers.Default) { aiPipeline.circles(b) }.filter { it.v == kind }
            circles = circles + found.ifEmpty { listOf(Spot(.5f, if (kind == 0f) .4f else .65f, .18f, kind)) }
            hasUserEdited = true
        }
    }

    // Strengths come from what the models see in this photo
    fun aiAuto() {
        val b = originalBitmap ?: return
        if (depthMap == null) return
        scope.launch {
            statusMessage = "AI analysing…"
            val ai = skinAi
            val skin = faceMasks?.skinMask
            val (found, blemish, even) = withContext(Dispatchers.Default) {
                val px = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }
                var n = 0; var spots = 0; var sum = 0.0; var sq = 0.0
                if (skin != null) for (i in skin.indices step 5) if (skin[i] != 0.toByte()) {
                    val y = (px[i] shr 8 and 255) / 255.0
                    n++; sum += y; sq += y * y
                    if (ai != null && (ai.heal[i].toInt() and 255) > 60) spots++
                }
                val dev = if (n > 0) sqrt(maxOf(0.0, sq / n - (sum / n) * (sum / n))).toFloat() else 0f
                Triple(aiPipeline.circles(b), (.6f + 20f * spots / maxOf(1, n)).coerceAtMost(1f), (dev * 2.5f).coerceIn(.2f, .6f))
            }
            circles = found; faceAmt = .5f; handAmt = .7f; hasUserEdited = true
            pro = floatArrayOf(blemish, even, .3f, .35f, .15f, 1f)
            statusMessage = if (ai == null) "AI retouch model missing: basic retouch only"
                else "AI: ${found.count { it.v == 0f }} face · ${found.count { it.v == 1f }} hand"
        }
    }

    LaunchedEffect(originalBitmap) {
        val base = originalBitmap ?: return@LaunchedEffect
        snapshotFlow { state() to listOf(faceMasks, depthMap, skinAi, maskVersion) }.conflate().collect {
        val masks = faceMasks
        withContext(Dispatchers.Default) {
            val working = base.copy(Bitmap.Config.ARGB_8888, true)
            if (pro.any { it > 0.01f }) {
                NativeRetouchEngine.nativeProRetouch(working, masks?.skinMask, masks?.eyesMask, masks?.lipsMask, masks?.hairMask, skinAi?.heal, skinAi?.blend, pro)
            }
            if (retouchStrength > 0.01f) {
                NativeRetouchEngine.nativeFrequencySeparation(working, masks?.skinMask, retouchStrength)
            }
            regions().render(working, masks, skinAi?.heal)
            if (eyesAmount > 0.01f) {
                NativeRetouchEngine.nativeApplyEyesPop(working, masks?.eyesMask, eyesAmount)
            }
            if (lipsAmount > 0.01f) {
                NativeRetouchEngine.nativeApplyLipsTint(working, masks?.lipsMask, lipsAmount)
            }
            if (hairAmount > 0.01f) {
                NativeRetouchEngine.nativeApplyHairTone(working, masks?.hairMask, hairAmount, 0.8f)
            }
            if (detailsAmount > 0.01f) {
                NativeRetouchEngine.nativeHighPassDetails(working, detailsAmount)
            }
            if (bokehAperture > 0.01f) {
                NativeRetouchEngine.nativeLensBlur(working, depthMap, brushMask, base.width, base.height, blurParams())
            }
            grade()?.render(context, working)
            selectedFilter?.let { filter ->
                val canvas = Canvas(working)
                val paint = Paint().apply {
                    colorFilter = ColorMatrixColorFilter(filter.matrix)
                }
                canvas.drawBitmap(working, 0f, 0f, paint)
            }
            applyDots(working, dots)
            displayBitmap = working
        }
        if (hasUserEdited) {
            scheduleAutoSave()
        }
        }
    }

    val haze = remember { HazeState() }
    var compare by remember { mutableStateOf(false) }
    LaunchedEffect(statusMessage, isExporting) {
        if (!isExporting && statusMessage != null) { delay(2500); statusMessage = null }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().haze(haze).background(Bg).pointerInput(brushMode, activeTab, skinMode) {
            if (activeTab == ToolTab.RETOUCH && skinMode > 0) awaitEachGesture {
                var target = -1
                var start = Offset.Zero
                var from = Spot(0f, 0f, 0f, 0f)
                var last: Offset? = null
                var pinched = false
                do {
                    val e = awaitPointerEvent()
                    val bmp = originalBitmap ?: break
                    if (e.changes.size > 1) {
                        pinched = true; live.clear()
                        scale = (scale * e.calculateZoom()).coerceIn(1f, 6f)
                        offset += e.calculatePan()
                    } else if (!pinched && e.changes[0].pressed) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val q = (e.changes[0].position - c - offset) / scale + c
                        val k = min(size.width / bmp.width.toFloat(), size.height / bmp.height.toFloat())
                        val p = Offset((q.x - (size.width - bmp.width * k) / 2) / k / bmp.width,
                            (q.y - (size.height - bmp.height * k) / 2) / k / bmp.height)
                        if (skinMode <= 2) {
                            val kind = skinMode - 1f
                            if (target < 0) {
                                target = circles.indices.filter { circles[it].v == kind }
                                    .minByOrNull { hypot(circles[it].x - p.x, circles[it].y - p.y) } ?: -1
                                if (target >= 0) { start = p; from = circles[target]; selected = target }
                            } else circles = circles.toMutableList().also {
                                it[target] = from.copy(x = (from.x + p.x - start.x).coerceIn(0f, 1f), y = (from.y + p.y - start.y).coerceIn(0f, 1f))
                            }
                        } else {
                            val a = last ?: p
                            val step = brushSize * min(bmp.width, bmp.height) / 3f
                            val dist = hypot((p.x - a.x) * bmp.width, (p.y - a.y) * bmp.height)
                            if (last == null || dist >= step) {
                                val n = maxOf(1, (dist / step).toInt())
                                for (i in 1..n) live.add(Spot(a.x + (p.x - a.x) * i / n, a.y + (p.y - a.y) * i / n,
                                    brushSize, if (skinMode == 3) brushPower else 0f))
                                last = p
                            }
                        }
                    }
                    e.changes.forEach { it.consume() }
                } while (e.changes.any { it.pressed })
                if (live.isNotEmpty() && !pinched) strokes = strokes + live.toList()
                live.clear()
                hasUserEdited = true
            } else if (activeTab == ToolTab.BOKEH && brushMode > 0) awaitEachGesture {
                do {
                    val e = awaitPointerEvent()
                    val bmp = originalBitmap ?: break
                    if (e.changes.size > 1) {
                        scale = (scale * e.calculateZoom()).coerceIn(1f, 6f)
                        offset += e.calculatePan()
                    } else {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val q = (e.changes[0].position - c - offset) / scale + c
                        val k = min(size.width / bmp.width.toFloat(), size.height / bmp.height.toFloat())
                        paint(bmp, (q.x - (size.width - bmp.width * k) / 2) / k, (q.y - (size.height - bmp.height * k) / 2) / k)
                    }
                    e.changes.forEach { it.consume() }
                } while (e.changes.any { it.pressed })
                hasUserEdited = true
                maskVersion++
            } else detectTransformGestures { _, pan, zoom, _ ->
                scale = (scale * zoom).coerceIn(1f, 6f)
                offset = if (scale == 1f) Offset.Zero else offset + pan
            }
        }.pointerInput(activeTab) {
            if (activeTab == ToolTab.LIPS) detectTapGestures { p ->
                val bmp = originalBitmap ?: return@detectTapGestures
                val c = Offset(size.width / 2f, size.height / 2f)
                val q = (p - c - offset) / scale + c
                val k = min(size.width / bmp.width.toFloat(), size.height / bmp.height.toFloat())
                val x = (q.x - (size.width - bmp.width * k) / 2) / k / bmp.width
                val y = (q.y - (size.height - bmp.height * k) / 2) / k / bmp.height
                if (x in 0f..1f && y in 0f..1f) { hasUserEdited = true; dots = dots + Dot(x, y, brushSize / 2, dotMode) }
            }
        }) {
            (if (compare) originalBitmap else displayBitmap)?.let {
                Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                    })
            }
            if (activeTab == ToolTab.RETOUCH && skinMode > 0) originalBitmap?.let { b ->
                androidx.compose.foundation.Canvas(Modifier.fillMaxSize().graphicsLayer {
                    scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                }) {
                    val k = min(size.width / b.width, size.height / b.height)
                    fun at(p: Spot) = Offset((size.width - b.width * k) / 2 + p.x * b.width * k, (size.height - b.height * k) / 2 + p.y * b.height * k)
                    fun rad(p: Spot) = p.r * min(b.width, b.height) * k
                    if (skinMode <= 2) circles.forEach { drawCircle(if (it.v > .5f) Color.Cyan else Accent, rad(it), at(it), style = Stroke(2.dp.toPx() / scale)) }
                    live.forEach { drawCircle(Color.White.copy(alpha = .12f), rad(it), at(it)) }
                }
            }
        }

        if (depthMap != null) Text(aiPipeline.status, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 72.dp), fontSize = 11.sp, color = Muted)

        Row(Modifier.statusBarsPadding().padding(16.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            GlassButton(haze, Lucide.ArrowLeft, "Back", Modifier.clickable { onBack() })
            Spacer(Modifier.weight(1f))
            GlassButton(haze, Lucide.Undo2, "Undo", Modifier.clickable { undo() })
            GlassButton(haze, Lucide.Save, "Auto-save", Modifier.clickable {
                autoSaveEnabled = !autoSaveEnabled
                statusMessage = if (autoSaveEnabled) "Auto-save on" else "Auto-save off"
                if (autoSaveEnabled) scheduleAutoSave()
            }, if (autoSaveEnabled) Accent else Muted)
            Row(Modifier.height(48.dp).clip(CircleShape).background(Ink).clickable(enabled = !isExporting) {
                scope.launch {
                    isExporting = true
                    statusMessage = "Exporting at full resolution…"
                    val saved = FullResExporter.exportFullResolution(context, imageUri, aiPipeline, currentExportSettings())
                    isExporting = false
                    statusMessage = if (saved != null) "Saved to gallery" else "Export failed"
                }
            }.padding(horizontal = 20.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
                Icon(Lucide.Download, null, Modifier.size(18.dp), Color.Black)
                Text(if (isExporting) "Saving…" else "Export", color = Color.Black, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }

        Column(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(12.dp),
            Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
            val toast = if (originalBitmap != null && depthMap == null) "Analyzing portrait…" else statusMessage
            toast?.let { Text(it, Modifier.glass(haze, CircleShape).padding(16.dp, 8.dp), fontSize = 12.sp) }
            GlassButton(haze, Lucide.Layers, "Hold to compare", Modifier.pointerInput(Unit) {
                detectTapGestures(onPress = { compare = true; tryAwaitRelease(); compare = false })
            })
            Column(Modifier.fillMaxWidth().glass(haze, RoundedCornerShape(28.dp)).padding(10.dp)) {
                AnimatedContent(activeTab, label = "tool") { tab ->
                    if (tab == null) Unit
                    else if (tab == ToolTab.RETOUCH) {
                        Column(Modifier.heightIn(max = 190.dp).verticalScroll(rememberScrollState())) {
                            Row(Modifier.horizontalScroll(rememberScrollState()), Arrangement.spacedBy(6.dp)) {
                                Chip("✨ AI Auto", false) { aiAuto() }
                                listOf("Face ◯", "Hand ◯", "Brush", "Erase").forEachIndexed { i, t ->
                                    Chip(t, skinMode == i + 1) {
                                        skinMode = if (skinMode == i + 1) 0 else i + 1
                                        if (skinMode == 1 || skinMode == 2) ensure(skinMode - 1f)
                                    }
                                }
                                Chip("Clear", false) { circles = emptyList(); strokes = emptyList() }
                            }
                            if (skinMode == 1 || skinMode == 2) {
                                val kind = skinMode - 1f
                                val cur = if (circles.getOrNull(selected)?.v == kind) selected else circles.indexOfLast { it.v == kind }
                                Ctl("Strength", if (kind == 0f) faceAmt else handAmt) { hasUserEdited = true; if (kind == 0f) faceAmt = it else handAmt = it }
                                if (cur >= 0) Ctl("Circle size", circles[cur].r, 0.03f..0.6f) { v ->
                                    hasUserEdited = true; circles = circles.toMutableList().also { it[cur] = it[cur].copy(r = v) }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Chip("+ Circle", false) { circles = circles + Spot(.5f, .5f, .15f, kind); selected = circles.lastIndex }
                                    if (cur >= 0) Chip("Remove", false) { circles = circles.filterIndexed { i, _ -> i != cur } }
                                }
                            } else if (skinMode >= 3) {
                                Ctl("Brush size", brushSize, 0.02f..0.2f) { brushSize = it }
                                Ctl("Strength", brushPower, 0.1f..1f) { brushPower = it }
                            } else Ctl("All skin", retouchStrength) { hasUserEdited = true; retouchStrength = it }
                        }
                    } else if (tab == ToolTab.LIPS) {
                        Column {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Heal", "Lighten", "Darken").forEachIndexed { i, t ->
                                    Text(t, Modifier.clip(CircleShape).background(if (dotMode == i) Accent else Color.White.copy(alpha = .1f))
                                        .clickable { dotMode = i }.padding(12.dp, 8.dp), fontSize = 12.sp)
                                }
                            }
                            Ctl("Size", brushSize, 0.01f..0.1f) { brushSize = it }
                        }
                    } else if (tab == ToolTab.FILTERS) {
                        Column(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(presets) { (name, v) ->
                                    val on = adj.contentEquals(v)
                                    Text(name, Modifier.clip(CircleShape).background(if (on) Accent else Color.White.copy(alpha = .1f))
                                        .clickable { hasUserEdited = true; adj = if (on) FloatArray(11) else v.clone() }.padding(14.dp, 10.dp), fontSize = 12.sp)
                                }
                            }
                            listOf("Exposure", "Contrast", "Highlights", "Shadows", "Temperature", "Tint",
                                "Saturation", "Vibrance", "Fade", "Vignette", "Grain").forEachIndexed { i, label ->
                                Ctl(label, adj[i], if (i < 8) -1f..1f else 0f..1f) { v -> hasUserEdited = true; adj = adj.clone().also { it[i] = v } }
                            }
                            Text("Reset adjustments", Modifier.clickable { adj = FloatArray(11) }.padding(vertical = 8.dp), color = Accent, fontSize = 12.sp)
                        }
                    } else if (tab == ToolTab.PRO) {
                        Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Auto retouch" to floatArrayOf(.9f, .45f, .3f, .4f, .25f, 1f),
                                    "Natural" to floatArrayOf(.7f, .25f, .15f, .25f, .1f, .7f),
                                    "Reset" to FloatArray(6)).forEach { (t, preset) ->
                                    Text(t, Modifier.clip(CircleShape).background(Color.White.copy(alpha = .1f))
                                        .clickable { hasUserEdited = true; pro = preset.clone() }
                                        .padding(12.dp, 8.dp), fontSize = 12.sp)
                                }
                            }
                            listOf("Blemishes", "Even tone", "Dodge & burn", "Detail", "Warmth", "AI retouch").forEachIndexed { i, label ->
                                Ctl(label, pro[i]) { v -> hasUserEdited = true; pro = pro.clone().also { it[i] = v } }
                            }
                        }
                    } else if (tab == ToolTab.BOKEH) {
                        Column(Modifier.heightIn(max = 150.dp).verticalScroll(rememberScrollState())) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("Adjust", "Keep sharp", "Add blur", "Reset").forEachIndexed { i, t ->
                                    Text(t, Modifier.clip(CircleShape)
                                        .background(if (brushMode == i) Accent else Color.White.copy(alpha = .1f))
                                        .clickable {
                                            if (i == 3) { brushMask = null; bokehAperture = 0f; focus = 1f; range = .08f; feather = 0f; light = 0f; expand = 0f; brushMode = 0; maskVersion++ } else {
                                                brushMode = i
                                                if (i > 0 && bokehAperture < .05f) { bokehAperture = .4f; hasUserEdited = true }
                                            }
                                        }.padding(10.dp, 8.dp), fontSize = 12.sp)
                                }
                            }
                            if (brushMode == 0) {
                                Ctl("Amount", bokehAperture) { hasUserEdited = true; bokehAperture = it }
                                Ctl("Focus", focus) { hasUserEdited = true; focus = it }
                                Ctl("Depth range", range, 0f..0.5f) { hasUserEdited = true; range = it }
                                Ctl("Soft edge", feather) { hasUserEdited = true; feather = it }
                                Ctl("Subject size", expand, -1f..1f) { hasUserEdited = true; expand = it }
                                Ctl("Bokeh lights", light) { hasUserEdited = true; light = it }
                            } else {
                                Ctl("Brush size", brushSize, 0.02f..0.2f) { brushSize = it }
                                Ctl("Strength", brushPower, 0.1f..1f) { brushPower = it }
                            }
                        }
                    } else {
                        val value = when (tab) {
                            ToolTab.RETOUCH -> retouchStrength
                            ToolTab.EYES -> eyesAmount
                            ToolTab.LIPS -> lipsAmount
                            ToolTab.HAIR -> hairAmount
                            ToolTab.BOKEH -> bokehAperture
                            else -> detailsAmount
                        }
                        Column(Modifier.height(72.dp)) {
                            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                                Text(tab.label, fontWeight = FontWeight.Medium)
                                Text("${(value * 100).toInt()}", color = Muted)
                            }
                            Slider(value, { v ->
                                hasUserEdited = true
                                when (tab) {
                                    ToolTab.RETOUCH -> retouchStrength = v
                                    ToolTab.EYES -> eyesAmount = v
                                    ToolTab.LIPS -> lipsAmount = v
                                    ToolTab.HAIR -> hairAmount = v
                                    ToolTab.BOKEH -> bokehAperture = v
                                    else -> detailsAmount = v
                                }
                            }, colors = SliderDefaults.colors(thumbColor = Ink, activeTrackColor = Accent,
                                inactiveTrackColor = Color.White.copy(alpha = .15f)))
                        }
                    }
                }
                LazyRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(ToolTab.entries) { tab ->
                        val bg by animateColorAsState(if (tab == activeTab) Accent else Color.White.copy(alpha = .08f), label = "dock")
                        Column(Modifier.width(56.dp).clickable { activeTab = if (activeTab == tab) null else tab }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(48.dp).background(bg, CircleShape), Alignment.Center) {
                                Icon(tab.icon, null, Modifier.size(20.dp))
                            }
                            Text(tab.label, fontSize = 11.sp, color = if (tab == activeTab) Ink else Muted, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}
