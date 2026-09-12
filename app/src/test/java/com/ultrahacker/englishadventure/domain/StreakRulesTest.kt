package com.ultrahacker.englishadventure.domain

import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Coverage for domain/StreakRules.kt: milestone rewards, IST day keys around
 * midnight, and ISO date-key comparisons across month/year boundaries.
 */
class StreakRulesTest {

    /** requireNotNull keeps the milestone assertions one-liner clean. */
    private fun milestone(day: Int) = requireNotNull(StreakRules.milestoneFor(day)) {
        "day $day must be a supported milestone"
    }

    // ---- Milestone table --------------------------------------------------------

    @Test
    fun `day 2 hits no milestone`() {
        assertNull(StreakRules.milestoneFor(2))
    }

    @Test
    fun `day 3 milestone pays 20xp and 5 stars`() {
        val m = milestone(3)
        assertEquals(3, m.day)
        assertEquals(20, m.xp)
        assertEquals(5, m.stars)
    }

    @Test
    fun `day 7 milestone pays 50xp and 10 stars`() {
        val m = milestone(7)
        assertEquals(50, m.xp)
        assertEquals(10, m.stars)
    }

    @Test
    fun `day 13 hits no milestone`() {
        assertNull(StreakRules.milestoneFor(13))
    }

    @Test
    fun `day 14 milestone pays 100xp and 20 stars`() {
        val m = milestone(14)
        assertEquals(100, m.xp)
        assertEquals(20, m.stars)
    }

    @Test
    fun `day 29 hits no milestone`() {
        assertNull(StreakRules.milestoneFor(29))
    }

    @Test
    fun `day 30 milestone pays 200xp and 40 stars`() {
        val m = milestone(30)
        assertEquals(200, m.xp)
        assertEquals(40, m.stars)
    }

    @Test
    fun `day 59 hits no milestone`() {
        assertNull(StreakRules.milestoneFor(59))
    }

    @Test
    fun `day 60 milestone pays 400xp and 80 stars`() {
        val m = milestone(60)
        assertEquals(400, m.xp)
        assertEquals(80, m.stars)
    }

    @Test
    fun `day 99 hits no milestone`() {
        assertNull(StreakRules.milestoneFor(99))
    }

    @Test
    fun `day 100 milestone pays 600xp and 120 stars`() {
        val m = milestone(100)
        assertEquals(600, m.xp)
        assertEquals(120, m.stars)
    }

    @Test
    fun `day 101 hits no milestone`() {
        assertNull(StreakRules.milestoneFor(101))
    }

    @Test
    fun `milestone days list matches the shipped ladder`() {
        assertEquals(listOf(3, 7, 14, 30, 60, 100), StreakRules.milestoneDays())
    }

    // ---- Day keys around IST midnight -------------------------------------------

    @Test
    fun `one second before IST midnight stays on the previous day`() {
        val epochMs = Instant.parse("2025-06-01T18:29:59Z").toEpochMilli()
        assertEquals("2025-06-01", StreakRules.todayKey(epochMs)) // default IST offset
    }

    @Test
    fun `exactly IST midnight rolls the calendar day`() {
        val epochMs = Instant.parse("2025-06-01T18:30:00Z").toEpochMilli()
        assertEquals("2025-06-02", StreakRules.todayKey(epochMs))
        // Same instant expressed in UTC is still June 1st — offsets matter.
        assertEquals("2025-06-01", StreakRules.todayKey(epochMs, utcOffsetMin = 0))
    }

    @Test
    fun `one second after IST midnight is already the next day`() {
        val epochMs = Instant.parse("2025-06-01T18:30:01Z").toEpochMilli()
        assertEquals("2025-06-02", StreakRules.todayKey(epochMs))
    }

    @Test
    fun `IST year boundary - Dec 31 evening becomes Jan 1`() {
        val epochMs = Instant.parse("2025-12-31T18:30:00Z").toEpochMilli()
        assertEquals("2026-01-01", StreakRules.todayKey(epochMs))
    }

    @Test
    fun `yesterdayKey subtracts 24 hours in the same zone`() {
        val epochMs = Instant.parse("2025-06-02T05:00:00Z").toEpochMilli() // 10:30 IST Jun 2
        assertEquals("2025-06-01", StreakRules.yesterdayKey(epochMs))
    }

    @Test
    fun `default offset constant is IST`() {
        assertEquals(330, StreakRules.DEFAULT_UTC_OFFSET_MIN)
    }

    // ---- Key comparisons ------------------------------------------------------------

    @Test
    fun `consecutive days detected including month rollover`() {
        assertTrue(StreakRules.isConsecutiveDay("2025-05-31", "2025-06-01"))
    }

    @Test
    fun `consecutive days detected including year rollover`() {
        assertTrue(StreakRules.isConsecutiveDay("2025-12-31", "2026-01-01"))
    }

    @Test
    fun `gap of two days is not consecutive`() {
        assertFalse(StreakRules.isConsecutiveDay("2025-06-01", "2025-06-03"))
    }

    @Test
    fun `blank keys are never consecutive nor same-day`() {
        assertFalse(StreakRules.isConsecutiveDay("", "2025-06-01"))
        assertFalse(StreakRules.isSameDay("", ""))
    }

    @Test
    fun `same day comparison is exact-match`() {
        assertTrue(StreakRules.isSameDay("2025-06-02", "2025-06-02"))
        assertFalse(StreakRules.isSameDay("2025-06-02", "2025-06-03"))
    }
}
