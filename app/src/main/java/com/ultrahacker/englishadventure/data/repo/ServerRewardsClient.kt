package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.functions.FirebaseFunctions
import com.ultrahacker.englishadventure.data.model.AttemptRequest
import com.ultrahacker.englishadventure.data.model.RewardResult
import com.ultrahacker.englishadventure.data.model.StreakInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Server-authoritative reward submission via Cloud Function [onSubmitAttempt].
 * A null result means the callable failed or returned an unexpected payload;
 * the caller must not fall back to client-side reward writes.
 */
class ServerRewardsClient(
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance(),
) {

    /**
     * Submits [attempt] to the server-authoritative reward pipeline.
     *
     * @param isBoss whether the level is a boss (affects pass floor + star table).
     * @return [RewardResult] from the direct callable payload, or null if it
     *  could not be decoded. Server-owned writes are never replaced client-side.
     */
    suspend fun submitAttempt(
        uid: String,
        attempt: AttemptRequest,
        isBoss: Boolean,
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
        parseRewardResultPayload(result.data)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

/** Parses the direct payload returned by the onSubmitAttempt callable. */
internal fun parseRewardResultPayload(data: Any?): RewardResult? {
    val payload = data as? Map<*, *> ?: return null
    val streakPayload = payload["streak"] as? Map<*, *> ?: return null

    fun intValue(source: Map<*, *>, key: String): Int? =
        (source[key] as? Number)?.toInt()

    val accepted = payload["accepted"] as? Boolean ?: return null
    val xpAwarded = intValue(payload, "xpAwarded") ?: return null
    val starsAwarded = intValue(payload, "starsAwarded") ?: return null
    val totalXp = intValue(payload, "totalXp") ?: return null
    val totalStars = intValue(payload, "totalStars") ?: return null
    val rejectReason = payload["rejectReason"] as? String ?: return null
    val streak = StreakInfo(
        current = intValue(streakPayload, "current") ?: return null,
        longest = intValue(streakPayload, "longest") ?: return null,
        milestoneHit = intValue(streakPayload, "milestoneHit") ?: return null,
        milestoneXp = intValue(streakPayload, "milestoneXp") ?: return null,
        milestoneStars = intValue(streakPayload, "milestoneStars") ?: return null,
    )

    return RewardResult(
        xpAwarded = xpAwarded,
        starsAwarded = starsAwarded,
        totalXp = totalXp,
        totalStars = totalStars,
        streakUpdated = streak,
        accepted = accepted,
        rejectReason = rejectReason,
    )
}
