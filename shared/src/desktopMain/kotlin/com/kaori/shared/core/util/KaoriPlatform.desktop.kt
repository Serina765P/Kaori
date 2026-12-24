package com.kaori.shared.core.util

actual fun kaoriPlatformDisplayName(): String =
    System.getProperty("os.name")?.trim()?.takeIf { it.isNotEmpty() } ?: "Desktop"
