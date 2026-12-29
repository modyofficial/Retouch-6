package com.mix.retouch

import android.net.Uri
import android.os.Bundle
import androidx.activity.*
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.Crossfade
import androidx.compose.runtime.*
import com.mix.retouch.core.Session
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
                val prefs = remember { getSharedPreferences("session", MODE_PRIVATE) }
                var uri by remember { mutableStateOf<Uri?>(Session.current(this)) }
                var screen by remember { mutableStateOf(if (prefs.getBoolean("open", false) && uri != null) "editor" else "splash") }
                LaunchedEffect(screen) { if (screen != "splash") prefs.edit().putBoolean("open", screen == "editor").apply() }
                BackHandler(screen == "editor") { screen = "gallery" }
                BackHandler(screen == "gallery") { moveTaskToBack(true) }
                Crossfade(screen, label = "screen") { s ->
                    when (s) {
                        "splash" -> SplashScreen { screen = "gallery" }
                        "gallery" -> GalleryScreen(resume = uri?.let { { screen = "editor" } }) { picked ->
                            Session.start(this@MainActivity, picked)?.let { uri = it; screen = "editor" }
                        }
                        else -> uri?.let { EditorScreen(it) { screen = "gallery" } }
                    }
                }
            }
        }
    }
}
