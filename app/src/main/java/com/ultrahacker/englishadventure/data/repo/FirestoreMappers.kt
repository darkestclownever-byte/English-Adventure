package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.firestore.DocumentSnapshot
import com.ultrahacker.englishadventure.data.model.DailyChallengeState
import com.ultrahacker.englishadventure.data.model.LeaderboardEntry
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.data.model.MistakeRecord
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.data.model.UserStats

/**
 * Manual Firestore <-> model mappers.
 *
 * We deliberately avoid `toObject` because our models are immutable Kotlin
 * data classes without bean setters; these helpers tolerate missing fields
 * with the same defaults as the models themselves.
 */
internal object FirestoreMappers {

    fun userProfile(doc: DocumentSnapshot): UserProfile {
        val uid = doc.getString("uid") ?: doc.id
        val statsMap = doc.get("stats") as? Map<*, *> ?: emptyMap<Any?, Any?>()
        return UserProfile(
            uid = uid,
            displayName = doc.getString("displayName").orEmpty(),
            photoUrl = doc.getString("photoUrl").orEmpty(),
            avatarId = doc.getString("avatarId") ?: "fox",
            gradeLevel = intOf(doc.getLong("gradeLevel"), 3),
            xpTotal = intOf(doc.getLong("xpTotal")),
            weeklyXp = intOf(doc.getLong("weeklyXp")),
            weekId = doc.getString("weekId").orEmpty(),
            stars = intOf(doc.getLong("stars")),
            streakCurrent = intOf(doc.getLong("streakCurrent")),
            streakLongest = intOf(doc.getLong("streakLongest")),
            lastActiveDay = doc.getString("lastActiveDay").orEmpty(),
            league = doc.getString("league") ?: "bronze",
            achievements = (doc.get("achievements") as? List<*>).orEmpty()
                .filterIsInstance<String>(),
            stats = UserStats(
                lessonsCompleted = intOf(anyAsLong(statsMap["lessonsCompleted"])),
                testsCompleted = intOf(anyAsLong(statsMap["testsCompleted"])),
                perfectTests = intOf(anyAsLong(statsMap["perfectTests"])),
                gamesPlayed = intOf(anyAsLong(statsMap["gamesPlayed"])),
                storiesCompleted = intOf(anyAsLong(statsMap["storiesCompleted"])),
                vocabLearned = intOf(anyAsLong(statsMap["vocabLearned"])),
                avgScorePct = intOf(anyAsLong(statsMap["avgScorePct"])),
                timeSpentMin = intOf(anyAsLong(statsMap["timeSpentMin"])),
            ),
            isBot = doc.getBoolean("isBot") ?: false,
        )
    }

    fun levelProgress(id: String, doc: DocumentSnapshot): LevelProgress = LevelProgress(
        levelId = doc.getString("levelId") ?: id,
        stars = intOf(doc.getLong("stars")),
        bestScorePct = intOf(doc.getLong("bestScorePct")),
        attempts = intOf(doc.getLong("attempts")),
        completedAt = doc.getLong("completedAt") ?: 0L,
    )

    fun mistakeRecord(doc: DocumentSnapshot): MistakeRecord? {
        val questionId = doc.getString("questionId") ?: return null
        return MistakeRecord(
            id = doc.id,
            questionId = questionId,
            topicId = doc.getString("topicId").orEmpty(),
            questionText = doc.getString("questionText").orEmpty(),
            yourAnswer = doc.getString("yourAnswer").orEmpty(),
            correctAnswer = doc.getString("correctAnswer").orEmpty(),
            timesWrong = intOf(doc.getLong("timesWrong"), 1),
            mastered = doc.getBoolean("mastered") ?: false,
            lastWrongAt = doc.getLong("lastWrongAt") ?: 0L,
        )
    }

    fun dailyChallengeState(date: String, doc: DocumentSnapshot?): DailyChallengeState =
        DailyChallengeState(
            date = date,
            progress = doc?.getLong("progress")?.toInt() ?: 0,
            target = doc?.getLong("target")?.toInt() ?: 1,
            claimed = doc?.getBoolean("claimed") ?: false,
        )

    fun leaderboardEntry(doc: DocumentSnapshot): LeaderboardEntry? {
        val uid = doc.getString("uid") ?: return null
        return LeaderboardEntry(
            uid = uid,
            name = doc.getString("name").orEmpty(),
            avatarId = doc.getString("avatarId") ?: "fox",
            weeklyXp = intOf(doc.getLong("weeklyXp")),
            rank = intOf(doc.getLong("rank")),
            isBot = doc.getBoolean("isBot") ?: false,
        )
    }

    private fun intOf(value: Long?, default: Int = 0): Int = value?.toInt() ?: default

    private fun anyAsLong(value: Any?): Long? = value as? Long ?: (value as? Number)?.toLong()
}
