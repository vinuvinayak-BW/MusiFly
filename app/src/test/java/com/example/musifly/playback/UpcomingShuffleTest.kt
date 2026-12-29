package com.example.musifly.playback

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

class UpcomingShuffleTest {
    @Test fun movesNeverTouchCurrentOrHistory() {
        val items = (0..9).toMutableList()
        upcomingMovePlan(3, items.size, Random(42)).forEach { (from, to) ->
            org.junit.Assert.assertTrue(from > 3 && to > 3)
            items.add(to, items.removeAt(from))
        }
        assertEquals(listOf(0, 1, 2, 3), items.take(4))
        assertEquals((4..9).toSet(), items.drop(4).toSet())
        org.junit.Assert.assertNotEquals((4..9).toList(), items.drop(4))
    }

    @Test fun preservesHistoryAndCurrentBeforeShuffledSuffix() {
        val order = upcomingShuffleOrder(7, 2, listOf(3, 4, 5, 6), Random(42)).toList()
        assertEquals(listOf(0, 1, 2), order.take(3))
        assertEquals(setOf(3, 4, 5, 6), order.drop(3).toSet())
        assertEquals((0..6).toSet(), order.toSet())
    }

    @Test fun handlesPreviouslyShuffledTraversal() {
        val order = upcomingShuffleOrder(5, 3, listOf(0, 4), Random(7)).toList()
        assertEquals(listOf(1, 2, 3), order.take(3))
        assertEquals(setOf(0, 4), order.drop(3).toSet())
    }
}
