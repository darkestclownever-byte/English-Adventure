package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import com.ultrahacker.englishadventure.data.model.DailyChallengeState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/**
 * Callable-only client for star, inventory, achievement, daily-claim, and
 * lifetime-vocabulary mutations. Prices and award amounts are decided by the
 * Cloud Functions catalog, never by values trusted from the Android client.
 */
class ServerEconomyClient(
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance(),
) {

    suspend fun purchaseShopItem(uid: String, itemId: String): RepoResult<Int> = try {
        val payload = call("purchaseShopItem", mapOf("uid" to uid, "itemId" to itemId))
            ?: return RepoResult.error("invalid_response")
        val balance = payload.intValue("stars") ?: return RepoResult.error("invalid_response")
        RepoResult.success(balance)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        RepoResult.error(errorCause(error))
    }

    suspend fun claimDailyReward(
        uid: String,
        state: DailyChallengeState,
        xpReward: Int,
        starReward: Int,
    ): RepoResult<DailyChallengeState> {
        return try {
            val payload = call(
                "claimDailyReward",
                mapOf(
                    "uid" to uid,
                    "date" to state.date,
                    "target" to state.target,
                    "xpReward" to xpReward,
                    "starReward" to starReward,
                ),
            ) ?: return RepoResult.error("invalid_response")
            if (payload["claimed"] != true) return RepoResult.error("invalid_response")
            RepoResult.success(
                DailyChallengeState(
                    date = payload["date"] as? String ?: state.date,
                    progress = payload.intValue("progress") ?: state.progress,
                    target = payload.intValue("target") ?: state.target,
                    claimed = true,
                ),
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            RepoResult.error(errorCause(error))
        }
    }

    suspend fun spendHintStars(
        uid: String,
        requestId: String,
        tierIndex: Int,
        levelId: String,
        questionId: String,
    ): RepoResult<Unit> = try {
        val payload = call(
            "spendHintStars",
            mapOf(
                "uid" to uid,
                "requestId" to requestId,
                "tierIndex" to tierIndex,
                "levelId" to levelId,
                "questionId" to questionId,
            ),
        ) ?: return RepoResult.error("invalid_response")
        if (payload["spent"] == true || payload["alreadyClaimed"] == true) {
            RepoResult.success(Unit)
        } else {
            RepoResult.error("invalid_response")
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        RepoResult.error(errorCause(error))
    }

    suspend fun claimAchievementReward(uid: String, achievementId: String): RepoResult<Unit> = try {
        val payload = call(
            "claimAchievementReward",
            mapOf("uid" to uid, "achievementId" to achievementId),
        ) ?: return RepoResult.error("invalid_response")
        if (payload["claimed"] == true || payload["alreadyClaimed"] == true) {
            RepoResult.success(Unit)
        } else {
            RepoResult.error("not_eligible")
        }
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        RepoResult.error(errorCause(error))
    }

    suspend fun markVocabularyLearned(uid: String, wordIds: List<String>): RepoResult<Int> = try {
        val payload = call(
            "markVocabularyLearned",
            mapOf("uid" to uid, "wordIds" to wordIds),
        ) ?: return RepoResult.error("invalid_response")
        val newCount = payload.intValue("newCount") ?: return RepoResult.error("invalid_response")
        RepoResult.success(newCount)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (error: Exception) {
        RepoResult.error(errorCause(error))
    }

    private suspend fun call(name: String, data: Map<String, Any?>): Map<*, *>? =
        functions.getHttpsCallable(name).call(data).await().data as? Map<*, *>

    private fun errorCause(error: Exception): String {
        val code = (error as? FirebaseFunctionsException)?.code?.name?.lowercase()
        return when (code) {
            "resource_exhausted" -> "not_enough_stars"
            "already_exists" -> "already_claimed"
            "failed_precondition" -> "not_eligible"
            "unauthenticated" -> "signed_out"
            "invalid_argument" -> "invalid_request"
            else -> "sync_failed"
        }
    }

    private fun Map<*, *>.intValue(key: String): Int? =
        (this[key] as? Number)?.toInt()
}
