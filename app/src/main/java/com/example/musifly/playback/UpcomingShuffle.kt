package com.example.musifly.playback

import kotlin.random.Random

/** Move pairs confined to the suffix after the current media item. */
internal fun upcomingMovePlan(current: Int, count: Int, random: Random = Random.Default): List<Pair<Int, Int>> {
    require(current in 0 until count)
    val order = ((current + 1) until count).toMutableList()
    val shuffled = order.shuffled(random)
    return buildList {
        shuffled.forEachIndexed { destination, item ->
            val source = order.indexOf(item)
            if (source != destination) {
                add((current + 1 + source) to (current + 1 + destination))
                order.add(destination, order.removeAt(source))
            }
        }
    }
}

/** A Media3 shuffle order containing every window exactly once, with current before upcoming. */
internal fun upcomingShuffleOrder(
    count: Int,
    current: Int,
    upcoming: List<Int>,
    random: Random = Random.Default
): IntArray {
    require(current in 0 until count)
    require(upcoming.distinct().size == upcoming.size && upcoming.all { it in 0 until count && it != current })
    val upcomingSet = upcoming.toSet()
    val remaining = (0 until count).filter { it != current && it !in upcomingSet }
    return (remaining + current + upcoming.shuffled(random)).toIntArray()
}
