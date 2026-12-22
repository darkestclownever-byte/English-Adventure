package com.ultrahacker.englishadventure.ui.screens.earnstars

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.englishadventure.core.ads.AdMobManager
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.ui.screens.common.BannerAd
import com.ultrahacker.englishadventure.ui.screens.common.ConfettiOverlay
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import com.ultrahacker.englishadventure.ui.theme.KidPalette
import kotlinx.coroutines.delay

/**
 * "Watch Ad for Stars" screen.
 *
 * UX flow:
 *  1. The app requests a server-issued session, then plays a rewarded interstitial.
 *  2. A local SDK callback only starts polling; stars appear after SSV confirmation.
 *  3. If ads are unavailable → friendly loading/unavailable copy.
 *  4. Verification errors are shown without crediting client-reported rewards.
 *
 * The AdMob button is always visible (never hidden); tapping when no ad is
 * loaded is a no-op that shows the friendly error instead.
 */
@Composable
fun EarnStarsScreen(onBack: () -> Unit) {
    val container = appContainer()
    val viewModel: EarnStarsViewModel = screenViewModel { EarnStarsViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val reducedMotion = settings.reducedMotion

    val activity = LocalContext.current as? android.app.Activity

    // Refresh ad-ready status when the screen enters composition.
    LaunchedEffect(Unit) {
        viewModel.refreshAdReady()
    }

    var confettiTick by remember { mutableIntStateOf(0) }

    // Trigger confetti when a reward comes in.
    LaunchedEffect(state.lastReward) {
        if (state.lastReward != null && !reducedMotion) {
            confettiTick++
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        KidGradientBackground(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                KidTopBar(
                    title = str(lang, "🎬 Watch & Earn", "🎬 देखो और कमाओ", "Watch & Earn"),
                    backContentDesc = str(lang, "Back", "वापस", "Back"),
                    onBack = onBack,
                )

                EarnStarsContent(
                    state = state,
                    lang = lang,
                    reducedMotion = reducedMotion,
                    onWatchAd = { viewModel.watchAdForStars(activity) },
                    onDismissError = viewModel::dismissError,
                    modifier = Modifier.weight(1f),
                )

                // Fixed bottom: banner ad + back button.
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    if (!state.busy) {
                        BannerAd()
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }

            ConfettiOverlay(trigger = confettiTick, enabled = !reducedMotion)
        }
    }
}

@Composable
private fun EarnStarsContent(
    state: EarnStarsUiState,
    lang: Lang,
    reducedMotion: Boolean,
    onWatchAd: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // Star burst emoji.
        StarBurst(reducedMotion = reducedMotion, triggered = state.lastReward != null)

        Spacer(modifier = Modifier.height(20.dp))

        // Headline.
        if (state.lastReward != null) {
            Text(
                text = str(lang, "Stars earned! ⭐", "सितारे मिल गए! ⭐", "Stars mil gaye! ⭐"),
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = KidPalette.StarGold.copy(alpha = 0.25f),
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "+${state.lastReward.stars} ⭐",
                        fontSize = 48.sp,
                        fontWeight = FontWeight.Bold,
                        color = KidPalette.StarGold,
                    )
                    Text(
                        text = str(
                            lang,
                            "Total: ${state.lastReward.totalStars} stars",
                            "कुल: ${state.lastReward.totalStars} सितारे",
                            "Total: ${state.lastReward.totalStars} stars",
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(modifier = Modifier.height(24.dp))
            KidButton(
                text = str(lang, "Watch Another 🎬", "और देखो 🎬", "Watch Another 🎬"),
                onClick = onWatchAd,
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            Text(
                text = str(
                    lang,
                    "Watch a short ad,\nget 2 free stars! ⭐",
                    "एक छोटा विज्ञापन देखो,\n2 मुफ्त सितारे पाओ! ⭐",
                    "Ek chhota ad dekho,\n2 free stars pao! ⭐",
                ),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(24.dp))

            // Ad button with loading state.
            AdButton(
                label = str(lang, "Watch Ad 🎬", "विज्ञापन देखो 🎬", "Watch Ad 🎬"),
                loading = state.busy,
                enabled = !state.busy,
                onClick = onWatchAd,
                modifier = Modifier.fillMaxWidth(),
            )

            if (!state.busy && !state.adReady) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = str(
                        lang,
                        "Ads are loading or taking a short break. Try again later!",
                        "विज्ञापन लोड हो रहे हैं या थोड़ा आराम कर रहे हैं। बाद में फिर कोशिश करें!",
                        "Ads load ho rahe hain ya chhota break le rahe hain. Baad mein try karo!",
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Info card.
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = str(
                            lang,
                            "Watch 1 ad = 2 stars ⭐",
                            "1 विज्ञापन देखो = 2 सितारे ⭐",
                            "1 ad dekho = 2 stars ⭐",
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = str(
                            lang,
                            "Up to 4 free stars every day!",
                            "हर दिन 4 तक मुफ्त सितारे!",
                            "Har din 4 tak free stars!",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }

    // Error dialog.
    if (state.errorMessage != null) {
        AlertDialog(
            onDismissRequest = onDismissError,
            title = {
                Text(
                    str(lang, "Oops! 🙁", "अरे! 🙁", "Oops! 🙁"),
                )
            },
            text = { Text(state.errorMessage) },
            confirmButton = {
                KidButton(
                    text = str(lang, "Try Again 🔄", "फिर कोशिश 🔄", "Try Again 🔄"),
                    onClick = {
                        onDismissError()
                        onWatchAd()
                    },
                )
            },
            dismissButton = {
                com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton(
                    text = str(lang, "Maybe later", "बाद में", "Maybe later"),
                    onClick = onDismissError,
                )
            },
        )
    }
}

/** Pulse animation on the ad button when idle. */
@Composable
private fun AdButton(
    label: String,
    loading: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pulseAlpha by animateFloatAsState(
        targetValue = if (enabled && !loading) 1f else 0.65f,
        animationSpec = tween(600),
        label = "pulse",
    )

    Surface(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = RoundedCornerShape(24.dp),
        color = KidPalette.StarGold,
        modifier = modifier
            .height(64.dp)
            .alpha(pulseAlpha),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = if (loading) {
                    str(Lang.EN, "Loading…", "लोड हो रहा है…", "Loading…")
                } else {
                    label
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        }
    }
}

/** Gentle bounce for the star emoji on reward. */
@Composable
private fun StarBurst(reducedMotion: Boolean, triggered: Boolean) {
    var visible by remember { mutableIntStateOf(0) }
    LaunchedEffect(triggered) {
        if (!reducedMotion && triggered) {
            visible = 0
            repeat(3) {
                delay(160)
                visible++
            }
        } else if (reducedMotion) {
            visible = 3
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (visible >= 3) 1f else 0.5f,
        animationSpec = tween(400),
        label = "burst",
    )

    Text(
        text = "⭐",
        fontSize = 80.sp,
        modifier = Modifier.graphicsLayer {
            this.scaleX = scale
            this.scaleY = scale
        },
    )
}
