package com.mix.retouch.ui.editor

import android.graphics.Bitmap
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
    RETOUCH("Skin", Lucide.Sparkles), EYES("Eyes", Lucide.Eye), LIPS("Lips", Lucide.Smile),
    HAIR("Hair", Lucide.Scissors), BOKEH("Blur", Lucide.Aperture),
    DETAILS("Sharpen", Lucide.Focus), FILTERS("Looks", Lucide.Palette)
}

@Composable
private fun GlassButton(haze: HazeState, icon: ImageVector, label: String, modifier: Modifier, tint: Color = Ink) {
    Box(Modifier.size(48.dp).glass(haze, CircleShape).then(modifier), Alignment.Center) {
        Icon(icon, label, Modifier.size(20.dp), tint)
    }
}

@Composable
fun EditorScreen(imageUri: Uri, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val aiPipeline = remember(context) { AiVisionPipeline(context) }

    var originalBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var displayBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var faceMasks by remember { mutableStateOf<FaceMasks?>(null) }
    var depthMap by remember { mutableStateOf<ByteArray?>(null) }
    var activeTab by remember { mutableStateOf(ToolTab.RETOUCH) }
    var selectedFilter by remember { mutableStateOf<ProFilter?>(null) }

    var retouchStrength by remember { mutableFloatStateOf(0f) }
    var eyesAmount by remember { mutableFloatStateOf(0f) }
    var lipsAmount by remember { mutableFloatStateOf(0f) }
    var hairAmount by remember { mutableFloatStateOf(0f) }
    var bokehAperture by remember { mutableFloatStateOf(0f) }
    var detailsAmount by remember { mutableFloatStateOf(0f) }

    var autoSaveEnabled by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var autoSaveJob by remember { mutableStateOf<Job?>(null) }
    var hasUserEdited by remember { mutableStateOf(false) }

    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    fun currentExportSettings() = ExportSettings(
        retouchStrength = retouchStrength,
        eyesAmount = eyesAmount,
        lipsAmount = lipsAmount,
        hairAmount = hairAmount,
        bokehAperture = bokehAperture,
        detailsAmount = detailsAmount,
        selectedFilter = selectedFilter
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
                faceMasks = aiPipeline.generateAllMasks(bmp)
                depthMap = aiPipeline.generateDepthMap(bmp)
            }
        }
    }

    LaunchedEffect(retouchStrength, eyesAmount, lipsAmount, hairAmount, bokehAperture, detailsAmount, selectedFilter, faceMasks, depthMap) {
        val base = originalBitmap ?: return@LaunchedEffect
        val masks = faceMasks
        delay(80)
        withContext(Dispatchers.Default) {
            val working = base.copy(Bitmap.Config.ARGB_8888, true)
            if (retouchStrength > 0.01f) {
                NativeRetouchEngine.nativeFrequencySeparation(working, masks?.skinMask, retouchStrength)
            }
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
                NativeRetouchEngine.nativeDepthBokeh(working, depthMap, bokehAperture, 1.0f)
            }
            selectedFilter?.let { filter ->
                val canvas = Canvas(working)
                val paint = Paint().apply {
                    colorFilter = ColorMatrixColorFilter(filter.matrix)
                }
                canvas.drawBitmap(working, 0f, 0f, paint)
            }
            displayBitmap = working
        }
        if (hasUserEdited) {
            scheduleAutoSave()
        }
    }

    val haze = remember { HazeState() }
    var compare by remember { mutableStateOf(false) }
    LaunchedEffect(statusMessage, isExporting) {
        if (!isExporting && statusMessage != null) { delay(2500); statusMessage = null }
    }

    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().haze(haze).background(Bg).pointerInput(Unit) {
            detectTransformGestures { _, pan, zoom, _ ->
                scale = (scale * zoom).coerceIn(1f, 6f)
                offset = if (scale == 1f) Offset.Zero else offset + pan
            }
        }) {
            (if (compare) originalBitmap else displayBitmap)?.let {
                Image(it.asImageBitmap(), null, contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y
                    })
            }
        }

        Row(Modifier.statusBarsPadding().padding(16.dp).fillMaxWidth(), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
            GlassButton(haze, Lucide.ArrowLeft, "Back", Modifier.clickable { onBack() })
            Spacer(Modifier.weight(1f))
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
            Column(Modifier.fillMaxWidth().glass(haze, RoundedCornerShape(32.dp)).padding(16.dp)) {
                AnimatedContent(activeTab, label = "tool") { tab ->
                    if (tab == ToolTab.FILTERS) {
                        LazyRow(Modifier.height(72.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            items(LutPresets.top10) { preset ->
                                val on = selectedFilter?.id == preset.id
                                Text(preset.name, Modifier.clip(CircleShape)
                                    .background(if (on) Accent else Color.White.copy(alpha = .1f))
                                    .clickable { hasUserEdited = true; selectedFilter = if (on) null else preset }
                                    .padding(16.dp, 10.dp), fontSize = 13.sp)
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
                        Column(Modifier.width(56.dp).clickable { activeTab = tab }, horizontalAlignment = Alignment.CenterHorizontally) {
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
