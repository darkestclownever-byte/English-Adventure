package com.ultrahacker.englishadventure.ui.screens.world

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.data.model.LessonSpec
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.data.model.UnitSpec
import com.ultrahacker.englishadventure.data.model.WorldMeta
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.domain.UnlockEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class LevelNodeUi(
    val lesson: LessonSpec,
    val stars: Int,
    val completed: Boolean,
    val unlocked: Boolean,
    /** First unlocked-but-not-cleared node gets the pulsing highlight. */
    val isNext: Boolean,
)

data class UnitSectionUi(
    val unit: UnitSpec,
    val nodes: List<LevelNodeUi>,
)

data class WorldUiState(
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val world: WorldMeta? = null,
    val units: List<UnitSectionUi> = emptyList(),
)

/**
 * One world's level nodes with stars + gating. Unlock rule mirrors the map:
 * first-by-order level is always open, everything else needs the previous
 * sibling cleared.
 */
class WorldViewModel(private val container: AppContainer, private val worldId: String) : ViewModel() {

    private val _state = MutableStateFlow(WorldUiState())
    val state: StateFlow<WorldUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.progressRepository.observeProgress(uidOrNull() ?: "")
                .catch { emit(emptyMap<String, LevelProgress>()) }
                .collect { progress -> publish(progress) }
        }
    }

    private fun uidOrNull(): String? = container.authRepository.authState.value?.uid

    private fun publish(progress: Map<String, LevelProgress>) {
        if (worldId.isBlank()) {
            _state.value = WorldUiState(loading = false, notFound = true)
            return
        }
        val content = container.contentRepository
        val world = try {
            content.worlds().firstOrNull { it.id == worldId }
        } catch (_: Throwable) {
            null
        }
        if (world == null) {
            _state.value = WorldUiState(loading = false, notFound = true)
            return
        }
        val units: List<UnitSpec> = try {
            content.units(worldId)
        } catch (_: Throwable) {
            emptyList()
        }
        val lessons: List<LessonSpec> = try {
            content.lessons(worldId)
        } catch (_: Throwable) {
            emptyList()
        }
        val completedLevels = progress.filterValues { it.stars >= 1 }.keys
        var nextAssigned = false
        val sections = units.map { unit ->
            val nodes = lessons
                .filter { it.unitId == unit.id }
                .sortedBy { it.order }
                .map { lesson ->
                    val row = progress[lesson.id]
                    val unlocked =
                        UnlockEngine.isLevelUnlocked(lesson.order, completedLevels, lessons)
                    val completed = (row?.stars ?: 0) >= 1
                    var isNext = false
                    if (unlocked && !completed && !nextAssigned) {
                        isNext = true
                        nextAssigned = true
                    }
                    LevelNodeUi(
                        lesson = lesson,
                        stars = row?.stars ?: 0,
                        completed = completed,
                        unlocked = unlocked,
                        isNext = isNext,
                    )
                }
            UnitSectionUi(unit = unit, nodes = nodes)
        }
        _state.value = WorldUiState(loading = false, world = world, units = sections)
    }
}
