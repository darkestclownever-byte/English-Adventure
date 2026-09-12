package com.ultrahacker.englishadventure.ui.screens.daily

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.DailyChallengeDef
import com.ultrahacker.englishadventure.data.model.DailyChallengeState
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.screens.common.AnimatedCounterText
import com.ultrahacker.englishadventure.ui.screens.common.ConfettiOverlay
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import com.ultrahacker.englishadventure.ui.theme.KidPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class DailyChallengeUiState(
    val loading: Boolean = true,
    val def: DailyChallengeDef? = null,
    val todayState: DailyChallengeState? = null,
    val claiming: Boolean = false,
    /** Non-null cause when the claim failed (e.g. already_claimed). */
    val claimErrorCause: String? = null,
)

class DailyChallengeViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(DailyChallengeUiState())
    val state: StateFlow<DailyChallengeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid
            _state.value = _state.value.copy(def = container.challengeRepository.todaysChallenge())
            if (uid == null) {
                _state.value = _state.value.copy(loading = false)
                return@launch
            }
            container.challengeRepository.observeDaily(uid)
                .catch { emit(DailyChallengeState(date = "", progress = 0, target = 1)) }
                .collect { daily ->
                    _state.value = _state.value.copy(loading = false, todayState = daily)
                }
        }
    }

    fun claim() {
        val s = _state.value
        val uid = container.authRepository.authState.value?.uid ?: return
        val def = s.def ?: return
        val current = s.todayState ?: return
        if (s.claiming || current.claimed || current.progress < current.target) return
        viewModelScope.launch {
            _state.value = _state.value.copy(claiming = true, claimErrorCause = null)
            val result = try {
                container.profileRepository.claimDaily(
                    uid = uid,
                    challengeState = current,
                    xpReward = def.xpReward,
                    starReward = def.starReward,
                )
            } catch (_: Throwable) {
                com.ultrahacker.englishadventure.data.repo.RepoResult.error("claim_failed")
            }
            when (result) {
                is com.ultrahacker.englishadventure.data.repo.RepoResult.Success -> {
                    runCatching { container.analyticsTracker.logDailyChallengeCompleted(def.id) }
                    // Keep local state fresh even before the listener round-trips.
                    _state.value = _state.value.copy(
                        claiming = false,
                        todayState = result.data,
                        claimErrorCause = null,
                    )
                }
                is com.ultrahacker.englishadventure.data.repo.RepoResult.Error -> {
                    _state.value = _state.value.copy(claiming = false, claimErrorCause = result.cause)
                }
            }
        }
    }
}

private fun challengeEmoji(def: DailyChallengeDef?): String {
    if (def == null) return "📅"
    val key = (def.id + " " + def.title.en).lowercase()
    return when {
        "lesson" in key || "step" in key -> "📚"
        "shar" in key || "flawless" in key || "score" in key -> "🎯"
        "word" in key -> "🔤"
        "play" in key || "game" in key -> "🎮"
        else -> "📅"
    }
}

/** Today's mission card with animated progress ring + one-tap claim. */
@Composable
fun DailyChallengeScreen(onBack: () -> Unit) {
    val container = appContainer()
    val viewModel: DailyChallengeViewModel = screenViewModel { DailyChallengeViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val reducedMotion = settings.reducedMotion

    var confettiTick by remember { mutableIntStateOf(0) }

    val daily = state.todayState
    val target = daily?.target ?: state.def?.target ?: 1
    val progress = daily?.progress ?: 0
    val canClaim = daily != null && !daily.claimed && progress >= target && target > 0

    LaunchedEffect(daily?.claimed) {
        if (daily?.claimed == true && !reducedMotion) confettiTick++
    }

    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Box(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                KidTopBar(
                    title = str(lang, "📅 Daily Challenge", "📅 डेली चैलेंज", "📅 Daily Challenge"),
                    backContentDesc = str(lang, "Back to home", "होम पर वापस", "Home par wapas"),
                    onBack = onBack,
                )

                if (state.loading && state.def == null) {
                    LoadingBox(label = str(lang, "Finding today's mission…", "आज का मिशन खोज रहे हैं…", "Aaj ka mission dhoondh rahe hain…"))
                } else {
                    Column(
                        modifier = Modifier.padding(horizontal = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(text = challengeEmoji(state.def), fontSize = 46.sp)
                                Text(
                                    text = state.def?.title?.get(lang) ?: str(lang, "Today's Mission", "आज का मिशन", "Aaj ka mission"),
                                    style = MaterialTheme.typography.titleLarge,
                                    textAlign = TextAlign.Center,
                                )
                                Text(
                                    text = state.def?.description?.get(lang) ?: "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    textAlign = TextAlign.Center,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                                )

                                ProgressRing(progress = progress, target = target, animate = !reducedMotion)

                                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    RewardPill(emoji = "⚡", amount = state.def?.xpReward ?: 0)
                                    RewardPill(emoji = "⭐", amount = state.def?.starReward ?: 0)
                                }

                                when {
                                    daily?.claimed == true -> {
                                        Surface(shape = RoundedCornerShape(18.dp), color = KidPalette.CorrectGreen.copy(alpha = 0.2f)) {
                                            Text(
                                                text = str(lang, "Claimed ✓ Great job! 🎉", "मिल गया ✓ शाबाश! 🎉", "Mil gaya ✓ Shabash! 🎉"),
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                            )
                                        }
                                    }
                                    canClaim -> KidButton(
                                        text = str(
                                            lang,
                                            "Claim reward 🎁",
                                            "इनाम लो 🎁",
                                            "Inaam le lo 🎁",
                                        ),
                                        onClick = viewModel::claim,
                                        enabled = !state.claiming,
                                        containerColor = KidPalette.CorrectGreen,
                                    )
                                    else -> Text(
                                        text = str(
                                            lang,
                                            "Keep going! Finish the mission to claim ⭐",
                                            "लगे रहो! मिशन पूरा करके इनाम लो ⭐",
                                            "Lage raho! Mission pura karke inaam lo ⭐",
                                        ),
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center,
                                    )
                                }

                                state.claimErrorCause?.let { cause ->
                                    Text(
                                        text = if (cause == "already_claimed") {
                                            str(lang, "Already claimed today ✓", "आज पहले ही ले लिया ✓", "Aaj pehle hi le liya ✓")
                                        } else {
                                            str(lang, "Couldn't claim right now — try again!", "अभी claim नहीं हुआ - फिर कोशिश करो!", "Abhi claim nahi hua - phir try karo!")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.error,
                                    )
                                }
                            }
                        }

                        Text(
                            text = str(
                                lang,
                                "🌙 Naya challenge kal! Come back tomorrow for a fresh mission.",
                                "🌙 नया चैलेंज कल! कल फ्रेश मिशन के लिए आना।",
                                "🌙 Naya challenge kal! Kal fresh mission ke liye aana.",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                        )
                        Text(
                            text = str(
                                lang,
                                "Your past challenges stay saved in your adventure book 📖",
                                "पुराने चैलेंज तुम्हारी एडवेंचर बुक में सेव रहते हैं 📖",
                                "Purane challenges tumhari adventure book mein save rehte hain 📖",
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                        )
                        Spacer(modifier = Modifier.height(24.dp))
                    }
                }
            }

            ConfettiOverlay(trigger = confettiTick, enabled = !reducedMotion)
        }
    }
}

@Composable
private fun ProgressRing(progress: Int, target: Int, animate: Boolean) {
    val fraction = if (target <= 0) 0f else (progress.toFloat() / target).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = fraction,
        animationSpec = if (animate) {
            androidx.compose.animation.core.tween(durationMillis = 700)
        } else {
            snap()
        },
        label = "ring",
    )
    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(170.dp)) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = 22f, cap = StrokeCap.Round)
            val inset = stroke.width / 2 + 6f
            drawArc(
                color = Color.LightGray.copy(alpha = 0.45f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                style = stroke,
            )
            drawArc(
                color = KidPalette.StarGold,
                startAngle = -90f,
                sweepAngle = 360f * animatedFraction,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = Size(size.width - inset * 2, size.height - inset * 2),
                style = stroke,
            )
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            AnimatedCounterText(target = progress, animate = animate, style = MaterialTheme.typography.headlineMedium)
            Text(text = "/$target", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
    }
}

@Composable
private fun RewardPill(emoji: String, amount: Int) {
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = emoji, fontSize = 17.sp)
            AnimatedCounterText(target = amount, animate = true, style = MaterialTheme.typography.titleSmall)
        }
    }
}
