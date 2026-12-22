package com.ultrahacker.englishadventure.core.ads

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FullScreenAdFrequencyCapTest {

    @Test
    fun `no saved impressions are allowed`() {
        assertNull(FullScreenAdFrequencyCap.blockReason(NOW, FullScreenAdFrequencyState()))
    }

    @Test
    fun `all full-screen formats share the two-impressions-per-day allowance`() {
        val first = FullScreenAdFrequencyCap.recordImpression(NOW, FullScreenAdFrequencyState())
        val secondShownAt = NOW + FullScreenAdFrequencyCap.MINIMUM_INTERVAL_MS
        val second = FullScreenAdFrequencyCap.recordImpression(secondShownAt, first)

        assertEquals(2, second.impressionsToday)
        assertEquals(
            FullScreenAdBlockReason.DAILY_LIMIT,
            FullScreenAdFrequencyCap.blockReason(
                secondShownAt + FullScreenAdFrequencyCap.MINIMUM_INTERVAL_MS,
                second,
            ),
        )
    }

    @Test
    fun `minimum interval blocks early and allows an impression at the boundary`() {
        val state = FullScreenAdFrequencyCap.recordImpression(NOW, FullScreenAdFrequencyState())

        assertEquals(
            FullScreenAdBlockReason.MINIMUM_INTERVAL,
            FullScreenAdFrequencyCap.blockReason(
                NOW + FullScreenAdFrequencyCap.MINIMUM_INTERVAL_MS - 1,
                state,
            ),
        )
        assertNull(
            FullScreenAdFrequencyCap.blockReason(
                NOW + FullScreenAdFrequencyCap.MINIMUM_INTERVAL_MS,
                state,
            ),
        )
    }

    @Test
    fun `daily count resets at UTC midnight but the minimum interval remains in force`() {
        val yesterdayLastMoment = UTC_DAY_MS * 40 - 5 * 60 * 1000
        val yesterday = FullScreenAdFrequencyState(
            utcDay = 39,
            impressionsToday = 2,
            lastShownAtMs = yesterdayLastMoment,
        )
        val fifteenMinutesAfterLastAd = yesterdayLastMoment + 15 * 60 * 1000
        val thirtyFiveMinutesAfterLastAd = yesterdayLastMoment + 35 * 60 * 1000

        assertEquals(
            FullScreenAdBlockReason.MINIMUM_INTERVAL,
            FullScreenAdFrequencyCap.blockReason(fifteenMinutesAfterLastAd, yesterday),
        )
        assertNull(FullScreenAdFrequencyCap.blockReason(thirtyFiveMinutesAfterLastAd, yesterday))

        val nextDayImpression = FullScreenAdFrequencyCap.recordImpression(
            thirtyFiveMinutesAfterLastAd,
            yesterday,
        )
        assertEquals(40L, nextDayImpression.utcDay)
        assertEquals(1, nextDayImpression.impressionsToday)
    }

    @Test
    fun `a clock moved backward is blocked conservatively`() {
        val state = FullScreenAdFrequencyCap.recordImpression(NOW, FullScreenAdFrequencyState())

        assertEquals(
            FullScreenAdBlockReason.MINIMUM_INTERVAL,
            FullScreenAdFrequencyCap.blockReason(NOW - 1, state),
        )
    }

    private companion object {
        const val UTC_DAY_MS = 24L * 60 * 60 * 1000
        const val NOW = UTC_DAY_MS * 100
    }
}
