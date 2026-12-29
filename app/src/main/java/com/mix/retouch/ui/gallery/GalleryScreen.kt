package com.mix.retouch.ui.gallery

import android.net.Uri
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import com.composables.icons.lucide.*
import com.mix.retouch.R
import com.mix.retouch.ui.*
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// System photo picker: no storage permission needed
@Composable
fun GalleryScreen(resume: (() -> Unit)? = null, onImageSelected: (Uri) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        it?.let(onImageSelected)
    }
    Box(Modifier.fillMaxSize().background(Bg)) {
        // Full frame at the video's own 4:3 shape, above the photo picker button
        LoopingVideo("intro.mp4", 4f / 3f, Modifier.align(Alignment.Center).fillMaxWidth().aspectRatio(4f / 3f))
        Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(24.dp)) {
            resume?.let { go ->
                Text("Continue last edit", Modifier.padding(bottom = 12.dp).clip(CircleShape).background(Color.White.copy(alpha = .14f))
                    .clickable { go() }.padding(20.dp, 12.dp), color = Ink)
            }
            Row(
                Modifier.fillMaxWidth().clip(CircleShape).background(Ink)
                    .clickable { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    .padding(start = 24.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Open photo", color = Color.Black, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
                Box(Modifier.size(44.dp).background(Accent, CircleShape), Alignment.Center) {
                    Icon(Lucide.ImagePlus, null, tint = Color.White)
                }
            }
        }
    }
}
