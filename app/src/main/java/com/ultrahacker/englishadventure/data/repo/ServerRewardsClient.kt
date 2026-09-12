package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.functions.FirebaseFunctions
import com.ultrahacker.englishadventure.data.model.AttemptRequest
import com.ultrahacker.englishadventure.data.model.RewardResult
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json
import kotlinx.serialization.decodeFromString

/**
 * Server-authoritative reward submission via Cloud Function [onSubmitAttempt].
 * Falls back to local [ProgressRepository] transaction if the callable is
 * unavailable (offline, not deployed, or RemoteConfig flag disabled).
 */
class ServerRewardsClient(
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance(),
) {

    /**
     * Submits [attempt] to the server-authoritative reward pipeline.
     *
     * @param isBoss whether the level is a boss (affects pass floor + star table).
     * @param prevBest previous best score pct for the same level (for star upgrade delta).
     * @return [RewardResult] from server, or null if fallback should be used.
     */
    suspend fun submitAttempt(
        uid: String,
        attempt: AttemptRequest,
        isBoss: Boolean,
        prevBest: Int?,
    ): RewardResult? = try {
        val data = mapOf(
            "uid" to uid,
            "levelOrItemId" to attempt.levelOrItemId,
            "kind" to attempt.kind,
            "scorePct" to attempt.scorePct,
            "correct" to attempt.correct,
            "total" to attempt.total,
            "durationMs" to attempt.durationMs,
            "clientEpochMs" to attempt.clientEpochMs,
            "isBoss" to isBoss,
        )
        val result = functions.getHttpsCallable("onSubmitAttempt").call(data).await()
        val payload = result.data as? Map<String, Any?> ?: return null

        @Suppress("UNCHECKED_CAST")
        val json = Json { ignoreUnknownKeys = true }
        json.decodeFromString<RewardResult>(payload["result"] as? String ?: "")
    } catch (e: Exception) {
        // Network error, function not deployed, or RemoteConfig disabled -> fallback
        null
    }
}
