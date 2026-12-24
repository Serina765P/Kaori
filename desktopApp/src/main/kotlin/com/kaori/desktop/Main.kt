package com.kaori.desktop

import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.loadImageBitmap
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.kaori.shared.ui.KaoriApp

fun main() = application {
    val windowState = rememberWindowState(size = DpSize(1240.dp, 840.dp))
    val windowIcon = remember {
        runCatching {
            Thread.currentThread().contextClassLoader
                ?.getResourceAsStream("kaori_icon.png")
                ?.use { stream -> BitmapPainter(loadImageBitmap(stream)) }
        }.getOrNull()
    }
    Window(
        onCloseRequest = ::exitApplication,
        state = windowState,
        title = "Kaori",
        icon = windowIcon,
    ) {
        KaoriApp()
    }
}
