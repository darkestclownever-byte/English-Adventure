package com.ultrahacker.englishadventure.core.ads

/**
 * Single source of truth for the AdMob unit IDs in production.
 *
 * IMPORTANT: The App ID is declared in AndroidManifest.xml
 * (`com.google.android.gmsads.APPLICATION_ID`). The four strings below are
 * AD UNIT ids, not the App ID — they are different things and swapping them
 * is a common AdMob integration mistake.
 */
object AdConfig {
    /** Banner ad unit (rendered inline by the screen, no manager pre-load). */
    const val BANNER_ID: String = "ca-app-pub-3940256099942544/6300978111"

    /** Interstitial ad unit (shown at natural transition points). */
    const val INTERSTITIAL_ID: String = "ca-app-pub-3940256099942544/1033173712"

    /** App-open ad unit (shown on cold start / foreground when eligible). */
    const val APP_OPEN_ID: String = "ca-app-pub-3940256099942544/9257395921"

    /** Rewarded interstitial ad unit (grants a server-side star reward). */
    const val REWARDED_INTERSTITIAL_ID: String = "ca-app-pub-3940256099942544/5224354917"
}

