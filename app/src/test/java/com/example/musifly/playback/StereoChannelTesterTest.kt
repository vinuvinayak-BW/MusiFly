package com.example.musifly.devices

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StereoChannelTesterTest {
    @Test fun toneHasExpectedLengthAndChannelIsolation() {
        val left = StereoChannelTester.stereoTestSamples(StereoTestChannel.LEFT)
        val right = StereoChannelTester.stereoTestSamples(StereoTestChannel.RIGHT)
        val both = StereoChannelTester.stereoTestSamples(StereoTestChannel.BOTH)
        assertEquals(44_100 * 3, left.size)
        assertTrue(left.indices.any { it % 2 == 0 && left[it].toInt() != 0 })
        assertTrue(left.indices.all { if (it % 2 == 1) left[it].toInt() == 0 else left[it] == both[it] })
        assertTrue(right.indices.all { if (it % 2 == 0) right[it].toInt() == 0 else right[it] == both[it] })
        assertTrue(both.indices.step(2).all { both[it] == both[it + 1] })
        assertEquals(0, left.first().toInt())
        assertEquals(0, right.last().toInt())
    }
}
