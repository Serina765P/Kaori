package com.kaori.shared.core.playback

import android.content.Context

@Volatile
private var kaoriAudioContext: Context? = null

fun initKaoriAndroidAudioEngine(context: Context) {
    kaoriAudioContext = context.applicationContext
}

actual fun createPlatformAudioPlayerEngine(): AudioPlayerEngine {
    val context = kaoriAudioContext ?: return NoOpAudioPlayerEngine()
    return AndroidAudioPlayerEngine(context)
}
