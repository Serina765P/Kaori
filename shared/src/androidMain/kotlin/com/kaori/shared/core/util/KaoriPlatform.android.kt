package com.kaori.shared.core.util

import android.os.Build

actual fun kaoriPlatformDisplayName(): String {
    val release = Build.VERSION.RELEASE.trim()
    return if (release.isEmpty()) "Android" else "Android $release"
}
