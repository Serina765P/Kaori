package com.kaori.shared.ui.platform

import androidx.compose.runtime.Composable

@Composable
expect fun KaoriBackHandler(enabled: Boolean, onBack: () -> Unit)
