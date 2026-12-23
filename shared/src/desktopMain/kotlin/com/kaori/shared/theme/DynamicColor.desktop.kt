package com.kaori.shared.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable

@Composable
actual fun dynamicColorScheme(darkTheme: Boolean): ColorScheme? = null

actual fun isDynamicColorAvailable(): Boolean = false
