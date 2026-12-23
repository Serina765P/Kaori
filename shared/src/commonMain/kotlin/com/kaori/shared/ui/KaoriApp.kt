package com.kaori.shared.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.kaori.shared.core.data.KaoriSettingsRepository
import com.kaori.shared.core.data.createPlatformSettingsStorage
import com.kaori.shared.state.KaoriAppController
import com.kaori.shared.state.KaoriUiState
import com.kaori.shared.theme.LocalKaoriResolvedTheme
import com.kaori.shared.theme.NaviGlassTheme

@Composable
fun KaoriApp(
    initialState: KaoriUiState = KaoriUiState(),
    onResolvedDarkThemeChanged: (Boolean) -> Unit = {},
) {
    val settingsRepository = remember { KaoriSettingsRepository(createPlatformSettingsStorage()) }
    val controller = remember(initialState) {
        KaoriAppController(initialState = initialState, settingsRepository = settingsRepository)
    }
    DisposableEffect(controller) {
        onDispose { controller.close() }
    }
    val state by controller.state.collectAsState()

    NaviGlassTheme(appearance = state.appearance) {
        val resolved = LocalKaoriResolvedTheme.current
        LaunchedEffect(resolved.darkTheme) {
            onResolvedDarkThemeChanged(resolved.darkTheme)
        }
        KaoriShell(state = state, controller = controller)
    }
}
