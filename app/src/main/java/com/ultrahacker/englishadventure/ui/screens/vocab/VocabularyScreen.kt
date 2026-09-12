package com.ultrahacker.englishadventure.ui.screens.vocab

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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.VocabularyWord
import com.ultrahacker.englishadventure.di.AppContainer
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

data class VocabularyUiState(
    val loading: Boolean = true,
    val words: List<VocabularyWord> = emptyList(),
    val categories: List<String> = emptyList(),
    /** null = All categories. */
    val selectedCategory: String? = null,
    val query: String = "",
    val learnedIds: Set<String> = emptySet(),
)

class VocabularyViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(VocabularyUiState())
    val state: StateFlow<VocabularyUiState> = _state.asStateFlow()

    private var allWords: List<VocabularyWord> = emptyList()

    init {
        viewModelScope.launch {
            allWords = try {
                container.contentRepository.vocabulary()
            } catch (_: Throwable) {
                emptyList()
            }
            val categories = allWords.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
            recompute()
            _state.value = _state.value.copy(loading = false, categories = categories)
        }
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid ?: return@launch
            container.vocabularyRepository.observeLearned(uid)
                .catch { emit(emptySet<String>()) }
                .collect { learned ->
                    _state.value = _state.value.copy(learnedIds = learned)
                }
        }
    }

    fun selectCategory(category: String?) {
        _state.value = _state.value.copy(selectedCategory = category)
        recompute()
    }

    fun setQuery(query: String) {
        _state.value = _state.value.copy(query = query)
        recompute()
    }

    private fun recompute() {
        val s = _state.value
        val q = s.query.trim().lowercase()
        val filtered = allWords.filter { word ->
            (s.selectedCategory == null || word.category == s.selectedCategory) &&
                (q.isEmpty() ||
                    word.word.lowercase().contains(q) ||
                    word.meaningHi.contains(q) ||
                    word.meaningHinglish.lowercase().contains(q))
        }
        _state.value = s.copy(words = filtered)
    }

    /** Toggle learned; marking new words nudges the daily challenge too. */
    fun toggleLearned(wordId: String) {
        val uid = container.authRepository.authState.value?.uid ?: return
        val isLearned = wordId in _state.value.learnedIds
        viewModelScope.launch {
            if (isLearned) {
                try {
                    container.vocabularyRepository.unmarkLearned(uid, listOf(wordId))
                } catch (_: Throwable) {
                }
            } else {
                try {
                    val result = container.vocabularyRepository.markLearned(uid, listOf(wordId))
                    val newCount = (result as? com.ultrahacker.englishadventure.data.repo.RepoResult.Success<Int>)?.data ?: 0
                    if (newCount > 0) {
                        try {
                            container.challengeRepository.incrementDaily(uid, 1)
                        } catch (_: Throwable) {
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

}

/** Word bank browser: category chips + search + learned toggles + per-word TTS. */
@Composable
fun VocabularyScreen(onBack: () -> Unit) {
    val container = appContainer()
    val viewModel: VocabularyViewModel = screenViewModel { VocabularyViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    // Per-row TTS.
    val tts = remember { container.newTextToSpeechManager() }
    DisposableEffect(Unit) {
        onDispose { tts.shutdown() }
    }
    val speakEnabled = settings.ttsEnabled

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        KidTopBar(
            title = str(lang, "🔤 Vocabulary", "🔤 शब्दावली", "🔤 Vocabulary"),
            backContentDesc = str(lang, "Back to home", "होम पर वापस", "Home par wapas"),
            onBack = onBack,
        )

        // Learned progress bar.
        val total = state.words.size
        val learnedCount = state.words.count { it.id in state.learnedIds }
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = str(lang, "Words learned", "सीखे गए शब्द", "Words seekhe"),
                    style = MaterialTheme.typography.labelMedium,
                )
                Text(
                    text = "$learnedCount/$total",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            LinearProgressIndicator(
                progress = { if (total == 0) 0f else learnedCount.toFloat() / total },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = KidPalette.CorrectGreen,
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = state.query,
            onValueChange = viewModel::setQuery,
            placeholder = { Text(str(lang, "Search words…", "शब्द खोजो…", "Words dhoondo…")) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Category filter chips.
        LazyRow(
            contentPadding = PaddingValues(horizontal = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item {
                FilterChipSimple(
                    label = str(lang, "All", "सभी", "All") + " ✨",
                    selected = state.selectedCategory == null,
                    onClick = { viewModel.selectCategory(null) },
                )
            }
            items(state.categories) { category ->
                FilterChipSimple(
                    label = category,
                    selected = state.selectedCategory == category,
                    onClick = { viewModel.selectCategory(category) },
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))

        when {
            state.loading -> LoadingBox(label = str(lang, "Loading words…", "शब्द लोड हो रहे हैं…", "Words load ho rahe hain…"))
            state.words.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = str(lang, "No words found 🤔", "कोई शब्द नहीं मिला 🤔", "Koi word nahi mila 🤔"),
                    style = MaterialTheme.typography.titleMedium,
                )
            }

            else -> LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(state.words, key = { it.id }) { word ->
                    WordCard(
                        word = word,
                        learned = word.id in state.learnedIds,
                        lang = lang,
                        speakEnabled = speakEnabled,
                        speak = { text -> tts.speak(text) },
                        onToggleLearned = { viewModel.toggleLearned(word.id) },
                    )
                }
                item { Spacer(modifier = Modifier.height(20.dp)) }
            }
        }
    }
}

@Composable
private fun FilterChipSimple(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        modifier = Modifier.height(44.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}

@Composable
private fun WordCard(
    word: VocabularyWord,
    learned: Boolean,
    lang: Lang,
    speakEnabled: Boolean,
    speak: (String) -> Unit,
    onToggleLearned: () -> Unit,
) {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 1.dp) {
        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text = word.emoji.ifBlank { "🔤" }, fontSize = 30.sp)
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = word.word, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    if (speakEnabled) {
                        Surface(
                            onClick = { speak(word.word) },
                            shape = RoundedCornerShape(12.dp),
                            color = KidPalette.SkyBlue.copy(alpha = 0.2f),
                        ) {
                            Text(text = "🔊", fontSize = 15.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp))
                        }
                    }
                }
                if (word.meaningHi.isNotBlank()) {
                    Text(text = word.meaningHi, style = MaterialTheme.typography.bodySmall)
                }
                if (word.meaningHinglish.isNotBlank()) {
                    Text(
                        text = word.meaningHinglish,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    )
                }
                if (word.exampleSentence.isNotBlank()) {
                    Text(
                        text = "\"${word.exampleSentence}\"",
                        style = MaterialTheme.typography.bodySmall,
                        fontStyle = FontStyle.Italic,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            Surface(
                onClick = onToggleLearned,
                shape = RoundedCornerShape(14.dp),
                color = if (learned) KidPalette.CorrectGreen else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp)) {
                    Text(
                        text = if (learned) "✓ ${str(lang, "Learned", "सीखा", "Seekh liya")}" else "✓?",
                        color = if (learned) androidx.compose.ui.graphics.Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}
