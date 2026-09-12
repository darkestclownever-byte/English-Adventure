package com.ultrahacker.englishadventure.ui.screens.revision

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.MistakeRecord
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.navigation.Routes
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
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

data class MyMistakesUiState(
    val loading: Boolean = true,
    val mistakes: List<MistakeRecord> = emptyList(),
)

class MyMistakesViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(MyMistakesUiState())
    val state: StateFlow<MyMistakesUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid
            if (uid == null) {
                _state.value = _state.value.copy(loading = false)
                return@launch
            }
            container.mistakeRepository.observeMistakes(uid)
                .catch { emit(emptyList<MistakeRecord>()) }
                .collect { mistakes ->
                    _state.value = _state.value.copy(
                        loading = false,
                        mistakes = mistakes.sortedByDescending { it.timesWrong },
                    )
                }
        }
    }

    fun markMastered(questionId: String) {
        val uid = container.authRepository.authState.value?.uid ?: return
        viewModelScope.launch {
            try {
                container.mistakeRepository.markMastered(uid, questionId)
            } catch (_: Throwable) {
            }
        }
    }

    /** Explanation from the full question spec (blank when unresolvable). */
    fun explanationFor(questionId: String, lang: Lang): String =
        try {
            container.contentRepository.allQuestionsById()[questionId]?.second?.explanation?.get(lang).orEmpty()
        } catch (_: Throwable) {
            ""
        }
}

/** The kid's mistake notebook — red strike for wrong, green for right, expandable help. */
@Composable
fun MyMistakesScreen(onBack: () -> Unit, onNavigate: (route: String) -> Unit) {
    val container = appContainer()
    val viewModel: MyMistakesViewModel = screenViewModel { MyMistakesViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        KidTopBar(
            title = str(lang, "🩹 My Mistakes", "🩹 मेरी गलतियाँ", "🩹 Meri Galtiyan"),
            backContentDesc = str(lang, "Back", "वापस", "Wapas"),
            onBack = onBack,
        )

        when {
            state.loading -> LoadingBox(label = str(lang, "Opening your notebook…", "आपकी कॉपी खुल रही है…", "Aapki copy khul rahi hai…"))

            state.mistakes.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text = "🏆", fontSize = 60.sp)
                    Text(
                        text = str(lang, "Koi mistakes nahi! Champion ho tum!", "कोई गलतियाँ नहीं! चैंपियन हो तुम!", "Koi mistakes nahi! Champion ho tum!"),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        text = str(
                            lang,
                            "Keep playing and learning 🌟",
                            "खेलते और सीखते रहो 🌟",
                            "Khelte aur seekhte raho 🌟",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    GhostKidButton(
                        text = str(lang, "Play a game 🎮", "गेम खेलो 🎮", "Game khelo 🎮"),
                        onClick = { onNavigate(Routes.GAMES_HUB) },
                    )
                }
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item {
                    Text(
                        text = str(
                            lang,
                            "${state.mistakes.size} questions to fix — you've got this! 💪",
                            "${state.mistakes.size} सवाल ठीक करने हैं - तुम कर सकते हो! 💪",
                            "${state.mistakes.size} sawaal fix karne hain — tum kar sakte ho! 💪",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.7f),
                    )
                }
                items(state.mistakes, key = { it.questionId }) { mistake ->
                    MistakeCard(
                        mistake = mistake,
                        explanation = viewModel.explanationFor(mistake.questionId, lang),
                        lang = lang,
                        onPracticeAgain = { onNavigate(Routes.REVISION) },
                        onMastered = { viewModel.markMastered(mistake.questionId) },
                    )
                }
                item { Spacer(modifier = Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
private fun MistakeCard(
    mistake: MistakeRecord,
    explanation: String,
    lang: Lang,
    onPracticeAgain: () -> Unit,
    onMastered: () -> Unit,
) {
    var expanded by remember(mistake.questionId) { mutableStateOf(false) }

    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = mistake.questionText.ifBlank { str(lang, "(question text missing)", "(सवाल का टेक्स्ट नहीं मिला)", "(sawaal ka text nahi mila)") },
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "❌ ${mistake.yourAnswer}",
                    color = KidPalette.WrongRed,
                    style = MaterialTheme.typography.bodyMedium,
                    textDecoration = TextDecoration.LineThrough,
                )
                Text(text = "➜", fontSize = 14.sp)
                Text(
                    text = "✅ ${mistake.correctAnswer}",
                    color = KidPalette.CorrectGreen,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "🔁 ×${mistake.timesWrong}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                )
                Spacer(modifier = Modifier.weight(1f))
                if (explanation.isNotBlank()) {
                    Surface(
                        onClick = { expanded = !expanded },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                    ) {
                        Text(
                            text = if (expanded) str(lang, "Hide help ▲", "मदद छुपाओ ▲", "Help chhupao ▲") else str(lang, "Why? 💡", "क्यों? 💡", "Kyun? 💡"),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
            if (expanded && explanation.isNotBlank()) {
                Surface(color = KidPalette.SkyBlue.copy(alpha = 0.15f), shape = RoundedCornerShape(12.dp)) {
                    Text(text = "💬 $explanation", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(10.dp))
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                GhostKidButton(
                    text = str(lang, "Practice again 💪", "फिर अभ्यास 💪", "Phir practice 💪"),
                    onClick = onPracticeAgain,
                    modifier = Modifier.weight(1f),
                )
                KidButton(
                    text = str(lang, "✓ Mastered", "✓ सीख लिया", "✓ Master ho gaya"),
                    onClick = onMastered,
                    containerColor = KidPalette.CorrectGreen,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
