package com.ultrahacker.englishadventure.data.repo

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
    private val serverEconomyClient: ServerEconomyClient,
) {

    /** Merged, validated vocabulary pack. */
    fun packs(): List<VocabularyWord> = contentRepository.vocabulary()

    /** Marks catalog words learned and updates the lifetime count on the server. */
    suspend fun markLearned(uid: String, wordIds: List<String>): RepoResult<Int> {
        if (wordIds.isEmpty()) return RepoResult.success(0)
        return try {
            val knownIds = contentRepository.vocabulary().asSequence().map { it.id }.toSet()
            if (wordIds.any { it !in knownIds }) {
                RepoResult.error("invalid_word")
            } else {
                serverEconomyClient.markVocabularyLearned(uid, wordIds.distinct())
            }
        } catch (_: Throwable) {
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
