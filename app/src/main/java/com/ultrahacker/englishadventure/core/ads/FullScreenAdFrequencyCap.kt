package com.ultrahacker.englishadventure.core.ads

/** Why a full-screen impression is currently blocked by the shared frequency cap. */
internal enum class FullScreenAdBlockReason {
    DAILY_LIMIT,
    MINIMUM_INTERVAL,
}

/** Persisted values shared by app-open, interstitial, and rewarded interstitial ads. */
internal data class FullScreenAdFrequencyState(
    val utcDay: Long = NO_SAVED_DAY,
    val impressionsToday: Int = 0,
    val lastShownAtMs: Long = NO_SAVED_TIMESTAMP,
) {
    companion object {
        const val NO_SAVED_DAY = -1L
        const val NO_SAVED_TIMESTAMP = 0L
    }
}

/**
 * Conservative, format-agnostic limits for full-screen ads: no more than two
 * impressions per UTC calendar day, and at least 30 minutes between impressions.
 * This pure policy is kept separate so its boundary behavior can be unit-tested.
 */
internal object FullScreenAdFrequencyCap {
    const val MAX_IMPRESSIONS_PER_UTC_DAY = 2
    const val MINIMUM_INTERVAL_MS = 30L * 60 * 1000
    private const val MILLIS_PER_UTC_DAY = 24L * 60 * 60 * 1000

    fun blockReason(nowMs: Long, state: FullScreenAdFrequencyState): FullScreenAdBlockReason? {
        val todayUtc = nowMs / MILLIS_PER_UTC_DAY
        if (state.utcDay == todayUtc && state.impressionsToday >= MAX_IMPRESSIONS_PER_UTC_DAY) {
            return FullScreenAdBlockReason.DAILY_LIMIT
        }

        val lastShownAtMs = state.lastShownAtMs
        if (lastShownAtMs != FullScreenAdFrequencyState.NO_SAVED_TIMESTAMP &&
            (nowMs < lastShownAtMs || nowMs - lastShownAtMs < MINIMUM_INTERVAL_MS)
        ) {
            return FullScreenAdBlockReason.MINIMUM_INTERVAL
        }
        return null
    }

    fun recordImpression(nowMs: Long, state: FullScreenAdFrequencyState): FullScreenAdFrequencyState {
        val todayUtc = nowMs / MILLIS_PER_UTC_DAY
        val countToday = if (state.utcDay == todayUtc) state.impressionsToday.coerceAtLeast(0) else 0
        return FullScreenAdFrequencyState(
            utcDay = todayUtc,
            impressionsToday = countToday + 1,
            lastShownAtMs = nowMs,
        )
    }
}
