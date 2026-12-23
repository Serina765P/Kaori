package com.kaori.shared.core.playback

sealed interface SeekAction {
    data class Direct(val positionMillis: Long) : SeekAction
    data class ReloadWithTimeOffset(val offsetSeconds: Int, val displayPositionMillis: Long) : SeekAction
}

object StreamSeekStrategy {
    fun resolveSeek(
        targetMillis: Long,
        durationMillis: Long,
        acceptRanges: Boolean,
    ): SeekAction {
        val upper = if (durationMillis > 0L) durationMillis else targetMillis.coerceAtLeast(0L)
        val clamped = targetMillis.coerceIn(0L, upper)
        return if (acceptRanges) {
            SeekAction.Direct(clamped)
        } else {
            SeekAction.ReloadWithTimeOffset(
                offsetSeconds = (clamped / 1000L).toInt(),
                displayPositionMillis = clamped,
            )
        }
    }
}
