package com.ultrahacker.englishadventure.core.analytics

import android.os.Bundle
import com.google.firebase.analytics.FirebaseAnalytics

/**
 * Thin, privacy-conscious wrapper over [FirebaseAnalytics].
 *
 * Hard rules:
 *  - ONLY whitelisted event names (below) may be logged;
 *  - ONLY whitelisted param keys: ids, counts, scores;
 *  - NEVER log tokens, passwords, free-text answers or any personal data.
 */
class AnalyticsTracker(private val analytics: FirebaseAnalytics) {

    // ---- Whitelisted events -------------------------------------------------
    fun logLessonStarted(levelId: String) = log(EVENT_LESSON_STARTED) {
        putString(P_LEVEL_ID, levelId)
    }

    fun logLessonCompleted(levelId: String, scorePct: Int, stars: Int) = log(EVENT_LESSON_COMPLETED) {
        putString(P_LEVEL_ID, levelId)
        putInt(P_SCORE_PCT, scorePct.coerceIn(0, 100))
        putInt(P_STARS, stars.coerceIn(0, 5))
    }

    fun logQuestionAnswered(topicId: String, correct: Boolean) = log(EVENT_QUESTION_ANSWERED) {
        putString(P_TOPIC_ID, topicId)
        putInt(P_CORRECT, if (correct) 1 else 0)
    }

    fun logTestCompleted(levelId: String, scorePct: Int) = log(EVENT_TEST_COMPLETED) {
        putString(P_LEVEL_ID, levelId)
        putInt(P_SCORE_PCT, scorePct.coerceIn(0, 100))
    }

    fun logGameStarted(gameId: String) = log(EVENT_GAME_STARTED) {
        putString(P_ITEM_ID, gameId)
    }

    fun logGameCompleted(gameId: String, scorePct: Int) = log(EVENT_GAME_COMPLETED) {
        putString(P_ITEM_ID, gameId)
        putInt(P_SCORE_PCT, scorePct.coerceIn(0, 100))
    }

    fun logHintUsed(levelId: String, tierIndex: Int) = log(EVENT_HINT_USED) {
        putString(P_LEVEL_ID, levelId)
        putInt(P_TIER, tierIndex.coerceAtLeast(0))
    }

    fun logStarSpent(itemId: String, amount: Int) = log(EVENT_STAR_SPENT) {
        putString(P_ITEM_ID, itemId)
        putInt(P_AMOUNT, amount.coerceAtLeast(0))
    }

    fun logAchievementUnlocked(achievementId: String) = log(EVENT_ACHIEVEMENT_UNLOCKED) {
        putString(P_ACHIEVEMENT_ID, achievementId)
    }

    fun logDailyChallengeCompleted(challengeId: String) = log(EVENT_DAILY_CHALLENGE_COMPLETED) {
        putString(P_CHALLENGE_ID, challengeId)
    }

    fun logStoryCompleted(storyId: String) = log(EVENT_STORY_COMPLETED) {
        putString(P_ITEM_ID, storyId)
    }

    /** Internal watchdog telemetry (not a kid-facing flow). */
    fun logSecurityCheck(ok: Boolean, reasonCategory: String) = log("security_check") {
        putInt(P_OK, if (ok) 1 else 0)
        putString(P_REASON_CATEGORY, reasonCategory.take(24))
    }

    /**
     * Central funnel: guards event names against the whitelist so future
     * call sites cannot leak arbitrary strings.
     */
    private inline fun log(eventName: String, params: android.os.Bundle.() -> Unit) {
        require(eventName in WHITELISTED_EVENTS || eventName == "security_check") {
            "Analytics event not whitelisted: $eventName"
        }
        runCatching { analytics.logEvent(eventName, Bundle().apply(params)) }
    }

    private companion object {
        const val EVENT_LESSON_STARTED = "lesson_started"
        const val EVENT_LESSON_COMPLETED = "lesson_completed"
        const val EVENT_QUESTION_ANSWERED = "question_answered"
        const val EVENT_TEST_COMPLETED = "test_completed"
        const val EVENT_GAME_STARTED = "game_started"
        const val EVENT_GAME_COMPLETED = "game_completed"
        const val EVENT_HINT_USED = "hint_used"
        const val EVENT_STAR_SPENT = "star_spent"
        const val EVENT_ACHIEVEMENT_UNLOCKED = "achievement_unlocked"
        const val EVENT_DAILY_CHALLENGE_COMPLETED = "daily_challenge_completed"
        const val EVENT_STORY_COMPLETED = "story_completed"

        val WHITELISTED_EVENTS = setOf(
            EVENT_LESSON_STARTED,
            EVENT_LESSON_COMPLETED,
            EVENT_QUESTION_ANSWERED,
            EVENT_TEST_COMPLETED,
            EVENT_GAME_STARTED,
            EVENT_GAME_COMPLETED,
            EVENT_HINT_USED,
            EVENT_STAR_SPENT,
            EVENT_ACHIEVEMENT_UNLOCKED,
            EVENT_DAILY_CHALLENGE_COMPLETED,
            EVENT_STORY_COMPLETED,
        )

        // Param key whitelist.
        const val P_LEVEL_ID = "level_id"
        const val P_TOPIC_ID = "topic_id"
        const val P_ITEM_ID = "item_id"
        const val P_ACHIEVEMENT_ID = "achievement_id"
        const val P_CHALLENGE_ID = "challenge_id"
        const val P_SCORE_PCT = "score_pct"
        const val P_STARS = "stars"
        const val P_TIER = "tier"
        const val P_AMOUNT = "amount"
        const val P_CORRECT = "correct"
        const val P_OK = "ok"
        const val P_REASON_CATEGORY = "reason_category"

        init {
            check(WHITELISTED_EVENTS.all { it.length <= MAX_EVENT_LENGTH })
        }

        const val MAX_EVENT_LENGTH = 40
    }
}
