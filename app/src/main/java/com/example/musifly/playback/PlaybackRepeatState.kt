package com.example.musifly.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Process-wide state shared by the Now Playing controls and the playback service. */
object PlaybackRepeatState {
    const val MAX_REPEATS = 3
    private val enabled = MutableStateFlow(false)
    private val count = MutableStateFlow(0)
    val isRepeatEnabled: StateFlow<Boolean> = enabled.asStateFlow()
    val repeatCount: StateFlow<Int> = count.asStateFlow()

    @Synchronized
    fun toggle() {
        count.value = 0
        enabled.value = !enabled.value
    }

    @Synchronized
    fun reset() {
        enabled.value = false
        count.value = 0
    }

    @Synchronized
    fun recordReplay(): Boolean {
        if (!enabled.value || count.value >= MAX_REPEATS) return false
        count.value += 1
        return true
    }
}
