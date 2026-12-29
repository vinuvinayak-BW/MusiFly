package com.example.musifly.playback

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackRepeatStateTest {
    @After fun cleanup() = PlaybackRepeatState.reset()

    @Test fun allowsThreeReplaysAndThenStopsCounting() {
        PlaybackRepeatState.reset()
        PlaybackRepeatState.toggle()
        assertTrue(PlaybackRepeatState.isRepeatEnabled.value)
        for (count in 1..3) {
            assertTrue(PlaybackRepeatState.recordReplay())
            assertEquals(count, PlaybackRepeatState.repeatCount.value)
        }
        assertFalse(PlaybackRepeatState.recordReplay())
        PlaybackRepeatState.reset()
        assertFalse(PlaybackRepeatState.isRepeatEnabled.value)
        assertEquals(0, PlaybackRepeatState.repeatCount.value)
    }
}
