package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.data.model.AttemptRequest
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.data.model.RewardResult
import com.ultrahacker.englishadventure.data.model.TopicMastery
import com.ultrahacker.englishadventure.domain.RewardEngine
import com.ultrahacker.englishadventure.domain.StarRules
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Reads server-authoritative level progress and writes owner-scoped activity
 * best scores and topic mastery records.
 */
class ProgressRepository(
    private val firestore: FirebaseFirestore,
    private val serverRewardsClient: ServerRewardsClient? = null,
) {

    /** Live map of level and non-level activity progress rows for [uid]. */
    fun observeProgress(uid: String): Flow<Map<String, LevelProgress>> = callbackFlow {
        val userRef = firestore.collection(USERS).document(uid)
        val lock = Any()
        var levelRows: Map<String, LevelProgress> = emptyMap()
        var activityRows: Map<String, LevelProgress> = emptyMap()

        fun publish() {
            val rows = synchronized(lock) { levelRows + activityRows }
            trySend(rows)
        }

        val progressRegistration = userRef.collection(PROGRESS)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                synchronized(lock) {
                    levelRows = snapshot?.documents?.associate { doc ->
                        doc.id to FirestoreMappers.levelProgress(doc.id, doc)
                    } ?: emptyMap()
                }
                publish()
            }

        val activityRegistration = userRef.collection(ACTIVITY_BEST)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                synchronized(lock) {
                    activityRows = snapshot?.documents?.associate { doc ->
                        doc.id to FirestoreMappers.levelProgress(doc.id, doc)
                    } ?: emptyMap()
                }
                publish()
            }

        awaitClose {
            progressRegistration.remove()
            activityRegistration.remove()
        }
    }

    /**
     * Locally validates a finished activity, then requires the authenticated
     * callable to persist rewards, level progress, attempt audit, and leaderboard
     * data. There is no client-side reward-write fallback because those fields
     * are server-owned by production Firestore rules.
     */
    suspend fun submitAttempt(
        uid: String,
        attempt: AttemptRequest,
        isBoss: Boolean,
        prevBest: Int?,
    ): RewardResult {
        val local = RewardEngine.computeReward(attempt, isBoss, prevBest)
        if (!local.accepted) return local

        val server = serverRewardsClient
            ?: return RewardResult(accepted = false, rejectReason = "sync_failed")
        return server.submitAttempt(uid, attempt, isBoss)
            ?: RewardResult(accepted = false, rejectReason = "sync_failed")
    }

    /** Records answer correctness in the owner's mastery subcollection. */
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
            .collection(ACTIVITY_BEST).document(itemId)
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

    private companion object {
        const val USERS = "users"
        const val PROGRESS = "progress"
        const val ACTIVITY_BEST = "activityBest"
        const val MASTERY = "mastery"
    }
}