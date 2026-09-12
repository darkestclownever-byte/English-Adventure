package com.ultrahacker.englishadventure.domain

import com.ultrahacker.englishadventure.data.model.AttemptKinds
import com.ultrahacker.englishadventure.data.model.AttemptRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Behavioural coverage for domain/RewardEngine.kt.
 *
 * The engine exposes an injectable clock ([RewardEngine.computeReward]'s
 * nowEpochMs/todayDayKey parameters), so duplicate-window and once-per-day
 * game-star logic are fully deterministic here — no System.currentTimeMillis
 * limitation applies. Internal trackers are cleared between tests via
 * resetInternalState().
 */
class RewardEngineTest {

    private companion object {
        const val T0 = 1_700_000_000_000L
        const val DAY = "2025-06-02"
        // Tests always exercise the production threshold (1200ms/question) so the
        // anti-cheat math stays validated. Debug builds use 800ms at runtime.
        const val VALID_DURATION = 6_000L

        /** Too-fast boundary: just below 5 * 1200ms = 6000ms. */
        const val TOO_FAST_DURATION = 5_999L

        /** Duplicate window from RewardEngine: same item + score within 3000ms. */
        const val DUPLICATE_WINDOW = 3_000L

        /** Production anti-cheat threshold used by the helper. */
        const val PRODUCTION_THRESHOLD_MS: Long = 1_200L
    }

    @Before
    fun resetTrackers() {
        RewardEngine.resetInternalState()
    }

    private fun req(
        item: String = "level_w1_l1",
        kind: String = AttemptKinds.LEVEL,
        score: Int = 80,
        correct: Int = 4,
        total: Int = 5,
        durationMs: Long = VALID_DURATION,
        clientEpochMs: Long = T0,
    ) = AttemptRequest(
        levelOrItemId = item,
        kind = kind,
        scorePct = score,
        correct = correct,
        total = total,
        durationMs = durationMs,
        clientEpochMs = clientEpochMs,
    )

    private fun reward(
        attempt: AttemptRequest,
        isBoss: Boolean = false,
        prevBest: Int? = null,
        now: Long = T0,
        day: String = DAY,
    ) = RewardEngine.computeReward(attempt, isBoss, prevBest, now, day, minMsPerQuestionOverride = PRODUCTION_THRESHOLD_MS)

    // ---- XP table -------------------------------------------------------------

    @Test
    fun `lesson pass grants base 20 xp and 1 star`() {
        val r = reward(req(score = 70))
        assertTrue(r.accepted)
        assertEquals(20, r.xpAwarded)
        assertEquals(1, r.starsAwarded)
        assertTrue(r.rejectReason.isEmpty())
    }

    @Test
    fun `lesson pass boundary - 49 fails silently with zero xp`() {
        val r = reward(req(score = 49))
        assertTrue(r.accepted) // below-pass is still a valid, accepted attempt
        assertEquals(0, r.xpAwarded)
        assertEquals(0, r.starsAwarded)
    }

    @Test
    fun `lesson pass boundary - 50 passes`() {
        val r = reward(req(score = 50))
        assertTrue(r.accepted)
        assertEquals(20, r.xpAwarded)
        assertEquals(1, r.starsAwarded)
    }

    @Test
    fun `perfect lesson at 90 earns bonus - 20 plus 30 equals 50 xp`() {
        val r = reward(req(score = 90))
        assertTrue(r.accepted)
        assertEquals(50, r.xpAwarded)
        assertEquals(3, r.starsAwarded)
    }

    @Test
    fun `boss pass at 30 grants flat 100 xp`() {
        val r = reward(req(item = "boss_w1", score = 30), isBoss = true)
        assertTrue(r.accepted)
        assertEquals(100, r.xpAwarded)
        assertEquals(1, r.starsAwarded)
    }

    @Test
    fun `boss below 30 grants nothing but stays accepted`() {
        val r = reward(req(item = "boss_w1", score = 29), isBoss = true)
        assertTrue(r.accepted)
        assertEquals(0, r.xpAwarded)
        assertEquals(0, r.starsAwarded)
    }

    @Test
    fun `boss never receives the perfect bonus`() {
        val r = reward(req(item = "boss_w1", score = 95), isBoss = true)
        assertTrue(r.accepted)
        assertEquals(100, r.xpAwarded)
        assertEquals(5, r.starsAwarded)
    }

    @Test
    fun `game kind awards fixed 15 xp`() {
        val r = reward(req(item = "game_catch", kind = AttemptKinds.GAME, score = 66))
        assertTrue(r.accepted)
        assertEquals(15, r.xpAwarded)
    }

    @Test
    fun `story kind awards fixed 30 xp`() {
        val r = reward(req(item = "story_pets", kind = AttemptKinds.STORY, score = 88))
        assertTrue(r.accepted)
        assertEquals(30, r.xpAwarded)
        assertEquals(0, r.starsAwarded)
    }

    @Test
    fun `daily challenge awards 100 xp`() {
        val r = reward(req(item = "daily_2025-06-02", kind = AttemptKinds.DAILY, score = 100))
        assertTrue(r.accepted)
        assertEquals(100, r.xpAwarded)
    }

    @Test
    fun `revision kind awards 10 xp`() {
        val r = reward(req(item = "rev_tenses", kind = AttemptKinds.REVISION, score = 55))
        assertTrue(r.accepted)
        assertEquals(10, r.xpAwarded)
    }

    // ---- Anti-cheat gates ------------------------------------------------------

    @Test
    fun `scorePct -1 rejected as invalid_score`() {
        val r = reward(req(score = -1))
        assertFalse(r.accepted)
        assertEquals("invalid_score", r.rejectReason)
    }

    @Test
    fun `scorePct 101 rejected as invalid_score`() {
        val r = reward(req(score = 101))
        assertFalse(r.accepted)
        assertEquals("invalid_score", r.rejectReason)
    }

    @Test
    fun `too fast submission below per-question floor rejected`() {
        // 5 questions need >= 6000ms; 5999ms is machine-fast cheating.
        val r = reward(req(durationMs = TOO_FAST_DURATION))
        assertFalse(r.accepted)
        assertEquals("too_fast", r.rejectReason)
    }

    @Test
    fun `duration exactly at the floor is accepted`() {
        val r = reward(req(durationMs = 6_000L))
        assertTrue(r.accepted)
    }

    @Test
    fun `unknown kind rejected as invalid_kind`() {
        val r = reward(req(kind = "hacked_kind"))
        assertFalse(r.accepted)
        assertEquals("invalid_kind", r.rejectReason)
    }

    @Test
    fun `empty kind rejected as invalid_kind`() {
        val r = reward(req(kind = ""))
        assertFalse(r.accepted)
        assertEquals("invalid_kind", r.rejectReason)
    }

    // ---- Duplicate detection (injectable clock makes this deterministic) -------

    @Test
    fun `identical resubmission inside the 3000ms window rejected as duplicate`() {
        val attempt = req(score = 80)
        assertTrue(reward(attempt, now = T0).accepted)
        val second = reward(attempt, now = T0 + 1_000L)
        assertFalse(second.accepted)
        assertEquals("duplicate", second.rejectReason)
    }

    @Test
    fun `resubmission at exactly 3000ms escapes the window`() {
        val attempt = req(score = 80)
        assertTrue(reward(attempt, now = T0).accepted)
        assertTrue(reward(attempt, now = T0 + DUPLICATE_WINDOW).accepted)
    }

    @Test
    fun `different score for the same item inside the window is NOT a duplicate`() {
        assertTrue(reward(req(score = 80), now = T0).accepted)
        val improved = reward(req(score = 95), now = T0 + 500L)
        assertTrue(improved.accepted)
        assertEquals(50, improved.xpAwarded)
    }

    @Test
    fun `rejected duplicates do not refresh the duplicate window`() {
        val attempt = req(score = 80)
        assertTrue(reward(attempt, now = T0).accepted)
        // Rejected replay leaves the stored timestamp untouched (still T0).
        assertFalse(reward(attempt, now = T0 + 1_000L).accepted)
        // Different score compares unequal against the ORIGINAL entry.
        assertTrue(reward(req(score = 81), now = T0 + 2_900L).accepted)
    }

    // ---- Upgrade-only star deltas ----------------------------------------------

    @Test
    fun `lower star score than held best awards zero extra stars`() {
        // prevBest is the previous best SCORE pct: 80 => 2 held stars.
        val r = reward(req(score = 55), prevBest = 80)
        assertTrue(r.accepted)
        assertEquals(20, r.xpAwarded)
        assertEquals(0, r.starsAwarded) // earned 1, held 2 -> upgrade-only => 0
    }

    @Test
    fun `first completion awards the full star count`() {
        val r = reward(req(score = 92), prevBest = null)
        assertTrue(r.accepted)
        assertEquals(3, r.starsAwarded)
    }

    @Test
    fun `improvement awards only the star DELTA`() {
        // Held best 75 => 2 stars; new 95 => 3 stars; delta must be exactly 1.
        val r = reward(req(score = 95), prevBest = 75)
        assertTrue(r.accepted)
        assertEquals(1, r.starsAwarded)
    }

    @Test
    fun `boss star delta uses the stretched boss table`() {
        // Held 70 => 3 boss stars; new 95 => 5 boss stars; delta 2.
        val r = reward(req(item = "boss_w1", score = 95), isBoss = true, prevBest = 70)
        assertTrue(r.accepted)
        assertEquals(2, r.starsAwarded)
        assertEquals(100, r.xpAwarded)
    }

    // ---- Once-per-day game star --------------------------------------------------

    @Test
    fun `game star granted once per item per day`() {
        val first = reward(req(item = "game_builder", kind = AttemptKinds.GAME), day = DAY)
        assertTrue(first.accepted)
        assertEquals(1, first.starsAwarded)

        // A genuine same-day replay reports a different score (and arrives
        // outside the 3s duplicate window); the engine accepts it but grants
        // no second star.
        val sameDayReplay = reward(
            req(item = "game_builder", kind = AttemptKinds.GAME, score = 70),
            now = T0 + 60_000L,
            day = DAY,
        )
        assertTrue(sameDayReplay.accepted)
        assertEquals(0, sameDayReplay.starsAwarded)

        val nextDay = reward(
            req(item = "game_builder", kind = AttemptKinds.GAME, score = 90),
            now = T0 + 24L * 60 * 60 * 1000,
            day = "2025-06-03",
        )
        assertTrue(nextDay.accepted)
        assertEquals(1, nextDay.starsAwarded)
    }

    @Test
    fun `game stars tracked per item independently`() {
        val a = reward(req(item = "game_a", kind = AttemptKinds.GAME), day = DAY)
        val b = reward(req(item = "game_b", kind = AttemptKinds.GAME), day = DAY)
        assertEquals(1, a.starsAwarded)
        assertEquals(1, b.starsAwarded)
    }
}
