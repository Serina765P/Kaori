package com.kaori.shared.core.playback

import kotlin.concurrent.Volatile

/**
 * Bridge allowing Android's [KaoriMediaSessionService] (notification, lockscreen, Bluetooth)
 * to delegate Next/Previous skip commands directly to Kaori's queue controller.
 */
object KaoriMediaSessionActions {
    @Volatile
    var onSkipNext: (() -> Unit)? = null

    @Volatile
    var onSkipPrevious: (() -> Unit)? = null

    @Volatile
    private var activeOwner: Any? = null

    fun register(
        owner: Any,
        onSkipNext: () -> Unit,
        onSkipPrevious: () -> Unit,
    ) {
        activeOwner = owner
        this.onSkipNext = onSkipNext
        this.onSkipPrevious = onSkipPrevious
    }

    fun clear(owner: Any) {
        if (activeOwner === owner) {
            activeOwner = null
            onSkipNext = null
            onSkipPrevious = null
        }
    }
}
