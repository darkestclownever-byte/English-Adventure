package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.data.model.LeaderboardEntry
import kotlinx.coroutines.tasks.await

/**
 * Weekly leaderboard over leaderboard_weekly/{weekId}/entries ordered by
 * weeklyXp descending. Bots are stored in the same collection flagged with
 * isBot=true (seeded by backend jobs); [mergeBots] simply returns the merged,
 * sorted list.
 */
class LeaderboardRepository(private val firestore: FirebaseFirestore) {

    /**
     * One page of the weekly board.
     *
     * @param startAfter pass the last [DocumentSnapshot] of the previous page
     *  to continue pagination (null for the first page).
     * @return entries plus the cursor for the next page.
     */
    suspend fun weeklyBoard(
        weekId: String,
        pageSize: Int = 20,
        startAfter: DocumentSnapshot? = null,
    ): RepoResult<Pair<List<LeaderboardEntry>, DocumentSnapshot?>> = try {
        var query = firestore.collection(BOARD).document(weekId)
            .collection(ENTRIES)
            .orderBy("weeklyXp", com.google.firebase.firestore.Query.Direction.DESCENDING)
            .limit(pageSize.toLong())
        if (startAfter != null) {
            query = query.startAfter(startAfter)
        }
        val snapshot = query.get().await()
        val entries = snapshot.documents.mapNotNull(FirestoreMappers::leaderboardEntry)
        RepoResult.success(entries to snapshot.documents.lastOrNull())
    } catch (t: Throwable) {
        RepoResult.error("leaderboard_unavailable")
    }

    /**
     * Atomically adds [weeklyXpDelta] to my entry for [weekId], creating it on
     * first write. Called best-effort after each accepted attempt.
     */
    suspend fun upsertMyEntry(
        uid: String,
        name: String,
        avatarId: String,
        weeklyXpDelta: Int,
    ): RepoResult<Unit> = try {
        firestore.collection(BOARD).document(currentWeekId())
            .collection(ENTRIES).document(uid)
            .set(
                mapOf(
                    "uid" to uid,
                    "name" to name,
                    "avatarId" to avatarId,
                    "weeklyXp" to FieldValue.increment(weeklyXpDelta.toLong()),
                    "isBot" to false,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
                com.google.firebase.firestore.SetOptions.merge(),
            )
            .await()
        RepoResult.success(Unit)
    } catch (t: Throwable) {
        RepoResult.error("leaderboard_unavailable")
    }

    /** Merges bot rows into real rows; result sorted by weeklyXp desc, ranks assigned. */
    fun mergeBots(real: List<LeaderboardEntry>, bots: List<LeaderboardEntry>): List<LeaderboardEntry> =
        (real + bots)
            .distinctBy { it.uid }
            .sortedByDescending { it.weeklyXp }
            .mapIndexed { index, entry -> entry.copy(rank = index + 1) }

    private fun currentWeekId(): String {
        val date = java.time.LocalDate.now(java.time.ZoneOffset.ofHoursMinutes(5, 30))
        val fields = java.time.temporal.WeekFields.ISO
        return "%04d-W%02d".format(date.get(fields.weekBasedYear()), date.get(fields.weekOfWeekBasedYear()))
    }

    private companion object {
        const val BOARD = "leaderboard_weekly"
        const val ENTRIES = "entries"
    }
}
