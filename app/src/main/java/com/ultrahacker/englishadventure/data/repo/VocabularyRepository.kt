package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.data.model.VocabularyWord
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Vocabulary learning: packs come from bundled assets; learned-word state
 * lives at users/{uid}/vocab/{wordId}.
 */
class VocabularyRepository(
    private val firestore: FirebaseFirestore,
    private val contentRepository: ContentRepository,
) {

    /** Merged, validated vocabulary pack. */
    fun packs(): List<VocabularyWord> = contentRepository.vocabulary()

    /** Marks words learned + bumps stats.vocabLearned by the NEW count only. */
    suspend fun markLearned(uid: String, wordIds: List<String>): RepoResult<Int> {
        return try {
            val already = firestore.collection(USERS).document(uid)
                .collection(VOCAB)
                .get()
                .await()
                .documents
                .mapNotNull { it.getString("wordId") }
                .toSet()
            val newIds = wordIds.filter { it !in already }
            if (newIds.isEmpty()) {
                RepoResult.success(0)
            } else {
                val batch = firestore.batch()
                newIds.forEach { wordId ->
                    batch.set(
                        firestore.collection(USERS).document(uid).collection(VOCAB).document(wordId),
                        mapOf(
                            "wordId" to wordId,
                            "learnedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                batch.update(
                    firestore.collection(USERS).document(uid),
                    "stats.vocabLearned",
                    FieldValue.increment(newIds.size.toLong()),
                )
                batch.commit().await()
                RepoResult.success(newIds.size)
            }
        } catch (t: Throwable) {
            RepoResult.error("vocab_write_failed")
        }
    }

    /** ADDITIVE (feature phase): un-marks words (toggle-off); lifetime counters untouched. */
    suspend fun unmarkLearned(uid: String, wordIds: List<String>): RepoResult<Unit> = try {
        if (wordIds.isEmpty()) {
            RepoResult.success(Unit)
        } else {
            val batch = firestore.batch()
            wordIds.forEach { wordId ->
                batch.delete(firestore.collection(USERS).document(uid).collection(VOCAB).document(wordId))
            }
            batch.commit().await()
            RepoResult.success(Unit)
        }
    } catch (t: Throwable) {
        RepoResult.error("vocab_write_failed")
    }

    /** Live set of learned word ids. */
    fun observeLearned(uid: String): Flow<Set<String>> = callbackFlow {
        val registration = firestore.collection(USERS).document(uid)
            .collection(VOCAB)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(
                    snapshot?.documents
                        ?.mapNotNull { it.getString("wordId") }
                        ?.toSet()
                        ?: emptySet(),
                )
            }
        awaitClose { registration.remove() }
    }

    private companion object {
        const val USERS = "users"
        const val VOCAB = "vocab"
    }
}
