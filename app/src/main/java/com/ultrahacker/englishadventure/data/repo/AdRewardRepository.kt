package com.ultrahacker.englishadventure.data.repo

import com.google.firebase.functions.FirebaseFunctions
import com.ultrahacker.englishadventure.ui.screens.earnstars.AdRewardReceipt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

/** Client bridge for server-issued AdMob SSV reward sessions. */
class AdRewardRepository(
    private val functions: FirebaseFunctions = FirebaseFunctions.getInstance(),
) {

    /** Creates an opaque session that will be authenticated by Google's SSV callback. */
    suspend fun createAdRewardSession(uid: String): RepoResult<AdRewardSession> {
        return try {
            val result = functions.getHttpsCallable("createAdRewardSession")
                .call(mapOf("uid" to uid))
                .await()
                .data as? Map<*, *>
                ?: return RepoResult.error("invalid_response")

            val sessionId = result["sessionId"] as? String
                ?: return RepoResult.error("invalid_response")
            val customData = result["customData"] as? String
                ?: return RepoResult.error("invalid_response")
            val adMobUserId = result["userId"] as? String
                ?: return RepoResult.error("invalid_response")
            if (
                sessionId != customData ||
                !SESSION_ID_REGEX.matches(sessionId) ||
                !ADMOB_USER_ID_REGEX.matches(adMobUserId)
            ) {
                return RepoResult.error("invalid_response")
            }
            RepoResult.success(AdRewardSession(sessionId, adMobUserId))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RepoResult.error(e.message ?: "create_ad_reward_session_failed")
        }
    }

    /**
     * Polls the server-owned session status. A pending result is not a reward;
     * only a completed SSV transaction returns a receipt.
     */
    suspend fun claimAdReward(
        uid: String,
        sessionId: String,
    ): RepoResult<AdRewardReceipt?> {
        return try {
            val result = functions.getHttpsCallable("claimAdReward")
                .call(mapOf("uid" to uid, "sessionId" to sessionId))
                .await()
                .data as? Map<*, *>
                ?: return RepoResult.error("invalid_response")

            if (result["sessionId"] != sessionId) return RepoResult.error("invalid_response")
            when (result["status"] as? String) {
                "pending" -> RepoResult.success(null)
                "expired" -> RepoResult.error("ad_reward_expired")
                "rejected" -> RepoResult.error("ad_reward_rejected")
                "rewarded" -> {
                    val stars = (result["stars"] as? Number)?.toInt()
                        ?: return RepoResult.error("invalid_response")
                    val totalStars = (result["totalStars"] as? Number)?.toInt()
                        ?: return RepoResult.error("invalid_response")
                    if (stars <= 0 || totalStars < stars) {
                        return RepoResult.error("invalid_response")
                    }
                    RepoResult.success(
                        AdRewardReceipt(
                            stars = stars,
                            totalStars = totalStars,
                            sessionId = sessionId,
                        ),
                    )
                }
                else -> RepoResult.error("invalid_response")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            RepoResult.error(e.message ?: "claim_ad_reward_failed")
        }
    }

    private companion object {
        val SESSION_ID_REGEX = Regex("^[A-Za-z0-9_-]{43}$")
        val ADMOB_USER_ID_REGEX = Regex("^[A-Za-z0-9_-]{32}$")
    }
}

data class AdRewardSession(
    val sessionId: String,
    val adMobUserId: String,
)
