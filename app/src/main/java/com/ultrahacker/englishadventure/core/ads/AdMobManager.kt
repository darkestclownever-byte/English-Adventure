package com.ultrahacker.englishadventure.core.ads

import android.app.Activity
import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.google.android.gms.ads.AdError
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.FullScreenContentCallback
import com.google.android.gms.ads.LoadAdError
import com.google.android.gms.ads.MobileAds
import com.google.android.gms.ads.OnUserEarnedRewardListener
import com.google.android.gms.ads.RequestConfiguration
import com.google.android.gms.ads.appopen.AppOpenAd
import com.google.android.gms.ads.interstitial.InterstitialAd
import com.google.android.gms.ads.interstitial.InterstitialAdLoadCallback
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single-source AdMob manager.
 *
 * Responsibilities:
 *  1. Initialize Mobile Ads SDK once at process start.
 *  2. Cache & display four formats: banner (caller builds the view), interstitial,
 *     app open, rewarded interstitial.
 *  3. Be safe across configuration changes, Activity destruction, and re-entry.
 *  4. Surface ad lifecycle (loaded/loading/failed) to the UI through a StateFlow.
 *  5. Honor AdMob policy: never auto-click, never force the user, never block
 *     core flow if an ad fails to load.
 *
 * The production App ID is declared in the AndroidManifest; the four ad-unit
 * IDs live in [AdConfig] (see top of file). Banners are not pre-loaded by this
 * class because they auto-refresh; the screen composable is responsible for
 * building the AdView in its own layout.
 */
class AdMobManager private constructor(private val app: Application) :
    DefaultLifecycleObserver {

    private val _state = MutableStateFlow(AdState())
    /** Latest state for UI debugging / ad-aware UI. */
    val state: StateFlow<AdState> = _state.asStateFlow()

    private var appOpenAd: AppOpenAd? = null
    private var isLoadingAppOpen = false
    private var lastAppOpenShownMs: Long = 0L
    private var currentInterstitial: InterstitialAd? = null
    private var isLoadingInterstitial = false
    private var currentRewarded: RewardedInterstitialAd? = null
    private var isLoadingRewarded = false

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    // -------------------------------------------------------------------------
    // Lifecycle hooks
    // -------------------------------------------------------------------------

    /** Called from [com.ultrahacker.englishadventure.EnglishAdventureApp.onCreate]. */
    fun initialize() {
        if (initialized) return
        initialized = true
        val rc = RequestConfiguration.Builder()
            .setTagForChildDirectedTreatment(RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_TRUE)
            .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G)
            .build()
        MobileAds.setRequestConfiguration(rc)
        MobileAds.initialize(app) { sdkStatus ->
            Log.i(TAG, "MobileAds initialized. status=$sdkStatus")
            // Pre-fetch a rewarded + interstitial so the first tap is responsive.
            preloadRewarded()
            preloadInterstitial()
        }
        // Best-effort: pre-fetch an app-open ad so the first foreground is fast.
        loadAppOpen()
    }

    override fun onStart(owner: LifecycleOwner) {
        // App moved to foreground.
        showAppOpenIfReady(owner as? Activity)
    }

    // -------------------------------------------------------------------------
    // App Open
    // -------------------------------------------------------------------------

    private fun loadAppOpen() {
        if (isLoadingAppOpen || appOpenAd != null) return
        isLoadingAppOpen = true
        val request = AdRequest.Builder().build()
        AppOpenAd.load(
            app,
            AdConfig.APP_OPEN_ID,
            request,
            object : AppOpenAd.AppOpenAdLoadCallback() {
                override fun onAdLoaded(loadedAd: AppOpenAd) {
                    isLoadingAppOpen = false
                    appOpenAd = loadedAd
                    _state.value = _state.value.copy(appOpenLoaded = true)
                }

                override fun onAdFailedToLoad(loadError: LoadAdError) {
                    isLoadingAppOpen = false
                    Log.w(TAG, "AppOpen load failed: ${loadError.message}")
                    _state.value = _state.value.copy(appOpenLoaded = false)
                }
            },
        )
    }

    private fun showAppOpenIfReady(activity: Activity?) {
        if (activity == null) return
        // Throttle: never show more than once per 4 minutes.
        val now = System.currentTimeMillis()
        if (now - lastAppOpenShownMs < MIN_APP_OPEN_GAP_MS) return
        val ad = appOpenAd ?: run { loadAppOpen(); return }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                appOpenAd = null
                lastAppOpenShownMs = System.currentTimeMillis()
                _state.value = _state.value.copy(appOpenLoaded = false)
                // Refresh for the next foreground.
                loadAppOpen()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.w(TAG, "AppOpen show failed: ${adError.message}")
                appOpenAd = null
                _state.value = _state.value.copy(appOpenLoaded = false)
                loadAppOpen()
            }
        }
        ad.show(activity)
    }

    // -------------------------------------------------------------------------
    // Interstitial
    // -------------------------------------------------------------------------

    private fun preloadInterstitial() {
        if (isLoadingInterstitial || currentInterstitial != null) return
        isLoadingInterstitial = true
        val request = AdRequest.Builder().build()
        InterstitialAd.load(
            app,
            AdConfig.INTERSTITIAL_ID,
            request,
            object : InterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: InterstitialAd) {
                    isLoadingInterstitial = false
                    currentInterstitial = ad
                    _state.value = _state.value.copy(interstitialLoaded = true)
                }

                override fun onAdFailedToLoad(loadError: LoadAdError) {
                    isLoadingInterstitial = false
                    Log.w(TAG, "Interstitial load failed: ${loadError.message}")
                    _state.value = _state.value.copy(interstitialLoaded = false)
                }
            },
        )
    }

    /**
     * Attempts to show a preloaded interstitial. Safe to call from any screen
     * that has a natural transition point. Returns true if shown.
     */
    fun showInterstitial(activity: Activity?): Boolean {
        val ad = currentInterstitial ?: run {
            preloadInterstitial()
            return false
        }
        val act = activity ?: return false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                currentInterstitial = null
                _state.value = _state.value.copy(interstitialLoaded = false)
                preloadInterstitial()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.w(TAG, "Interstitial show failed: ${adError.message}")
                currentInterstitial = null
                _state.value = _state.value.copy(interstitialLoaded = false)
                preloadInterstitial()
            }
        }
        ad.show(act)
        return true
    }

    // -------------------------------------------------------------------------
    // Rewarded interstitial
    // -------------------------------------------------------------------------

    private fun preloadRewarded() {
        if (isLoadingRewarded || currentRewarded != null) return
        isLoadingRewarded = true
        val request = AdRequest.Builder().build()
        RewardedInterstitialAd.load(
            app,
            AdConfig.REWARDED_INTERSTITIAL_ID,
            request,
            object : RewardedInterstitialAdLoadCallback() {
                override fun onAdLoaded(ad: RewardedInterstitialAd) {
                    isLoadingRewarded = false
                    currentRewarded = ad
                    _state.value = _state.value.copy(rewardedLoaded = true)
                }

                override fun onAdFailedToLoad(loadError: LoadAdError) {
                    isLoadingRewarded = false
                    Log.w(TAG, "Rewarded load failed: ${loadError.message}")
                    _state.value = _state.value.copy(rewardedLoaded = false)
                }
            },
        )
    }

    /**
     * Shows the rewarded interstitial when loaded. Calls [onReward] only after
     * the user actually watches the ad to completion. Calls [onFailure] if the
     * ad is not loaded, the activity is gone, or the ad itself errors.
     */
    fun showRewarded(
        activity: Activity?,
        onReward: () -> Unit,
        onFailure: (cause: String) -> Unit,
    ) {
        val ad = currentRewarded
        if (ad == null) {
            preloadRewarded()
            onFailure("not_loaded")
            return
        }
        val act = activity ?: run {
            onFailure("no_activity")
            return
        }
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                currentRewarded = null
                _state.value = _state.value.copy(rewardedLoaded = false)
                preloadRewarded()
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.w(TAG, "Rewarded show failed: ${adError.message}")
                currentRewarded = null
                _state.value = _state.value.copy(rewardedLoaded = false)
                preloadRewarded()
                onFailure("show_failed")
            }
        }
        ad.show(
            act,
            OnUserEarnedRewardListener { _ ->
                onReward()
            },
        )
    }

    /** True when a rewarded ad is ready to show. UI can gate the button on this. */
    fun isRewardedReady(): Boolean = currentRewarded != null

    /** Currently only consumed by tests/screens. */
    @Suppress("unused")
    fun bannerAdRequest(): AdRequest = AdRequest.Builder().build()

    /** Aggregated status used for ad-aware UI decisions. */
    data class AdState(
        val appOpenLoaded: Boolean = false,
        val interstitialLoaded: Boolean = false,
        val rewardedLoaded: Boolean = false,
    )

    companion object {
        private const val TAG = "AdMobManager"
        private const val MIN_APP_OPEN_GAP_MS = 4L * 60 * 1000

        @Volatile private var INSTANCE: AdMobManager? = null
        @Volatile private var initialized = false

        fun get(context: Context): AdMobManager {
            val app = context.applicationContext as Application
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: AdMobManager(app).also { INSTANCE = it }
            }
        }
    }
}
