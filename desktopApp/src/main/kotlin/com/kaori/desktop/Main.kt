package com.kaori.desktop

import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.kaori.shared.ui.KaoriApp

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1240.dp, 840.dp))
    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "Kaori",
    ) {
        KaoriApp()
    }
}
