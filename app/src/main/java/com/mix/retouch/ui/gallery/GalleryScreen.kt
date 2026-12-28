package com.mix.retouch.ui.gallery

import android.net.Uri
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
fun GalleryScreen(onImageSelected: (Uri) -> Unit) {
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) {
        it?.let(onImageSelected)
    }
    Box(Modifier.fillMaxSize().background(Bg)) {
        Image(painterResource(R.drawable.hero), null,
            Modifier.align(Alignment.TopCenter).statusBarsPadding().fillMaxWidth().aspectRatio(1f))
        Column(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(24.dp)) {
            Text("Retouch", fontFamily = Display, fontSize = 56.sp, letterSpacing = (-2).sp)
            Text("Studio-grade portraits, on your phone.", color = Muted, fontSize = 15.sp)
            Spacer(Modifier.height(24.dp))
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
