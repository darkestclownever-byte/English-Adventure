package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.functions.FirebaseFunctions
import com.ultrahacker.englishadventure.ui.screens.earnstars.AdRewardReceipt
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.Serializable

/**
 * Grants AdMob-watched rewards server-side via `claimAdReward` callable.
 *
 * Hard rules:
 *  - Never credit the user client-side. Every star flows through the Cloud
 *    Function, which enforces rate-limiting and single-use ad event IDs.
 *  - A UUID [adEventId] is generated per watch session; the function rejects
 *    any replay or duplicate submission.
 */
class AdRewardRepository {

    private val functions = FirebaseFunctions.getInstance()

    suspend fun claimAdReward(uid: String, adEventId: String): RepoResult<AdRewardReceipt> = try {
        val data = mapOf(
            "uid" to uid,
            "adEventId" to adEventId,
        )
        val result = functions.getHttpsCallable("claimAdReward").call(data).await()
            .data as? Map<String, Any?>
            ?: return RepoResult.error("invalid_response")

        @Suppress("UNCHECKED_CAST")
        RepoResult.success(
            AdRewardReceipt(
                stars = (result["stars"] as? Number)?.toInt() ?: 0,
                totalStars = (result["totalStars"] as? Number)?.toInt() ?: 0,
                adEventId = (result["adEventId"] as? String) ?: adEventId,
            ),
        )
    } catch (t: Throwable) {
        RepoResult.error(t.message ?: "claim_ad_reward_failed")
    }
}
