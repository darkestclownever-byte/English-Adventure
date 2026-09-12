package com.ultrahacker.englishadventure.data.model

import com.ultrahacker.englishadventure.core.util.TriText
import kotlinx.serialization.Serializable

/** Canonical attempt kinds for [AttemptRequest.kind]. */
object AttemptKinds {
    const val LEVEL = "level"
    const val GAME = "game"
    const val STORY = "story"
    const val DAILY = "daily"
    const val REVISION = "revision"
}

/** Client-side record of one finished activity, submitted for reward validation. */
@Serializable
data class AttemptRequest(
    val levelOrItemId: String,
    /** One of [AttemptKinds]. */
    val kind: String,
    val scorePct: Int,
    val correct: Int,
    val total: Int,
    val durationMs: Long,
    val clientEpochMs: Long,
)

/** Streak snapshot with any milestone bonus that was just hit. */
@Serializable
data class StreakInfo(
    val current: Int,
    val longest: Int,
    val milestoneHit: Int = 0,
    val milestoneXp: Int = 0,
    val milestoneStars: Int = 0,
)

/** Server-validated outcome of an attempt submission. */
@Serializable
data class RewardResult(
    val xpAwarded: Int = 0,
    val starsAwarded: Int = 0,
    val newBadges: List<String> = emptyList(),
    val totalXp: Int = 0,
    val totalStars: Int = 0,
    val streakUpdated: StreakInfo? = null,
    val accepted: Boolean,
    val rejectReason: String = "",
)

/** Static league definition; all tiers live in domain.LeagueTiers. */
@Serializable
data class LeagueInfo(
    val id: String,
    val name: TriText = TriText(),
    /** Ranks <= this value get promoted at week rollover. */
    val promotionRank: Int,
    /** 0 means no demotion zone (bottom tier). */
    val demotionRank: Int,
)

/** Local state of today's daily challenge for a player. */
@Serializable
data class DailyChallengeState(
    val date: String,
    val progress: Int = 0,
    val target: Int = 1,
    val claimed: Boolean = false,
)

/** Definition of a rotating daily challenge (assets daily_challenges.json). */
@Serializable
data class DailyChallengeDef(
    val id: String,
    val title: TriText = TriText(),
    val description: TriText = TriText(),
    val target: Int = 5,
    val xpReward: Int = 100,
    val starReward: Int = 3,
)

/** One row of the weekly leaderboard. */
@Serializable
data class LeaderboardEntry(
    val uid: String,
    val name: String,
    val avatarId: String = "fox",
    val weeklyXp: Int = 0,
    val rank: Int = 0,
    val isBot: Boolean = false,
)

/** A wrongly answered question kept for revision. Firestore: users/{uid}/mistakes/{questionId}. */
@Serializable
data class MistakeRecord(
    val id: String = "",
    val questionId: String,
    val topicId: String,
    val questionText: String = "",
    val yourAnswer: String = "",
    val correctAnswer: String = "",
    val timesWrong: Int = 1,
    val mastered: Boolean = false,
    val lastWrongAt: Long = 0L,
)

/** Per-level completion record. Firestore: users/{uid}/progress/{levelId}. */
@Serializable
data class LevelProgress(
    val levelId: String,
    val stars: Int = 0,
    val bestScorePct: Int = 0,
    val attempts: Int = 0,
    val completedAt: Long = 0L,
)

/**
 * Rolling mastery snapshot for one topic (users/{uid}/mastery/{topicId}).
 *
 * Firestore stores raw counters (correctCount/wrongCount); [masteryPct] is
 * derived client-side as correct*100/(correct+wrong).
 */
@Serializable
data class TopicMastery(
    val topicId: String,
    val correct: Int = 0,
    val wrong: Int = 0,
    /** 0..100; 0 when the topic has no recorded answers yet. */
    val masteryPct: Int = 0,
    val lastPracticedAt: Long = 0L,
)
