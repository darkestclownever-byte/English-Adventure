package com.ultrahacker.englishadventure.ui.screens.stories

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.data.model.StorySpec
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class StoriesListUiState(
    val loading: Boolean = true,
    val stories: List<StorySpec> = emptyList(),
    /** storyId -> best stars earned (progress key `story_<id>`). */
    val storyStars: Map<String, Int> = emptyMap(),
)

class StoriesListViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(StoriesListUiState())
    val state: StateFlow<StoriesListUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid
            if (uid == null) {
                _state.value = _state.value.copy(loading = false)
                return@launch
            }
            container.progressRepository.observeProgress(uid)
                .catch { emit(emptyMap<String, LevelProgress>()) }
                .collect { progress ->
                    val storyStars = progress
                        .filterKeys { it.startsWith("story_") }
                        .mapValues { entry -> entry.value.stars }
                    _state.value = StoriesListUiState(
                        loading = false,
                        stories = try {
                            container.contentRepository.stories()
                        } catch (_: Throwable) {
                            emptyList()
                        },
                        storyStars = storyStars,
                    )
                }
        }
    }
}

/** Story library: emoji cards with step counts and completion badges. */
@Composable
fun StoriesListScreen(
    onBack: () -> Unit,
    onOpenStory: (storyId: String) -> Unit,
) {
    val container = appContainer()
    val viewModel: StoriesListViewModel = screenViewModel { StoriesListViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = str(lang, "📚 Story Mode", "📚 कहानी मोड", "📚 Story Mode"),
                backContentDesc = str(lang, "Back to home", "होम पर वापस", "Home par wapas"),
                onBack = onBack,
            )
            Text(
                text = str(
                    lang,
                    "Read fun stories and answer questions! 🌟",
                    "मज़ेदार कहानियाँ पढ़ो और सवालों के जवाब दो! 🌟",
                    "Mazedaar kahaniyan padho aur sawaalon ke jawab do! 🌟",
                ),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = 18.dp),
            )
            Spacer(modifier = Modifier.height(10.dp))
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 18.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(state.stories, key = { it.id }) { story ->
                    StoryCard(
                        story = story,
                        completed = (state.storyStars["story_${story.id}"] ?: 0) >= 1,
                        lang = lang,
                        onClick = { onOpenStory(story.id) },
                    )
                }
                item {
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }
    }
}

@Composable
private fun StoryCard(
    story: StorySpec,
    completed: Boolean,
    lang: Lang,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(text = story.emoji.ifBlank { "📖" }, fontSize = 40.sp)
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(text = story.title.get(lang), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = str(lang, "${story.steps.size} steps", "${story.steps.size} कदम", "${story.steps.size} steps") +
                        " • " + str(lang, "Tap to read!", "पढ़ने के लिए टैप करो!", "Padhne ke liye tap karo!"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                )
            }
            if (completed) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                    Text(
                        text = "✓",
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        fontSize = 16.sp,
                    )
                }
            } else {
                Text(text = "▶️", fontSize = 22.sp)
            }
        }
    }
}
