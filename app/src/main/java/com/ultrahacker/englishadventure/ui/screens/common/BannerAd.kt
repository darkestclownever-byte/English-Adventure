package com.ultrahacker.englishadventure.ui.screens.common

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import com.google.android.gms.ads.AdRequest
import com.google.android.gms.ads.AdSize
import com.google.android.gms.ads.AdView
import com.ultrahacker.englishadventure.BuildConfig
import com.ultrahacker.englishadventure.core.ads.AdConfig

/**
 * Inline AdMob banner. Renders a variant-configured Google AdView using
 * [AdSize.BANNER] (50dp tall); release builds omit it when IDs are unset.
 *
 * Notes:
 *  - The app makes one initial request per AdView and does not run a refresh timer.
 *    Automatic banner refresh is controlled by the AdMob ad-unit setting, not this
 *    composable; child-directed production banner units should be set to No refresh.
 *  - Each Composable instance gets its own AdView so disposal via the
 *    Compose tree is clean and avoids the well-known leaked-view crash.
 *  - When the ad fails, the AdView is still attached (it just stays empty),
 *    preserving layout stability for the screen.
 */
@Composable
fun BannerAd(modifier: Modifier = Modifier) {
    if (!BuildConfig.ADMOB_ENABLED || AdConfig.BANNER_ID.isBlank()) return
    AndroidView(
        modifier = modifier
            .fillMaxWidth()
            .height(50.dp)
            .padding(horizontal = 4.dp),
        factory = { ctx ->
            AdView(ctx).apply {
                setAdSize(AdSize.BANNER)
                adUnitId = AdConfig.BANNER_ID
                loadAd(AdRequest.Builder().build())
            }
        },
        update = { /* No app-managed refresh; see the AdMob unit setting for refresh policy. */ },
    )
}
