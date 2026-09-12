package com.ultrahacker.englishadventure.domain

/**
 * Tiny spaced-repetition scheduler for mistakes/vocab revision.
 */
object SpacedRepetition {

    private val INTERVALS = intArrayOf(1, 2, 4, 7)

    /**
     * Days until the next review after [consecutiveCorrect] consecutive
     * correct answers: 0->1, 1->2, 2->4, 3->7, 4+->15.
     */
    fun nextIntervalDays(consecutiveCorrect: Int): Int =
        if (consecutiveCorrect < INTERVALS.size) INTERVALS[consecutiveCorrect.coerceAtLeast(0)] else 15
}
