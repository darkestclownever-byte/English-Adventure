package com.ultrahacker.englishadventure.ui.screens.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.data.model.DailyChallengeDef
import com.ultrahacker.englishadventure.data.model.DailyChallengeState
import com.ultrahacker.englishadventure.data.model.LessonSpec
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.data.model.WorldMeta
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.domain.UnlockEngine
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** Everything the home dashboard renders; all fields null-safe for kids. */
data class HomeUiState(
    val loading: Boolean = true,
    val profile: UserProfile? = null,
    val avatarEmoji: String = "🦊",
    val progress: Map<String, LevelProgress> = emptyMap(),
    val nextLesson: LessonSpec? = null,
    val nextLessonWorld: WorldMeta? = null,
    val dailyDef: DailyChallengeDef? = null,
    val dailyState: DailyChallengeState? = null,
)

/**
 * Live dashboard state: profile + progress + today's challenge, combined into
 * one snapshot. Also derives "Continue Learning" via [UnlockEngine].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(HomeUiState())
    val state: StateFlow<HomeUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                container.authRepository.authState,
                container.userSettingsRepository.settingsFlow,
            ) { user, _ -> user }.flatMapLatest { user ->
                if (user == null) {
                    flowOf(Triple(null as UserProfile?, emptyMap(), emptyList<DailyChallengeState>()))
                } else {
                    combine(
                        container.profileRepository.observeProfile(user.uid).catch { emit(null) },
                        container.progressRepository.observeProgress(user.uid).catch { emit(emptyMap()) },
                        container.challengeRepository.observeDaily(user.uid).catch { emit(DAILY_FALLBACK) },
                    ) { profile, progress, daily ->
                        Triple(profile, progress, listOf(daily))
                    }
                }
            }.collect { (profile, progress, dailies) ->
                val dailyState = dailies.firstOrNull()
                val nextUp = computeNextLesson(progress)
                _state.value = HomeUiState(
                    loading = false,
                    profile = profile,
                    avatarEmoji = container.contentRepository.avatars()
                        .firstOrNull { it.id == (profile?.avatarId ?: "fox") }?.emoji ?: "🦊",
                    progress = progress,
                    nextLesson = nextUp?.second,
                    nextLessonWorld = nextUp?.first,
                    dailyDef = container.challengeRepository.todaysChallenge(),
                    dailyState = dailyState,
                )
            }
        }
    }

    /**
     * First world-unlocked lesson that is itself unlocked and not yet cleared
     * (stars == 0). Returns null when the whole curriculum is complete.
     */
    private fun computeNextLesson(progress: Map<String, LevelProgress>): Pair<WorldMeta, LessonSpec>? {
        val content = container.contentRepository
        val worlds = try {
            content.worlds().sortedBy { it.order }
        } catch (_: Throwable) {
            return null
        }
        if (worlds.isEmpty()) return null
        val completedLevels = progress.filterValues { it.stars >= 1 }.keys
        val groupedByWorld = worlds.associate { world ->
            UnlockEngine.worldIdFor(world.order) to
                contentLessons(content, world.id).mapNotNull { progress[it.id] }
        }
        for (world in worlds) {
            if (!UnlockEngine.isWorldUnlocked(world.order, worlds, groupedByWorld)) break
            val lessons = contentLessons(content, world.id)
            val candidate = lessons.firstOrNull { lesson ->
                UnlockEngine.isLevelUnlocked(lesson.order, completedLevels, lessons) &&
                    (progress[lesson.id]?.stars ?: 0) == 0
            }
            if (candidate != null) return world to candidate
        }
        return null
    }

    private fun contentLessons(content: com.ultrahacker.englishadventure.data.repo.ContentRepository, worldId: String): List<LessonSpec> =
        try {
            content.lessons(worldId)
        } catch (_: Throwable) {
            emptyList()
        }

    private companion object {
        val DAILY_FALLBACK = DailyChallengeState(date = "", progress = 0, target = 1)
    }
}
