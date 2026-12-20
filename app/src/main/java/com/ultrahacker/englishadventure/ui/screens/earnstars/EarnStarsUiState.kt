package com.ultrahacker.englishadventure.ui.screens.earnstars

/** UI payload for the "Watch Ad for Stars" screen. */
data class EarnStarsUiState(
    val busy: Boolean = false,
    val adReady: Boolean = false,
    val lastReward: AdRewardReceipt? = null,
    val errorMessage: String? = null,
)

/**
 * Server-confirmed reward receipt returned after the AdMob SSV callback.
 * These are the only reward numbers that the UI may display as earned.
 */
data class AdRewardReceipt(
    val stars: Int,
    val totalStars: Int,
    val sessionId: String,
)
