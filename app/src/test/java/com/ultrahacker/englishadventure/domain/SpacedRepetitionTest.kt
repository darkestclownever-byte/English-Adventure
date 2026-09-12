package com.ultrahacker.englishadventure.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Interval ladder for domain/SpacedRepetition.kt.
 *
 * DEVIATION NOTE: the shipped ladder is 1 -> 2 -> 4 -> 7 -> 15 days
 * (consecutiveCorrect 0..4+, clamped at 15). There is no repeated-7 step as
 * once sketched ("1,2,4,7,7,15"); these tests pin the real contract.
 */
class SpacedRepetitionTest {

    @Test
    fun `zero consecutive correct resurfaces in 1 day`() {
        assertEquals(1, SpacedRepetition.nextIntervalDays(0))
    }

    @Test
    fun `one correct resurfaces in 2 days`() {
        assertEquals(2, SpacedRepetition.nextIntervalDays(1))
    }

    @Test
    fun `two correct resurface in 4 days`() {
        assertEquals(4, SpacedRepetition.nextIntervalDays(2))
    }

    @Test
    fun `three correct resurface in 7 days`() {
        assertEquals(7, SpacedRepetition.nextIntervalDays(3))
    }

    @Test
    fun `four or more correct clamp at 15 days`() {
        assertEquals(15, SpacedRepetition.nextIntervalDays(4))
        assertEquals(15, SpacedRepetition.nextIntervalDays(9))
        assertEquals(15, SpacedRepetition.nextIntervalDays(100))
    }

    @Test
    fun `negative input clamps up to the 1-day interval`() {
        assertEquals(1, SpacedRepetition.nextIntervalDays(-3))
    }

    @Test
    fun `full sequence matches the shipped ladder`() {
        val actual = (0..5).map(SpacedRepetition::nextIntervalDays)
        assertEquals(listOf(1, 2, 4, 7, 15, 15), actual)
    }
}
