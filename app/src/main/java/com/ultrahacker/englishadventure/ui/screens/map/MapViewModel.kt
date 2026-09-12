package com.ultrahacker.englishadventure.ui.screens.map

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.TriText
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.data.model.WorldMeta
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.domain.UnlockEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class WorldCardUi(
    val world: WorldMeta,
    val unlocked: Boolean,
    /** Localized reason shown under the lock; blank when unlocked. */
    val lockReason: TriText = TriText(),
    val levelsDone: Int = 0,
    val levelsTotal: Int = 0,
)

data class MapUiState(
    val loading: Boolean = true,
    val worlds: List<WorldCardUi> = emptyList(),
)

/**
 * Builds the world list with unlock gating + completion percentages.
 * Lock reasons point at the previous world that still needs clearing.
 */
class MapViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(MapUiState())
    val state: StateFlow<MapUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.progressRepository.observeProgress(uidOrNull() ?: "")
                .catch { emit(emptyMap<String, LevelProgress>()) }
                .collect { progress -> publish(progress) }
        }
    }

    private fun uidOrNull(): String? = container.authRepository.authState.value?.uid

    private fun publish(progress: Map<String, LevelProgress>) {
        val content = container.contentRepository
        val worlds: List<WorldMeta> = try {
            content.worlds().sortedBy { it.order }
        } catch (_: Throwable) {
            emptyList()
        }
        if (worlds.isEmpty()) {
            _state.value = MapUiState(loading = false, worlds = emptyList())
            return
        }
        val grouped: Map<String, List<LevelProgress>> = worlds.associate { world ->
            UnlockEngine.worldIdFor(world.order) to lessonsOf(content, world.id).mapNotNull { progress[it.id] }
        }
        val cards = worlds.mapIndexed { index, world ->
            val unlocked = UnlockEngine.isWorldUnlocked(world.order, worlds, grouped)
            val rows = grouped[UnlockEngine.worldIdFor(world.order)].orEmpty()
            val prev = worlds.getOrNull(index - 1)
            WorldCardUi(
                world = world,
                unlocked = unlocked,
                lockReason = if (prev != null) {
                    TriText(
                        en = "Clear \"${prev.title.en}\" first!",
                        hi = "पहले \"${prev.title.hi.ifBlank { prev.title.en }}\" जीतो!",
                        hinglish = "Pehle \"${prev.title.hinglish.ifBlank { prev.title.en }}\" jeeto!",
                    )
                } else {
                    TriText()
                },
                levelsDone = rows.count { it.stars >= 1 },
                levelsTotal = lessonsOf(content, world.id).size,
            )
        }
        _state.value = MapUiState(loading = false, worlds = cards)
    }

    private fun lessonsOf(content: com.ultrahacker.englishadventure.data.repo.ContentRepository, worldId: String) =
        try {
            content.lessons(worldId)
        } catch (_: Throwable) {
            emptyList()
        }
}
