package com.mix.retouch

import android.net.Uri
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.*
import com.mix.retouch.ui.RetouchTheme
import com.mix.retouch.ui.editor.EditorScreen
import com.mix.retouch.ui.gallery.GalleryScreen
import com.mix.retouch.ui.splash.SplashScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent {
            RetouchTheme {
                var screen by remember { mutableStateOf("splash") }
                var uri by remember { mutableStateOf<Uri?>(null) }
                BackHandler(screen == "editor") { screen = "gallery" }
                Crossfade(screen, label = "screen") { s ->
                    when (s) {
                        "splash" -> SplashScreen { screen = "gallery" }
                        "gallery" -> GalleryScreen { uri = it; screen = "editor" }
                        else -> uri?.let { EditorScreen(it) { screen = "gallery" } }
                    }
                }
            }
        }
    }
}
