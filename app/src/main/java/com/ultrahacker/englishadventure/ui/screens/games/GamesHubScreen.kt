package com.ultrahacker.englishadventure.ui.screens.games

import androidx.compose.foundation.background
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
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.navigation.Routes
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.StatPill
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/** Hub state: live star balance + per-game best scores (`game_<id>` keys). */
data class GamesHubUiState(
    val loading: Boolean = true,
    val stars: Int = 0,
    val bestScores: Map<String, Int> = emptyMap(),
)

class GamesHubViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(GamesHubUiState())
    val state: StateFlow<GamesHubUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid
            if (uid == null) {
                _state.value = _state.value.copy(loading = false)
                return@launch
            }
            combine(
                container.profileRepository.observeProfile(uid).catch { emit(null) },
                container.progressRepository.observeProgress(uid)
                    .catch { emit(emptyMap<String, LevelProgress>()) },
            ) { profile, progress ->
                GamesHubUiState(
                    loading = false,
                    stars = profile?.stars ?: 0,
                    bestScores = progress
                        .filterKeys { it.startsWith("game_") }
                        .mapValues { it.value.bestScorePct },
                )
            }.collect { _state.value = it }
        }
    }
}

private data class GameCardData(
    val route: String,
    val emoji: String,
    val titleEn: String,
    val titleHi: String,
    val titleHinglish: String,
    val taglineEn: String,
    val taglineHi: String,
    val taglineHinglish: String,
    val progressKey: String,
    val backgroundHex: Long,
)

private val GAME_CARDS = listOf(
    GameCardData(
        route = Routes.GAME_WORD_CATCHER,
        emoji = "🎯",
        titleEn = "Word Catcher", titleHi = "वर्ड कैचर", titleHinglish = "Word Catcher",
        taglineEn = "Catch the right word!", taglineHi = "सही शब्द पकड़ो!", taglineHinglish = "Sahi word pakdo!",
        progressKey = "game_word_catcher",
        backgroundHex = 0x33FF7043,
    ),
    GameCardData(
        route = Routes.GAME_SENTENCE_BUILDER,
        emoji = "🧩",
        titleEn = "Sentence Builder", titleHi = "सेंटेंस बिल्डर", titleHinglish = "Sentence Builder",
        taglineEn = "Fix jumbled sentences!", taglineHi = "उलझे वाक्य सुधारो!", taglineHinglish = "Jumbled sentence theek karo!",
        progressKey = "game_sentence_builder",
        backgroundHex = 0x334FC3F7,
    ),
    GameCardData(
        route = Routes.GAME_GRAMMAR_BATTLE,
        emoji = "⚔️",
        titleEn = "Grammar Battle", titleHi = "ग्रामर बैटल", titleHinglish = "Grammar Battle",
        taglineEn = "Defeat the grammar boss!", taglineHi = "ग्रामर बॉस को हराओ!", taglineHinglish = "Grammar boss ko harao!",
        progressKey = "game_grammar_battle",
        backgroundHex = 0x40AB47BC,
    ),
)

/** Colorful grid of mini-games with best-score chips. */
@Composable
fun GamesHubScreen(
    onBack: () -> Unit,
    onOpenGame: (route: String) -> Unit,
) {
    val container = appContainer()
    val viewModel: GamesHubViewModel = screenViewModel { GamesHubViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val animate = !settings.reducedMotion

    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = str(lang, "🎮 Games Hub", "🎮 गेम्स हब", "🎮 Games Hub"),
                backContentDesc = str(lang, "Back to home", "होम पर वापस", "Home par wapas"),
                onBack = onBack,
            )
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatPill(
                    emoji = "⭐",
                    value = state.stars,
                    label = "",
                    animate = animate,
                )
                Text(
                    text = str(
                        lang,
                        "Play, learn, earn stars! 🌟",
                        "खेलो, सीखो, सितारे कमाओ! 🌟",
                        "Khelo, seekho, stars kamao! 🌟",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                GAME_CARDS.forEach { card ->
                    GameCard(
                        data = card,
                        bestPct = state.bestScores[card.progressKey],
                        lang = lang,
                        onClick = { onOpenGame(card.route) },
                    )
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun GameCard(
    data: GameCardData,
    bestPct: Int?,
    lang: Lang,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = Color(data.backgroundHex),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(18.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f), RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = data.emoji, fontSize = 40.sp)
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = str(lang, data.titleEn, data.titleHi, data.titleHinglish),
                    style = MaterialTheme.typography.titleLarge,
                )
                Text(
                    text = str(lang, data.taglineEn, data.taglineHi, data.taglineHinglish),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                )
                BestChip(bestPct = bestPct, lang = lang)
            }
        }
    }
}

@Composable
private fun BestChip(bestPct: Int?, lang: Lang) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
    ) {
        Text(
            text = if (bestPct != null && bestPct > 0) {
                "🏆 " + str(lang, "Best: ", "बेस्ट: ", "Best: ") + "$bestPct%"
            } else {
                "✨ " + str(lang, "New game!", "नया गेम!", "Naya game!")
            },
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}
