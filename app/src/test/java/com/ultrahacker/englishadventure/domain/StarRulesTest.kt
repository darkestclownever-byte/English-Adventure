package com.ultrahacker.englishadventure.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Boundary coverage for domain/StarRules.kt.
 *
 * Normal ladder: >=90 -> 3, >=75 -> 2, >=50 -> 1, else 0.
 * Boss ladder:   >=90 -> 5, >=75 -> 4, >=60 -> 3, >=45 -> 2, >=30 -> 1, else 0.
 */
class StarRulesTest {

    // ---- Normal levels -------------------------------------------------------

    @Test
    fun `normal - zero stars below pass floor`() {
        assertEquals(0, StarRules.scoreToStars(49, isBoss = false))
        assertEquals(0, StarRules.scoreToStars(0, isBoss = false))
    }

    @Test
    fun `normal - one star at exactly 50`() {
        assertEquals(1, StarRules.scoreToStars(50, isBoss = false))
    }

    @Test
    fun `normal - boundary 49 vs 50`() {
        assertEquals(0, StarRules.scoreToStars(49, isBoss = false))
        assertEquals(1, StarRules.scoreToStars(50, isBoss = false))
    }

    @Test
    fun `normal - boundary 74 vs 75`() {
        assertEquals(1, StarRules.scoreToStars(74, isBoss = false))
        assertEquals(2, StarRules.scoreToStars(75, isBoss = false))
    }

    @Test
    fun `normal - boundary 89 vs 90`() {
        assertEquals(2, StarRules.scoreToStars(89, isBoss = false))
        assertEquals(3, StarRules.scoreToStars(90, isBoss = false))
    }

    @Test
    fun `normal - perfect caps at three`() {
        assertEquals(3, StarRules.scoreToStars(100, isBoss = false))
    }

    @Test
    fun `normal - inputs clamp into 0 to 100`() {
        assertEquals(0, StarRules.scoreToStars(-7, isBoss = false))
        assertEquals(3, StarRules.scoreToStars(105, isBoss = false))
    }

    // ---- Boss levels ---------------------------------------------------------

    @Test
    fun `boss - zero stars below 30`() {
        assertEquals(0, StarRules.scoreToStars(29, isBoss = true))
    }

    @Test
    fun `boss - boundary 29 vs 30`() {
        assertEquals(0, StarRules.scoreToStars(29, isBoss = true))
        assertEquals(1, StarRules.scoreToStars(30, isBoss = true))
    }

    @Test
    fun `boss - boundary 44 vs 45`() {
        assertEquals(1, StarRules.scoreToStars(44, isBoss = true))
        assertEquals(2, StarRules.scoreToStars(45, isBoss = true))
    }

    @Test
    fun `boss - boundary 59 vs 60`() {
        assertEquals(2, StarRules.scoreToStars(59, isBoss = true))
        assertEquals(3, StarRules.scoreToStars(60, isBoss = true))
    }

    @Test
    fun `boss - boundary 74 vs 75`() {
        assertEquals(3, StarRules.scoreToStars(74, isBoss = true))
        assertEquals(4, StarRules.scoreToStars(75, isBoss = true))
    }

    @Test
    fun `boss - boundary 89 vs 90`() {
        assertEquals(4, StarRules.scoreToStars(89, isBoss = true))
        assertEquals(5, StarRules.scoreToStars(90, isBoss = true))
    }

    @Test
    fun `boss - perfect caps at five`() {
        assertEquals(5, StarRules.scoreToStars(100, isBoss = true))
    }
}
