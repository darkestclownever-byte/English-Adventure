package com.ultrahacker.englishadventure.data.repo

import android.util.Log
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.data.model.AttemptKinds
import com.ultrahacker.englishadventure.data.model.AttemptRequest
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.data.model.RewardResult
import com.ultrahacker.englishadventure.data.model.TopicMastery
import com.ultrahacker.englishadventure.data.repo.ServerRewardsClient
import com.ultrahacker.englishadventure.domain.RewardEngine
import com.ultrahacker.englishadventure.domain.StarRules
import com.ultrahacker.englishadventure.domain.StreakMilestone
import com.ultrahacker.englishadventure.domain.StreakRules
import java.time.LocalDate
import java.time.temporal.WeekFields
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Owns gameplay progress: attempt validation/rewards (transactional),
 * per-level stars and the weekly XP board feed.
 *
 * Firestore layout:
 *  - users/{uid}/progress/{levelId}   max-stars semantics
 *  - users/{uid}/attempts/{autoId}    append-only audit log
 *  - users/{uid}/mastery/{topicId}    rolling answer correctness
 *
 * WEEK-ID TRADEOFF: weekId is derived client-side from the IST clock while
 * `createdAt` is stored as serverTimestamp(). A transaction read of a
 * "server clock" doc does not actually return server time to clients, so a
 * fully server-authoritative rollover needs a Cloud Function in Phase 3.
 * Drift impact is limited to users with wrong device clocks around midnight
 * Sunday.
 */
class ProgressRepository(
    private val firestore: FirebaseFirestore,
    private val leaderboardRepository: LeaderboardRepository,
    private val serverRewardsClient: ServerRewardsClient? = null,
) {
    private val TAG = "ProgressRepo"

    /** Live map of levelId -> progress rows for [uid]. */
    fun observeProgress(uid: String): Flow<Map<String, LevelProgress>> = callbackFlow {
        val registration = firestore.collection(USERS).document(uid)
            .collection(PROGRESS)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val map = snapshot?.documents?.associate { doc ->
                    doc.id to FirestoreMappers.levelProgress(doc.id, doc)
                } ?: emptyMap()
                trySend(map)
            }
        awaitClose { registration.remove() }
    }

    /**
     * Validates + persists one finished activity.
     *
     * Order of operations:
     *  1. Local deterministic anti-cheat via [RewardEngine] (rejects before
     *     any network write);
     *  2. Try server-authoritative reward pipeline via [ServerRewardsClient];
     *  3. Fallback: Firestore transaction (local rewards + progress);
     *  4. Best-effort weekly leaderboard upsert (non-fatal).
     */
    suspend fun submitAttempt(
        uid: String,
        attempt: AttemptRequest,
        isBoss: Boolean,
        prevBest: Int?,
        displayName: String = "",
        avatarId: String = "fox",
    ): RewardResult {
        // 1) Local anti-cheat + deterministic deltas.
        val local = RewardEngine.computeReward(attempt, isBoss, prevBest)
        if (!local.accepted) return local

        // 2) Try server-authoritative reward pipeline first.
        val serverRewards = serverRewardsClient
        if (serverRewards != null) {
            val serverResult = serverRewards.submitAttempt(uid, attempt, isBoss, prevBest)
            if (serverResult != null) {
                // Server succeeded — update local best-effort leaderboard only.
                runCatching {
                    leaderboardRepository.upsertMyEntry(
                        uid = uid,
                        name = displayName.ifBlank { "Explorer" },
                        avatarId = avatarId,
                        weeklyXpDelta = serverResult.xpAwarded,
                    )
                }
                return serverResult
            }
            // Server callable unavailable (not deployed, network error, RemoteConfig off) -> fallback.
        }

        val todayKey = StreakRules.todayKey(System.currentTimeMillis())
        val yesterdayKey = StreakRules.yesterdayKey(System.currentTimeMillis())
        val weekId = currentWeekId()

        // 3) Transactional persistence (local fallback).
        // IMPORTANT: All reads MUST happen before any writes in Firestore transactions.
        val result = try {
            firestore.runTransaction { tx ->
                val userRef = firestore.collection(USERS).document(uid)

                // Read #1: user doc (must come before any writes)
                val userSnap = tx.get(userRef)

                // Read #2: progress doc (must come before any writes, for levels)
                val progressRef = userRef.collection(PROGRESS).document(attempt.levelOrItemId)
                val prevProgressSnap = if (attempt.kind == AttemptKinds.LEVEL) {
                    tx.get(progressRef)
                } else null

                // All reads done — now compute from data we read
                val streakCurrentBefore = userSnap.getLong("streakCurrent")?.toInt() ?: 0
                val streakLongestBefore = userSnap.getLong("streakLongest")?.toInt() ?: 0
                val lastActiveDay = userSnap.getString("lastActiveDay").orEmpty()
                val storedWeekId = userSnap.getString("weekId").orEmpty()

                // Streak math: same day -> unchanged; yesterday -> +1; else reset.
                val newStreak = when {
                    lastActiveDay == todayKey -> streakCurrentBefore.coerceAtLeast(1)
                    lastActiveDay == yesterdayKey -> streakCurrentBefore + 1
                    else -> 1
                }
                val milestone: StreakMilestone? =
                    if (newStreak != streakCurrentBefore || lastActiveDay != todayKey) {
                        StreakRules.milestoneFor(newStreak)
                    } else {
                        null
                    }

                val milestoneXp = milestone?.xp ?: 0
                val milestoneStars = milestone?.stars ?: 0
                val totalXpAwarded = local.xpAwarded + milestoneXp

                // Weekly XP with rollover.
                val weeklyDelta = local.xpAwarded.toLong()

                // Compute stars merge for levels (from pre-read progress doc)
                val mergedStars = if (attempt.kind == AttemptKinds.LEVEL) {
                    val heldStars = prevProgressSnap?.getLong("stars")?.toInt() ?: 0
                    val earnedStars = StarRules.scoreToStars(attempt.scorePct, isBoss)
                    maxOf(heldStars, earnedStars)
                } else 0

                // === ALL WRITES AFTER ALL READS ===

                // Write #1: Update user doc
                tx.update(
                    userRef,
                    mapOf(
                        "xpTotal" to FieldValue.increment(totalXpAwarded.toLong()),
                        "stars" to FieldValue.increment((local.starsAwarded + milestoneStars).toLong()),
                        "weeklyXp" to FieldValue.increment(weeklyDelta),
                        "weekId" to weekId,
                        "streakCurrent" to newStreak,
                        "streakLongest" to maxOf(streakLongestBefore, newStreak),
                        "lastActiveDay" to todayKey,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )

                // Write #2: Append attempt audit log
                tx.set(
                    userRef.collection(ATTEMPTS).document(),
                    mapOf(
                        "levelOrItemId" to attempt.levelOrItemId,
                        "kind" to attempt.kind,
                        "scorePct" to attempt.scorePct.toLong(),
                        "correct" to attempt.correct.toLong(),
                        "total" to attempt.total.toLong(),
                        "durationMs" to attempt.durationMs,
                        "createdAt" to FieldValue.serverTimestamp(),
                    ),
                )

                // Write #3: Merge progress for levels
                if (attempt.kind == AttemptKinds.LEVEL) {
                    tx.set(
                        progressRef,
                        mapOf(
                            "levelId" to attempt.levelOrItemId,
                            "stars" to mergedStars,
                            "bestScorePct" to FieldValue.maximum(
                                maxOf(
                                    attempt.scorePct.toLong(),
                                    prevProgressSnap?.getLong("bestScorePct") ?: 0L,
                                ),
                            ),
                            "attempts" to FieldValue.increment(1L),
                            "completedAt" to System.currentTimeMillis(),
                        ),
                    )
                }

                RewardResult(
                    xpAwarded = local.xpAwarded,
                    starsAwarded = local.starsAwarded,
                    newBadges = emptyList(), // achievements handled by AchievementRepository
                    totalXp = (userSnap.getLong("xpTotal")?.toInt() ?: 0) + totalXpAwarded,
                    totalStars = (userSnap.getLong("stars")?.toInt() ?: 0) +
                        local.starsAwarded + milestoneStars,
                    streakUpdated = com.ultrahacker.englishadventure.data.model.StreakInfo(
                        current = newStreak,
                        longest = maxOf(streakLongestBefore, newStreak),
                        milestoneHit = milestone?.day ?: 0,
                        milestoneXp = milestoneXp,
                        milestoneStars = milestoneStars,
                    ),
                    accepted = true,
                )
            }.await()
        } catch (t: Throwable) {
            Log.e(TAG, "[submitAttempt] Firestore transaction failed for uid=$uid levelOrItemId=${attempt.levelOrItemId}", t)
            return RewardResult(accepted = false, rejectReason = "sync_failed")
        }

        // 4) Best-effort leaderboard upsert (never blocks the reward).
        runCatching {
            leaderboardRepository.upsertMyEntry(
                uid = uid,
                name = displayName.ifBlank { "Explorer" },
                avatarId = avatarId,
                weeklyXpDelta = local.xpAwarded,
            )
        }
        return result
    }

    /** ... rest unchanged ... */
    suspend fun recordAnswer(uid: String, topicId: String, correct: Boolean): RepoResult<Unit> = try {
        firestore.collection(USERS).document(uid)
            .collection(MASTERY).document(topicId)
            .set(
                buildMap<String, Any> {
                    put("topicId", topicId)
                    put("recentCorrect", FieldValue.arrayUnion(correct))
                    put("totalAnswers", FieldValue.increment(1L))
                    put(
                        if (correct) "correctCount" else "wrongCount",
                        FieldValue.increment(1L),
                    )
                    put("lastAnswerAt", System.currentTimeMillis())
                },
                com.google.firebase.firestore.SetOptions.merge(),
            )
            .await()
        RepoResult.success(Unit)
    } catch (t: Throwable) {
        RepoResult.error("mastery_write_failed")
    }

    suspend fun recordActivityBest(
        uid: String,
        itemId: String,
        scorePct: Int,
    ): RepoResult<Unit> = try {
        val ref = firestore.collection(USERS).document(uid)
            .collection(PROGRESS).document(itemId)
        val prev = try {
            ref.get().await()
        } catch (_: Throwable) {
            null
        }
        val heldStars = prev?.getLong("stars")?.toInt() ?: 0
        val earnedStars = StarRules.scoreToStars(scorePct, isBoss = false)
        val prevBest = prev?.getLong("bestScorePct")?.toInt() ?: 0
        ref.set(
            mapOf(
                "levelId" to itemId,
                "stars" to maxOf(heldStars, earnedStars),
                "bestScorePct" to maxOf(prevBest, scorePct.coerceIn(0, 100)),
                "attempts" to FieldValue.increment(1L),
                "completedAt" to System.currentTimeMillis(),
            ),
            com.google.firebase.firestore.SetOptions.merge(),
        ).await()
        RepoResult.success(Unit)
    } catch (t: Throwable) {
        RepoResult.error("activity_best_write_failed")
    }

    suspend fun fetchMastery(uid: String): Map<String, TopicMastery> = try {
        firestore.collection(USERS).document(uid)
            .collection(MASTERY)
            .get()
            .await()
            .documents
            .mapNotNull { doc ->
                val topicId = doc.getString("topicId") ?: doc.id
                if (topicId.isBlank()) return@mapNotNull null
                val correct = doc.getLong("correctCount")?.toInt() ?: 0
                val wrong = doc.getLong("wrongCount")?.toInt() ?: 0
                val total = correct + wrong
                TopicMastery(
                    topicId = topicId,
                    correct = correct,
                    wrong = wrong,
                    masteryPct = if (total > 0) correct * 100 / total else 0,
                    lastPracticedAt = doc.getLong("lastAnswerAt") ?: 0L,
                )
            }
            .associateBy { it.topicId }
    } catch (t: Throwable) {
        emptyMap()
    }

    private fun currentWeekId(): String {
        val date = LocalDate.now(java.time.ZoneOffset.ofHoursMinutes(5, 30))
        val fields = WeekFields.ISO
        val week = date.get(fields.weekOfWeekBasedYear())
        val year = date.get(fields.weekBasedYear())
        return "%04d-W%02d".format(year, week)
    }

    private companion object {
        const val USERS = "users"
        const val PROGRESS = "progress"
        const val ATTEMPTS = "attempts"
        const val MASTERY = "mastery"
    }
}