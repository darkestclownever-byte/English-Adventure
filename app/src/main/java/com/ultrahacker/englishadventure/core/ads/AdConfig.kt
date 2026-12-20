package com.ultrahacker.englishadventure.core.ads

import com.ultrahacker.englishadventure.BuildConfig

/** Variant-specific ad IDs, configured by app/build.gradle.kts. */
object AdConfig {
    val BANNER_ID: String get() = BuildConfig.ADMOB_BANNER_ID
    val INTERSTITIAL_ID: String get() = BuildConfig.ADMOB_INTERSTITIAL_ID
    val APP_OPEN_ID: String get() = BuildConfig.ADMOB_APP_OPEN_ID
    val REWARDED_INTERSTITIAL_ID: String get() = BuildConfig.ADMOB_REWARDED_INTERSTITIAL_ID
}
