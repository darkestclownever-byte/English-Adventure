package com.ultrahacker.englishadventure.ui.screens.revision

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.MistakeRecord
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.domain.SpacedRepetition
import com.ultrahacker.englishadventure.ui.screens.common.AnimatedCounterText
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class RevisionUiState(
    val loading: Boolean = true,
    /** Un-mastered mistakes, most-repeated first (revision priority). */
    val queue: List<MistakeRecord> = emptyList(),
    val dueCount: Int = 0,
)

class RevisionViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(RevisionUiState())
    val state: StateFlow<RevisionUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid
            if (uid == null) {
                _state.value = _state.value.copy(loading = false)
                return@launch
            }
            container.mistakeRepository.observeMistakes(uid)
                .catch { emit(emptyList()) }
                .collect { mistakes ->
                    // Priority: most-times-wrong first; ties -> newest wrong.
                    val ordered = mistakes.sortedWith(
                        compareByDescending<MistakeRecord> { it.timesWrong }.thenByDescending { it.lastWrongAt },
                    )
                    val now = System.currentTimeMillis()
                    val due = ordered.count { record ->
                        val intervalDays = SpacedRepetition.nextIntervalDays((record.timesWrong - 1).coerceAtLeast(0))
                        now - record.lastWrongAt >= intervalDays * DAY_MS
                    }
                    _state.value = RevisionUiState(loading = false, queue = ordered, dueCount = due)
                }
        }
    }

    private companion object {
        const val DAY_MS = 24 * 60 * 60 * 1000L
    }
}

/** Revision hub: set size, spaced-repetition due info and start button. */
@Composable
fun RevisionScreen(
    onBack: () -> Unit,
    onStartPractice: () -> Unit,
    onSeeMistakes: () -> Unit,
) {
    val container = appContainer()
    val viewModel: RevisionViewModel = screenViewModel { RevisionViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = str(lang, "🩹 Revision Time", "🩹 रिवीज़न टाइम", "🩹 Revision Time"),
                backContentDesc = str(lang, "Back", "वापस", "Wapas"),
                onBack = onBack,
            )

            when {
                state.loading -> LoadingBox(label = str(lang, "Collecting your questions…", "तुम्हारे सवाल इकट्ठा हो रहे हैं…", "Tumhare sawaal ikatthe ho rahe hain…"))

                state.queue.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(text = "🏆", fontSize = 60.sp)
                        Text(
                            text = str(lang, "No mistakes to fix — champion!", "कोई गलती नहीं - चैंपियन हो तुम!", "Koi galti nahi — champion ho tum!"),
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = str(
                                lang,
                                "Play games or lessons to keep learning 🌟",
                                "सीखते रहने के लिए गेम्स या पाठ खेलो 🌟",
                                "Seekhte rehne ke liye games ya lessons khelo 🌟",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                else -> Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(shape = RoundedCornerShape(26.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(22.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(text = "🧠", fontSize = 46.sp)
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                AnimatedCounterText(
                                    target = state.queue.size,
                                    animate = !settings.reducedMotion,
                                    style = MaterialTheme.typography.displaySmall,
                                )
                                Text(
                                    text = str(lang, "questions to fix", "सवाल ठीक करने हैं", "sawaal fix karne hain"),
                                    style = MaterialTheme.typography.titleMedium,
                                )
                            }
                            if (state.dueCount > 0) {
                                Surface(shape = RoundedCornerShape(14.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                    Text(
                                        text = str(
                                            lang,
                                            "${state.dueCount} due right now ⏰",
                                            "${state.dueCount} अभी बाकी ⏰",
                                            "${state.dueCount} due abhi ⏰",
                                        ),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                    )
                                }
                            }
                            Text(
                                text = str(
                                    lang,
                                    "The trickiest ones come first — you've got this! 💪",
                                    "सबसे मुश्किल सबसे पहले आएंगे - तुम कर सकते हो! 💪",
                                    "Sabse mushkil sabse pehle aayega — tum kar sakte ho! 💪",
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                            )
                            KidButton(
                                text = str(lang, "Start Practice ▶️", "अभ्यास शुरू करो ▶️", "Practice shuru karo ▶️"),
                                onClick = onStartPractice,
                                containerColor = MaterialTheme.colorScheme.primary,
                            )
                            GhostKidButton(
                                text = str(lang, "See my mistakes list 🔍", "गलतियों की सूची देखो 🔍", "Mistakes list dekho 🔍"),
                                onClick = onSeeMistakes,
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }
    }
}
