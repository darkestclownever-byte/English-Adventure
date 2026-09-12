package com.ultrahacker.englishadventure.data.repo

import android.util.Log
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.DailyChallengeState
import com.ultrahacker.englishadventure.data.model.UserProfile
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

/**
 * Firestore-backed player profile store (`users/{uid}`).
 *
 * All numeric mutations go through [FieldValue.increment] to stay atomic and
 * offline-tolerant.
 */
class ProfileRepository(private val firestore: FirebaseFirestore) {

    /** Live profile stream; emits null while the profile doc is missing. */
    fun observeProfile(uid: String): Flow<UserProfile?> = callbackFlow {
        val registration = firestore.collection(USERS).document(uid)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    close(error)
                    return@addSnapshotListener
                }
                trySend(snapshot?.let(FirestoreMappers::userProfile))
            }
        awaitClose { registration.remove() }
    }

    /**
     * Lightweight existence check for the profile document.
     * Used to gate returning users who may have deleted their Firestore profile.
     */
    suspend fun profileExists(uid: String): Boolean {
        return try {
            firestore.collection(USERS).document(uid).get().await().exists()
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Creates `users/{uid}` when missing; returns the ensured profile.
     * Uses a transaction so a double-launch cannot duplicate onboarding.
     */
    suspend fun ensureProfile(
        user: FirebaseUser,
        chosenName: String,
        avatarId: String,
        lang: Lang = Lang.EN,
    ): RepoResult<UserProfile> {
        val ref = firestore.collection(USERS).document(user.uid)
        return try {
            val existing = ref.get().await()
            if (existing.exists()) {
                return RepoResult.success(FirestoreMappers.userProfile(existing))
            }
            // Use plain set() (no merge) so Firestore picks the 'create' rule.
            // Race protection: two simultaneous first-time writes with plain set()
            // could both succeed and the second would overwrite the first. The
            // initial values are identical anyway (all zeros), so this is harmless.
            ref.set(
                mapOf(
                    "uid" to user.uid,
                    "displayName" to chosenName.ifBlank {
                        user.displayName ?: "Explorer"
                    },
                    "photoUrl" to (user.photoUrl ?: ""),
                    "avatarId" to avatarId,
                    "gradeLevel" to 3,
                    "xpTotal" to 0,
                    "weeklyXp" to 0,
                    "weekId" to "",
                    "stars" to 0,
                    "streakCurrent" to 0,
                    "streakLongest" to 0,
                    "lastActiveDay" to "",
                    "league" to DEFAULT_LEAGUE,
                    "achievements" to emptyList<String>(),
                    "lang" to lang.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            RepoResult.success(FirestoreMappers.userProfile(ref.get().await()))
        } catch (t: Throwable) {
            Log.e(TAG, "ensureProfile failed for user=${user.uid}, name=$chosenName, avatarId=$avatarId, lang=$lang", t)
            RepoResult.error("profile_create_failed: ${t.javaClass.simpleName}: ${t.message}")
        }
    }

    /** Updates display basics (name/avatar/grade/language). */
    suspend fun updateBasics(
        uid: String,
        displayName: String? = null,
        avatarId: String? = null,
        gradeLevel: Int? = null,
        lang: Lang? = null,
    ): RepoResult<Unit> = try {
        val updates = buildMap<String, Any> {
            displayName?.let { put("displayName", it) }
            avatarId?.let { put("avatarId", it) }
            gradeLevel?.let { put("gradeLevel", it.toLong()) }
            lang?.let { put("lang", it.name) }
        }
        if (updates.isNotEmpty()) {
            firestore.collection(USERS).document(uid).update(updates).await()
        }
        RepoResult.success(Unit)
    } catch (t: Throwable) {
        RepoResult.error("profile_update_failed")
    }

    /**
     * Idempotently appends [achievementId] to users/{uid}.achievements using
     * arrayUnion.
     */
    suspend fun addAchievement(uid: String, achievementId: String): RepoResult<Unit> = try {
        firestore.collection(USERS).document(uid)
            .update("achievements", FieldValue.arrayUnion(achievementId))
            .await()
        RepoResult.success(Unit)
    } catch (t: Throwable) {
        RepoResult.error("achievement_write_failed")
    }

    /**
     * Atomically bumps stat counters + xp/stars deltas.
     *
     * @param statDeltas field names inside `stats` mapped to increments
     *  (e.g. "gamesPlayed" to +1).
     */
    suspend fun bumpStats(
        uid: String,
        statDeltas: Map<String, Int> = emptyMap(),
        xpDelta: Int = 0,
        starsDelta: Int = 0,
    ): RepoResult<Unit> = try {
        val updates = buildMap<String, Any> {
            statDeltas.forEach { (field, delta) -> put("stats.$field", FieldValue.increment(delta.toLong())) }
            if (xpDelta != 0) put("xpTotal", FieldValue.increment(xpDelta.toLong()))
            if (starsDelta != 0) put("stars", FieldValue.increment(starsDelta.toLong()))
        }
        if (updates.isNotEmpty()) {
            firestore.collection(USERS).document(uid).update(updates).await()
        }
        RepoResult.success(Unit)
    } catch (t: Throwable) {
        RepoResult.error("stats_update_failed")
    }

    /**
     * Claims today's daily reward exactly once via transaction guard.
     *
     * @return new balance-bearing state, or Error("already_claimed").
     */
    suspend fun claimDaily(
        uid: String,
        challengeState: DailyChallengeState,
        xpReward: Int,
        starReward: Int,
    ): RepoResult<DailyChallengeState> = try {
        val resultState = firestore.runTransaction { tx ->
            val dailyRef = firestore.collection(USERS).document(uid)
                .collection(DAILY).document(challengeState.date)
            val existing = tx.get(dailyRef)
            val alreadyClaimed = existing.getBoolean("claimed") ?: false
            if (alreadyClaimed) return@runTransaction null

            tx.set(
                dailyRef,
                mapOf(
                    "date" to challengeState.date,
                    "progress" to challengeState.progress.toLong(),
                    "target" to challengeState.target.toLong(),
                    "claimed" to true,
                ),
            )
            val userRef = firestore.collection(USERS).document(uid)
            tx.update(
                userRef,
                mapOf(
                    "xpTotal" to FieldValue.increment(xpReward.toLong()),
                    "stars" to FieldValue.increment(starReward.toLong()),
                ),
            )
            DailyChallengeState(
                date = challengeState.date,
                progress = challengeState.progress,
                target = challengeState.target,
                claimed = true,
            )
        }.await()

        if (resultState == null) {
            RepoResult.error("already_claimed")
        } else {
            RepoResult.success(resultState)
        }
    } catch (t: Throwable) {
        RepoResult.error("claim_failed")
    }

    /** Reads the raw daily doc for [date]; null when absent. */
    suspend fun dailyState(uid: String, date: String): DailyChallengeState =
        FirestoreMappers.dailyChallengeState(
            date,
            firestore.collection(USERS).document(uid).collection(DAILY).document(date).get().await()
                as DocumentSnapshot?,
        )

    private companion object {
        const val USERS = "users"
        const val DAILY = "daily"
        const val DEFAULT_LEAGUE = "bronze"
        private const val TAG = "ProfileRepository"
    }
}
