package com.ultrahacker.englishadventure.core.ads

/**
 * Google's official sample ad-unit IDs for testing. These IDs request test ads
 * only and must be replaced with the app's own AdMob unit IDs before release.
 *
 * IMPORTANT: The separate AdMob App ID is declared in AndroidManifest.xml
 * (`com.google.android.gms.ads.APPLICATION_ID`). These values are ad-unit IDs,
 * not the App ID.
 */
object AdConfig {
    /** Banner test ad unit (rendered inline by the screen). */
    const val BANNER_ID: String = "ca-app-pub-3940256099942544/6300978111"

    /** Interstitial test ad unit. */
    const val INTERSTITIAL_ID: String = "ca-app-pub-3940256099942544/1033173712"

    /** App-open test ad unit. */
    const val APP_OPEN_ID: String = "ca-app-pub-3940256099942544/9257395921"

    /** Rewarded-interstitial test ad unit (grants a server-side star reward). */
    const val REWARDED_INTERSTITIAL_ID: String = "ca-app-pub-3940256099942544/5354046379"
}

