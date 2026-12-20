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
import com.google.android.gms.ads.rewarded.ServerSideVerificationOptions
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAd
import com.google.android.gms.ads.rewardedinterstitial.RewardedInterstitialAdLoadCallback
import com.ultrahacker.englishadventure.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Single-source AdMob manager.
 *
 * Responsibilities:
 *  1. Initialize Mobile Ads SDK once at process start.
 *  2. Cache & display banner, interstitial, app-open, and optionally rewarded ads.
 *     Rewarded payouts are credited only after the backend validates AdMob SSV.
 *  3. Be safe across configuration changes, Activity destruction, and re-entry.
 *  4. Surface ad lifecycle (loaded/loading/failed) to the UI through a StateFlow.
 *  5. Honor AdMob policy: never auto-click, never force the user, never block
 *     core flow if an ad fails to load.
 *
 * The App ID and variant-specific unit IDs are injected by Gradle. Banners
 * auto-refresh; the screen composable builds the AdView in its own layout.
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
    private var isRewardedShowing = false

    init {
        ProcessLifecycleOwner.get().lifecycle.addObserver(this)
    }

    // -------------------------------------------------------------------------
    // Lifecycle hooks
    // -------------------------------------------------------------------------

    /** Called from [com.ultrahacker.englishadventure.EnglishAdventureApp.onCreate]. */
    fun initialize() {
        if (initialized || !BuildConfig.ADMOB_ENABLED) {
            if (!BuildConfig.ADMOB_ENABLED) Log.i(TAG, "Ads disabled for this build.")
            return
        }
        initialized = true
        val rc = RequestConfiguration.Builder()
            .setTagForChildDirectedTreatment(RequestConfiguration.TAG_FOR_CHILD_DIRECTED_TREATMENT_TRUE)
            .setMaxAdContentRating(RequestConfiguration.MAX_AD_CONTENT_RATING_G)
            .build()
        MobileAds.setRequestConfiguration(rc)
        MobileAds.initialize(app) { sdkStatus ->
            Log.i(TAG, "MobileAds initialized. status=$sdkStatus")
            // The build variant must opt in only after the server SSV endpoint is configured.
            if (BuildConfig.ADMOB_REWARDED_ENABLED) preloadRewarded()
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
        if (!BuildConfig.ADMOB_ENABLED || isLoadingAppOpen || appOpenAd != null) return
        isLoadingAppOpen = true
        val request = AdRequest.Builder().build()
        AppOpenAd.load(
            app,
            BuildConfig.ADMOB_APP_OPEN_ID,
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
        if (!BuildConfig.ADMOB_ENABLED || isLoadingInterstitial || currentInterstitial != null) return
        isLoadingInterstitial = true
        val request = AdRequest.Builder().build()
        InterstitialAd.load(
            app,
            BuildConfig.ADMOB_INTERSTITIAL_ID,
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
        if (!BuildConfig.ADMOB_ENABLED) return false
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
        if (!BuildConfig.ADMOB_ENABLED || !BuildConfig.ADMOB_REWARDED_ENABLED ||
            isLoadingRewarded || currentRewarded != null
        ) return
        isLoadingRewarded = true
        val request = AdRequest.Builder().build()
        RewardedInterstitialAd.load(
            app,
            BuildConfig.ADMOB_REWARDED_INTERSTITIAL_ID,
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
     * Shows a rewarded interstitial with SSV user/custom data attached. The SDK
     * reward callback only signals the caller to poll the backend; it never
     * grants in-app currency. Dismissal without an SDK reward is a failure.
     */
    fun showRewarded(
        activity: Activity?,
        userId: String,
        customData: String,
        onReward: () -> Unit,
        onFailure: (cause: String) -> Unit,
    ) {
        if (!BuildConfig.ADMOB_ENABLED || !BuildConfig.ADMOB_REWARDED_ENABLED) {
            onFailure("rewarded_ads_disabled")
            return
        }
        if (userId.isBlank() || customData.isBlank()) {
            onFailure("invalid_reward_session")
            return
        }
        if (isRewardedShowing) {
            onFailure("already_showing")
            return
        }
        val ad = currentRewarded
        if (ad == null) {
            preloadRewarded()
            onFailure("not_loaded")
            return
        }
        val act = activity
        if (act == null || act.isFinishing || act.isDestroyed) {
            onFailure("no_activity")
            return
        }

        val verificationOptions = try {
            ServerSideVerificationOptions.Builder()
                .setUserId(userId)
                .setCustomData(customData)
                .build()
        } catch (error: Exception) {
            Log.w(TAG, "Could not prepare rewarded SSV options: ${error.message}")
            onFailure("ssv_setup_failed")
            return
        }
        try {
            ad.setServerSideVerificationOptions(verificationOptions)
        } catch (error: Exception) {
            Log.w(TAG, "Could not attach rewarded SSV options: ${error.message}")
            onFailure("ssv_setup_failed")
            return
        }
        isRewardedShowing = true
        var sdkReportedReward = false
        ad.fullScreenContentCallback = object : FullScreenContentCallback() {
            override fun onAdDismissedFullScreenContent() {
                isRewardedShowing = false
                currentRewarded = null
                _state.value = _state.value.copy(rewardedLoaded = false)
                preloadRewarded()
                if (!sdkReportedReward) onFailure("not_rewarded")
            }

            override fun onAdFailedToShowFullScreenContent(adError: AdError) {
                Log.w(TAG, "Rewarded show failed: ${adError.message}")
                isRewardedShowing = false
                currentRewarded = null
                _state.value = _state.value.copy(rewardedLoaded = false)
                preloadRewarded()
                onFailure("show_failed")
            }
        }
        try {
            ad.show(
                act,
                OnUserEarnedRewardListener { _ ->
                    if (!sdkReportedReward) {
                        sdkReportedReward = true
                        // This SDK callback only starts a status poll. It does not
                        // credit stars; the app waits for the signed SSV callback.
                        onReward()
                    }
                },
            )
        } catch (error: Exception) {
            Log.w(TAG, "Rewarded show failed: ${error.message}")
            isRewardedShowing = false
            currentRewarded = null
            _state.value = _state.value.copy(rewardedLoaded = false)
            preloadRewarded()
            onFailure("show_failed")
        }
    }

    /** True when a rewarded ad is ready to show. UI can gate the button on this. */
    fun isRewardedReady(): Boolean =
        BuildConfig.ADMOB_ENABLED && BuildConfig.ADMOB_REWARDED_ENABLED && currentRewarded != null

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
