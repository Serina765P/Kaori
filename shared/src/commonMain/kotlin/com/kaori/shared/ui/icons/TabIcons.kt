package com.kaori.shared.ui.icons

import androidx.compose.ui.graphics.vector.ImageVector
import com.kaori.shared.state.KaoriTab

val KaoriTab.icon: ImageVector
    get() = when (this) {
        KaoriTab.Home -> KaoriIcons.Home
        KaoriTab.Library -> KaoriIcons.Library
        KaoriTab.Search -> KaoriIcons.Search
        KaoriTab.Settings -> KaoriIcons.Settings
    }
