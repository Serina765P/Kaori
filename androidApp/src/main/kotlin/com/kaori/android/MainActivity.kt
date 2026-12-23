package com.kaori.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import com.kaori.shared.core.data.initKaoriAndroidSettingsStorage
import com.kaori.shared.core.playback.initKaoriAndroidAudioEngine
import com.kaori.shared.ui.KaoriApp

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        initKaoriAndroidSettingsStorage(applicationContext)
        initKaoriAndroidAudioEngine(applicationContext)
        enableEdgeToEdge()
        setContent {
            KaoriApp(
                onResolvedDarkThemeChanged = { darkTheme ->
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = !darkTheme
                        isAppearanceLightNavigationBars = !darkTheme
                    }
                },
            )
        }
    }
}
