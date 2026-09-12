package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.data.model.MistakeRecord
import com.ultrahacker.englishadventure.domain.SpacedRepetition
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Stores wrongly-answered questions at users/{uid}/mistakes/{questionId} and
 * derives prioritised revision sets.
 */
class MistakeRepository(private val firestore: FirebaseFirestore) {

    /** Records/refreshes one wrong answer (idempotent per questionId). */
    suspend fun addOrUpdate(
        uid: String,
        questionId: String,
        topicId: String,
        questionText: String,
        yourAnswer: String,
        correctAnswer: String,
    ): RepoResult<Unit> = try {
        firestore.collection(USERS).document(uid)
            .collection(MISTAKES).document(questionId)
            .set(
                mapOf(
                    "questionId" to questionId,
                    "topicId" to topicId,
                    "questionText" to questionText,
                    "yourAnswer" to yourAnswer,
                    "correctAnswer" to correctAnswer,
                    "timesWrong" to FieldValue.increment(1L),
                    "mastered" to false,
                    "lastWrongAt" to System.currentTimeMillis(),
                ),
                com.google.firebase.firestore.SetOptions.merge(),
            )
            .await()
        RepoResult.success(Unit)
    } catch (t: Throwable) {
        RepoResult.error("mistake_write_failed")
    }

    /** Marks a mistake as mastered so it leaves the revision queue. */
    suspend fun markMastered(uid: String, questionId: String): RepoResult<Unit> = try {
        firestore.collection(USERS).document(uid)
            .collection(MISTAKES).document(questionId)
            .update("mastered", true)
            .await()
        RepoResult.success(Unit)
    } catch (t: Throwable) {
        RepoResult.error("mistake_write_failed")
    }

    /** Live stream of un-mastered mistakes, newest-wrong first, capped at 100. */
    fun observeMistakes(uid: String): Flow<List<MistakeRecord>> = callbackFlow {
        val registration = firestore.collection(USERS).document(uid)
            .collection(MISTAKES)
            .whereEqualTo("mastered", false)
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                val records = snapshot?.documents
                    ?.mapNotNull(FirestoreMappers::mistakeRecord)
                    ?.sortedByDescending { it.lastWrongAt }
                    ?: emptyList()
                trySend(records)
            }
        awaitClose { registration.remove() }
    }

    /**
     * Builds a revision queue: least-mastered topics first, then by spaced-
     * repetition urgency derived from consecutive-correct approximations.
     */
    fun buildRevisionSet(mistakes: List<MistakeRecord>, masteryPctByTopic: Map<String, Int>): List<String> =
        mistakes
            .sortedWith(
                compareBy(
                    // Weakest topic first.
                    { masteryPctByTopic[it.topicId] ?: 0 },
                    // Most-repeated mistakes first within a topic.
                    { -it.timesWrong },
                ),
            )
            .map { it.questionId }
            .distinct()

    /** Days until a mistake should next resurface after [consecutiveCorrect] wins. */
    fun nextReviewInDays(consecutiveCorrect: Int): Int =
        SpacedRepetition.nextIntervalDays(consecutiveCorrect)

    private companion object {
        const val USERS = "users"
        const val MISTAKES = "mistakes"
    }
}
