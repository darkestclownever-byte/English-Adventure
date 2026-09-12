package com.ultrahacker.englishadventure.ui.screens.earnstars

/** UI payload for the "Watch Ad for Stars" screen. */
data class EarnStarsUiState(
    val busy: Boolean = false,
    val adReady: Boolean = false,
    val lastReward: AdRewardReceipt? = null,
    val errorMessage: String? = null,
)

/**
 * Server-confirmed reward receipt returned by `claimAdReward`. The numbers
 * here are the truth that the UI displays.
 */
data class AdRewardReceipt(
    val stars: Int,
    val totalStars: Int,
    val adEventId: String,
)
