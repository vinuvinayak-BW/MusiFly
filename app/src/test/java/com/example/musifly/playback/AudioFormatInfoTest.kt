package com.example.musifly.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AudioFormatInfoTest {
    @Test fun losslessRequiresCodecEvidence() {
        listOf("audio/flac", "audio/alac", "audio/raw", "audio/wav").forEach {
            assertTrue(isLosslessAudio(it, ""))
        }
        assertTrue(isLosslessAudio("", "FLAC"))
        assertFalse(isLosslessAudio("audio/mp4a-latm", "mp4a.40.2"))
        assertFalse(isLosslessAudio("audio/opus", "opus"))
        assertFalse(isLosslessAudio("", ""))
    }
}
