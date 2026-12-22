package com.ultrahacker.englishadventure.ui.screens.earnstars

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.ads.AdMobManager
import com.ultrahacker.englishadventure.core.ads.FullScreenAdBlockReason
import com.ultrahacker.englishadventure.data.repo.RepoResult
import com.ultrahacker.englishadventure.di.AppContainer
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Owns the "Watch Ad for Stars" flow. The SDK reward callback is never trusted
 * for currency: the client creates a server session, passes its nonce to AdMob
 * SSV, and waits for the backend to report a verified, idempotently granted reward.
 */
class EarnStarsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(EarnStarsUiState())
    val state: StateFlow<EarnStarsUiState> = _state.asStateFlow()

    private val ads: AdMobManager get() = AdMobManager.get(container.applicationContext)

    fun refreshAdReady() {
        _state.value = _state.value.copy(adReady = ads.isRewardedReady())
    }

    /** Starts a server-issued AdMob session, then shows the currently loaded ad. */
    fun watchAdForStars(activity: Activity?) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, errorMessage = null, lastReward = null)

        val uid = container.authRepository.authState.value?.uid
        if (uid == null) {
            finishWithError("not_signed_in")
            return
        }
        if (activity == null) {
            finishWithError("no_activity")
            return
        }
        if (!ads.isRewardedAdEnabled()) {
            finishWithError("rewarded_ads_disabled")
            return
        }
        if (!ads.isRewardedReady()) {
            val cause = when (ads.fullScreenAdBlockReason()) {
                FullScreenAdBlockReason.DAILY_LIMIT -> "daily_ad_cap_reached"
                FullScreenAdBlockReason.MINIMUM_INTERVAL -> "ad_frequency_cooldown"
                null -> "not_loaded"
            }
            finishWithError(cause)
            return
        }

        viewModelScope.launch {
            when (val result = container.adRewardRepository.createAdRewardSession(uid)) {
                is RepoResult.Error -> finishWithError(result.cause)
                is RepoResult.Success -> {
                    val sessionId = result.data.sessionId
                    ads.showRewarded(
                        activity = activity,
                        userId = result.data.adMobUserId,
                        customData = sessionId,
                        onReward = { pollForVerifiedReward(uid, sessionId) },
                        onFailure = { cause -> finishWithError(cause) },
                    )
                }
            }
        }
    }

    /** The local SDK event only starts this poll; only an SSV receipt completes it. */
    private fun pollForVerifiedReward(uid: String, sessionId: String) {
        viewModelScope.launch {
            repeat(20) { attempt ->
                when (val result = container.adRewardRepository.claimAdReward(uid, sessionId)) {
                    is RepoResult.Error -> {
                        finishWithError(result.cause)
                        return@launch
                    }
                    is RepoResult.Success -> {
                        val receipt = result.data
                        if (receipt != null) {
                            _state.value = _state.value.copy(
                                busy = false,
                                adReady = ads.isRewardedReady(),
                                lastReward = receipt,
                                errorMessage = null,
                            )
                            return@launch
                        }
                    }
                }
                if (attempt < 19) delay(1_000)
            }
            finishWithError("ad_reward_pending")
        }
    }

    private fun finishWithError(cause: String) {
        _state.value = _state.value.copy(
            busy = false,
            adReady = ads.isRewardedReady(),
            errorMessage = friendly(cause),
        )
    }

    fun dismissError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    private fun friendly(cause: String): String = when (cause) {
        "rewarded_ads_disabled" -> "Rewarded ads are not available yet."
        "daily_ad_cap_reached" -> "Today's ad limit has been reached. Please try again after the daily reset."
        "ad_frequency_cooldown" -> "Please wait 30 minutes before watching another ad."
        "not_loaded" -> "Ad is still loading. Try again in a moment."
        "no_activity" -> "Couldn\'t open the ad right now."
        "show_failed", "not_rewarded" -> "Ad couldn\'t play. Please try again."
        "ad_reward_pending" -> "We’re still verifying this ad. Confirmed stars will appear shortly."
        "ad_reward_expired" -> "This ad session expired before verification completed. Please try again."
        "ad_reward_rejected" -> "This ad could not be verified. No stars were added."
        "invalid_response" -> "We couldn’t confirm the reward. Please check your balance and try again."
        "not_signed_in" -> "Please sign in before watching an ad."
        else -> "Something went wrong. Please try again."
    }
}
