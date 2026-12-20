package com.ultrahacker.englishadventure.data.model

import kotlinx.serialization.Serializable

/**
 * Player-facing profile persisted at Firestore path `users/{uid}`.
 *
 * Counters (xp/stars/streak/stats) are mutated atomically server-side via
 * FieldValue.increment; never write absolute values from the client.
 */
@Serializable
data class UserProfile(
    val uid: String,
    val displayName: String,
    val photoUrl: String = "",
    val avatarId: String = "fox",
    val gradeLevel: Int = 3,
    val xpTotal: Int = 0,
    val weeklyXp: Int = 0,
    val weekId: String = "",
    val stars: Int = 0,
    val streakCurrent: Int = 0,
    val streakLongest: Int = 0,
    val lastActiveDay: String = "",
    val league: String = "bronze",
    val achievements: List<String> = emptyList(),
    val stats: UserStats = UserStats(),
    val isBot: Boolean = false,
)

/** Aggregated lifetime gameplay counters embedded in [UserProfile.stats]. */
@Serializable
data class UserStats(
    val lessonsCompleted: Int = 0,
    val testsCompleted: Int = 0,
    val perfectTests: Int = 0,
    val gamesPlayed: Int = 0,
    val storiesCompleted: Int = 0,
    val vocabLearned: Int = 0,
    val avgScorePct: Int = 0,
    val timeSpentMin: Int = 0,
)
