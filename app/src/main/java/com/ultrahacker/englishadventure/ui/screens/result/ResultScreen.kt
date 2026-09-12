package com.ultrahacker.englishadventure.ui.screens.result

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.SavedStateHandle
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.ui.navigation.Routes
import com.ultrahacker.englishadventure.ui.screens.common.AnimatedCounterText
import com.ultrahacker.englishadventure.ui.screens.common.ConfettiOverlay
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import com.ultrahacker.englishadventure.ui.theme.KidPalette
import kotlinx.coroutines.delay

/**
 * Celebration: animated star fill, counting reward chips, streak milestone,
 * new badges and the next-step buttons.
 */
@Composable
fun ResultScreen(
    sessionId: String,
    handoffSavedState: SavedStateHandle?,
    onNextLevel: (lessonId: String) -> Unit,
    onPlayAgain: (sessionId: String) -> Unit,
    onPracticeMistakes: () -> Unit,
    onGoMap: () -> Unit,
) {
    val container = appContainer()
    val viewModel: ResultViewModel = screenViewModel {
        ResultViewModel(container, sessionId, handoffSavedState)
    }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    KidGradientBackground(
        modifier = Modifier.fillMaxSize(),
        colors = if (state.isBoss) {
            listOf(KidPalette.CoralOrange.copy(alpha = 0.85f), KidPalette.SunnyYellow.copy(alpha = 0.6f), KidPalette.CreamBackground)
        } else {
            listOf(KidPalette.CorrectGreen.copy(alpha = 0.75f), KidPalette.SkyBlue.copy(alpha = 0.6f), KidPalette.CreamBackground)
        },
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                state.loading -> LoadingBox(label = str(lang, "Counting stars…", "सितारे गिन रहे हैं…", "Sitaare gin rahe hain…"))
                else -> ResultContent(state = state, lang = lang, reducedMotion = settings.reducedMotion, sessionId = sessionId, onNextLevel = onNextLevel, onPlayAgain = onPlayAgain, onPracticeMistakes = onPracticeMistakes, onGoMap = onGoMap)
            }
            // One confetti burst on entry.
            var burst by remember { mutableIntStateOf(0) }
            LaunchedEffect(Unit) { if (!settings.reducedMotion) burst = 1 }
            ConfettiOverlay(trigger = burst, enabled = !settings.reducedMotion)
        }
    }
}

@Composable
private fun ResultContent(
    state: ResultUiState,
    lang: Lang,
    reducedMotion: Boolean,
    sessionId: String,
    onNextLevel: (String) -> Unit,
    onPlayAgain: (String) -> Unit,
    onPracticeMistakes: () -> Unit,
    onGoMap: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = if (state.isBoss) "⚔️" else "🏆", fontSize = 64.sp)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (state.isBoss) {
                str(lang, "BOSS DEFEATED! ⚔️", "बॉस हराया! ⚔️", "Boss haraya! ⚔️")
            } else {
                str(lang, "LEVEL COMPLETE! 🎉", "लेवल पूरा! 🎉", "Level complete! 🎉")
            },
            style = MaterialTheme.typography.headlineLarge,
            textAlign = TextAlign.Center,
        )
        if (!state.accepted) {
            Text(
                text = str(
                    lang,
                    "Showing your best score 💛",
                    "तुम्हारा बेस्ट स्कोर दिखा रहे हैं 💛",
                    "Best score dikha rahe hain 💛",
                ),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // ---- staggered star fill -----------------------------------------
        StarFillRow(target = state.starVisual, slotCount = if (state.isBoss) 5 else 3, reducedMotion = reducedMotion)

        Spacer(modifier = Modifier.height(14.dp))

        // ---- counting chips ------------------------------------------------
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            RewardChip(emoji = "⚡", value = state.xpAwarded, suffix = "XP", animate = !reducedMotion)
            RewardChip(emoji = "⭐", value = state.starsAwarded, suffix = "", animate = !reducedMotion)
            RewardChip(emoji = "🎯", value = state.scorePct, suffix = "%", animate = !reducedMotion)
        }

        // ---- streak milestone ----------------------------------------------
        if (state.milestoneHit > 0) {
            Spacer(modifier = Modifier.height(12.dp))
            Surface(shape = MaterialTheme.shapes.large, color = KidPalette.StarGold.copy(alpha = 0.4f)) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "🔥 " + str(
                            lang,
                            "${state.milestoneHit}-day streak bonus!",
                            "${state.milestoneHit} दिन की स्ट्रीक बोनस!",
                            "${state.milestoneHit}-day streak bonus!",
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "+${state.milestoneXp} ⚡  +${state.milestoneStars} ⭐",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        } else if (state.streakCurrent > 1) {
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "🔥 ${state.streakCurrent} " + str(lang, "days in a row!", "दिन लगातार!", "din lagataar!"),
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
        }

        // ---- badges ----------------------------------------------------------
        if (state.badges.isNotEmpty()) {
            Spacer(modifier = Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(text = "🏅", fontSize = 22.sp)
                Text(
                    text = state.badges.joinToString(" • ") { it.title.get(lang) },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                )
            }
        }

        Spacer(modifier = Modifier.height(22.dp))

        // ---- action buttons ----------------------------------------------------
        val nextId = state.nextLessonId
        if (nextId != null) {
            KidButton(
                text = str(lang, "Next Level ▶️", "अगला लेवल ▶️", "Next Level ▶️"),
                onClick = { onNextLevel(nextId) },
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            KidButton(
                text = str(lang, "Back to Map 🗺️", "मैप पर वापस 🗺️", "Back to Map 🗺️"),
                onClick = onGoMap,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        GhostKidButton(
            text = str(lang, "Play Again 🔁", "फिर खेलो 🔁", "Phir khelo 🔁"),
            onClick = { onPlayAgain(Routes.quiz(sessionId.substringBefore("|"), if (state.isBoss) "boss" else "level", countOf(sessionId))) },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(10.dp))
        GhostKidButton(
            text = str(lang, "Practice Mistakes 🩹", "गलतियों का अभ्यास 🩹", "Galtiyon ka practice 🩹"),
            onClick = onPracticeMistakes,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

private fun countOf(sessionId: String): Int = sessionId.split("|").getOrNull(2)?.toIntOrNull() ?: 0

@Composable
private fun StarFillRow(target: Int, slotCount: Int, reducedMotion: Boolean) {
    var filled by remember(target) { mutableIntStateOf(if (reducedMotion) target else 0) }
    LaunchedEffect(target, reducedMotion) {
        if (!reducedMotion && target > 0 && filled < target) {
            filled = 0
            repeat(target) {
                delay(280)
                filled++
            }
        } else if (reducedMotion) {
            filled = target
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(slotCount) { index ->
            Text(
                text = if (index < filled) "⭐" else "☆",
                fontSize = 44.sp,
                color = if (index < filled) KidPalette.StarGold else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.35f),
            )
        }
    }
}

@Composable
private fun RewardChip(emoji: String, value: Int, suffix: String, animate: Boolean) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f)) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Text(text = emoji, fontSize = 17.sp)
            AnimatedCounterText(target = value, animate = animate, style = MaterialTheme.typography.titleMedium)
            if (suffix.isNotBlank()) {
                Text(text = suffix, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            }
        }
    }
}
