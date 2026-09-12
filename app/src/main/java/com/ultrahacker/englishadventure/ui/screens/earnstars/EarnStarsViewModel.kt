package com.ultrahacker.englishadventure.ui.screens.earnstars

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.ads.AdMobManager
import com.ultrahacker.englishadventure.data.repo.RepoResult
import com.ultrahacker.englishadventure.di.AppContainer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.UUID

/**
 * Owns the "Watch Ad for Stars" flow.
 *
 * Hard invariants:
 *  - The server grants stars via the [com.ultrahacker.englishadventure.di.AppContainer.adRewardRepository]
 *    callable, NEVER client-side. This prevents the rule violations that
 *    the legacy `ProgressRepository.recordActivityBest` had.
 *  - The reward callback [AdMobManager.showRewarded] is only invoked AFTER
 *    the AdMob SDK confirms the user watched the ad to completion
 *    (onUserEarnedReward fires at the end of the play).
 *  - Every server call uses a fresh, single-use [adEventId] (UUID) so
 *    replays, retries or duplicate dismissals cannot double-credit the
 *    user; the function rejects a reused id.
 */
class EarnStarsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(EarnStarsUiState())
    val state: StateFlow<EarnStarsUiState> = _state.asStateFlow()

    private val ads: AdMobManager get() = AdMobManager.get(container.applicationContext)

    fun refreshAdReady() {
        _state.value = _state.value.copy(adReady = ads.isRewardedReady())
    }

    /**
     * Shows the rewarded interstitial. On completion calls
     * `claimAdReward` cloud function which credits the user server-side.
     */
    fun watchAdForStars(activity: Activity?) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, errorMessage = null)
        val adEventId = UUID.randomUUID().toString()
        ads.showRewarded(
            activity = activity,
            onReward = {
                claimOnServer(adEventId)
            },
            onFailure = { cause ->
                _state.value = _state.value.copy(
                    busy = false,
                    adReady = ads.isRewardedReady(),
                    errorMessage = friendly(cause),
                )
            },
        )
    }

    private fun claimOnServer(adEventId: String) {
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid
            if (uid == null) {
                _state.value = _state.value.copy(busy = false, errorMessage = "not_signed_in")
                return@launch
            }
            when (val res = container.adRewardRepository.claimAdReward(uid = uid, adEventId = adEventId)) {
                is RepoResult.Success -> {
                    val reward = res.data
                    _state.value = _state.value.copy(
                        busy = false,
                        adReady = ads.isRewardedReady(),
                        lastReward = reward,
                        errorMessage = null,
                    )
                }
                is RepoResult.Error -> {
                    _state.value = _state.value.copy(
                        busy = false,
                        adReady = ads.isRewardedReady(),
                        errorMessage = res.cause,
                    )
                }
            }
        }
    }

    fun dismissError() {
        _state.value = _state.value.copy(errorMessage = null)
    }

    private fun friendly(cause: String): String = when (cause) {
        "not_loaded" -> "Ad is still loading. Try again in a moment."
        "no_activity" -> "Couldn\'t open the ad right now."
        "show_failed" -> "Ad couldn\'t play. Please try again."
        else -> "Something went wrong. Please try again."
    }
}
