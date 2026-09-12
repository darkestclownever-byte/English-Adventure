package com.ultrahacker.englishadventure.domain

import com.ultrahacker.englishadventure.BuildConfig
import com.ultrahacker.englishadventure.data.model.AttemptKinds
import com.ultrahacker.englishadventure.data.model.AttemptRequest
import com.ultrahacker.englishadventure.data.model.RewardResult

/**
 * Pure, deterministic reward calculation + anti-cheat pre-validation.
 *
 * The engine is intentionally side-effect free apart from small in-memory
 * duplicate/game-star-day trackers; totals (totalXp/totalStars) are filled by
 * the repository after the Firestore transaction.
 *
 * XP table:
 *  - level pass: 20 XP (+30 perfect bonus at >=90)
 *  - boss pass: 100 XP
 *  - game: 15, story: 30, daily: 100, revision: 10 (no pass floor)
 */
object RewardEngine {

    private val MIN_MS_PER_QUESTION: Long = BuildConfig.MIN_MS_PER_QUESTION
    private const val DUPLICATE_WINDOW_MS = 3000L
    private const val PASS_PCT = 50
    private const val BOSS_PASS_PCT = 30
    private const val PERFECT_BONUS_XP = 30

    /** Recent submissions used for duplicate detection: itemKey -> (scorePct, epochMs). */
    private val recentAttempts = HashMap<String, Pair<Int, Long>>()

    /** levelOrItemId -> dayKey when the last "first game star of the day" was granted. */
    private val gameStarDay = HashMap<String, String>()

    /**
     * Validates [attempt] and computes the delta reward.
     *
     * @param prevBest previous best score pct for the same level (null if none).
     * @param nowEpochMs injectable clock for tests.
     * @param todayDayKey today's streak key, used for the once-per-day game star.
     * @param minMsPerQuestionOverride overrides [MIN_MS_PER_QUESTION] for tests;
     *  pass null to use the default (production) value.
     */
    fun computeReward(
        attempt: AttemptRequest,
        isBoss: Boolean,
        prevBest: Int?,
        nowEpochMs: Long = System.currentTimeMillis(),
        todayDayKey: String = StreakRules.todayKey(nowEpochMs),
        minMsPerQuestionOverride: Long? = null,
    ): RewardResult {
        // ---- Anti-cheat gates -------------------------------------------------
        if (attempt.scorePct !in 0..100) {
            return rejected("invalid_score")
        }
        val threshold = minMsPerQuestionOverride ?: MIN_MS_PER_QUESTION
        val minDuration = attempt.total.toLong() * threshold
        if (attempt.total > 0 && attempt.durationMs < minDuration) {
            return rejected("too_fast")
        }
        if (!isValidKind(attempt.kind)) {
            return rejected("invalid_kind")
        }
        val key = attempt.levelOrItemId
        synchronized(recentAttempts) {
            val last = recentAttempts[key]
            if (last != null &&
                last.first == attempt.scorePct &&
                nowEpochMs - last.second < DUPLICATE_WINDOW_MS
            ) {
                return rejected("duplicate")
            }
            recentAttempts[key] = attempt.scorePct to nowEpochMs
        }

        // ---- XP ---------------------------------------------------------------
        val xpAwarded = when (attempt.kind) {
            AttemptKinds.LEVEL -> {
                val passed = attempt.scorePct >= (if (isBoss) BOSS_PASS_PCT else PASS_PCT)
                if (!passed) 0 else {
                    val base = if (isBoss) 100 else 20
                    base + if (attempt.scorePct >= 90 && !isBoss) PERFECT_BONUS_XP else 0
                }
            }
            AttemptKinds.GAME -> 15
            AttemptKinds.STORY -> 30
            AttemptKinds.DAILY -> 100
            AttemptKinds.REVISION -> 10
            else -> 0
        }

        // ---- Stars (upgrade-only delta) ---------------------------------------
        val starsAwarded = when (attempt.kind) {
            AttemptKinds.LEVEL -> {
                val earnedNow = StarRules.scoreToStars(attempt.scorePct, isBoss)
                val heldBefore = StarRules.scoreToStars(prevBest ?: -1, isBoss)
                (earnedNow - heldBefore).coerceAtLeast(0)
            }
            AttemptKinds.GAME -> awardGameStarIfNewDay(key, todayDayKey)
            else -> 0
        }

        return RewardResult(
            xpAwarded = xpAwarded,
            starsAwarded = starsAwarded,
            accepted = true,
        )
    }

    /** Clears all internal trackers (used by tests). */
    fun resetInternalState() {
        synchronized(recentAttempts) { recentAttempts.clear() }
        synchronized(gameStarDay) { gameStarDay.clear() }
    }

    private fun awardGameStarIfNewDay(itemId: String, todayDayKey: String): Int =
        synchronized(gameStarDay) {
            val lastDay = gameStarDay[itemId]
            return if (lastDay == null || lastDay != todayDayKey) {
                gameStarDay[itemId] = todayDayKey
                1
            } else {
                0
            }
        }

    private fun isValidKind(kind: String): Boolean = when (kind) {
        AttemptKinds.LEVEL,
        AttemptKinds.GAME,
        AttemptKinds.STORY,
        AttemptKinds.DAILY,
        AttemptKinds.REVISION,
        -> true
        else -> false
    }

    private fun rejected(reason: String): RewardResult =
        RewardResult(accepted = false, rejectReason = reason)
}
