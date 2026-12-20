package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.ultrahacker.englishadventure.data.model.LeaderboardEntry
import kotlinx.coroutines.tasks.await

/**
 * Read-only weekly leaderboard over leaderboard_weekly/{weekId}/entries,
 * ordered by weeklyXp descending. Cloud Functions own all writes; [mergeBots]
 * returns the merged, sorted list of real and bot rows.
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

    /** Merges bot rows into real rows; result sorted by weeklyXp desc, ranks assigned. */
    fun mergeBots(real: List<LeaderboardEntry>, bots: List<LeaderboardEntry>): List<LeaderboardEntry> =
        (real + bots)
            .distinctBy { it.uid }
            .sortedByDescending { it.weeklyXp }
            .mapIndexed { index, entry -> entry.copy(rank = index + 1) }

    private companion object {
        const val BOARD = "leaderboard_weekly"
        const val ENTRIES = "entries"
    }
}
