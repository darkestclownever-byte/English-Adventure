package com.ultrahacker.englishadventure.ui.screens.result

import androidx.lifecycle.ViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.TriText
import com.ultrahacker.englishadventure.data.model.LevelProgress
import com.ultrahacker.englishadventure.data.model.RewardResult
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.domain.StarRules
import com.ultrahacker.englishadventure.domain.UnlockEngine
import com.ultrahacker.englishadventure.ui.screens.quiz.KEY_REWARD_RESULT
import com.ultrahacker.englishadventure.ui.screens.quiz.KEY_SCORE_PCT
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json

/** A badge row for the celebration list. */
data class ResultBadgeUi(
    val id: String,
    val title: TriText,
    val emoji: String,
)

data class ResultUiState(
    val loading: Boolean = true,
    val scorePct: Int = 0,
    /** Stars shown by the fill animation (visual only). */
    val starVisual: Int = 0,
    val xpAwarded: Int = 0,
    val starsAwarded: Int = 0,
    val milestoneHit: Int = 0,
    val milestoneXp: Int = 0,
    val milestoneStars: Int = 0,
    val streakCurrent: Int = 0,
    val badges: List<ResultBadgeUi> = emptyList(),
    /** False => display-only mode (reward sync failed or direct navigation). */
    val accepted: Boolean = false,
    val isBoss: Boolean = false,
    val itemTitle: TriText = TriText(),
    val nextLessonId: String? = null,
    /** True when we recomputed from progress instead of a delivered reward. */
    val fallbackMode: Boolean = false,
)

/**
 * Celebration screen state. Prefers values handed over through the previous
 * back-stack entry's [SavedStateHandle]; falls back to a progress recompute so
 * process death or deep links never crash the flow.
 */
class ResultViewModel(
    private val container: AppContainer,
    private val sessionId: String,
    saved: SavedStateHandle?,
) : ViewModel() {

    private val parts = sessionId.split("|")
    private val itemId: String = parts.getOrNull(0).orEmpty()
    private val kindRaw: String = parts.getOrNull(1) ?: QuizKinds.LEVEL
    private val isBoss: Boolean = kindRaw == QuizKinds.BOSS

    private val _state = MutableStateFlow(ResultUiState(isBoss = isBoss))
    val state: StateFlow<ResultUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            // 1) Try the hand-off payload.
            var reward: RewardResult? = null
            var scorePct: Int? = null
            try {
                val rewardJson = saved?.get<String>(KEY_REWARD_RESULT)
                reward = rewardJson?.let { runCatching { Json.decodeFromString(RewardResult.serializer(), it) }.getOrNull() }
                scorePct = saved?.get<Int>(KEY_SCORE_PCT)
            } catch (_: Throwable) {
            }

            if (reward != null) {
                publishFromReward(reward, scorePct ?: 0)
            } else {
                // 2) Fallback: rebuild the celebration from stored progress.
                val uid = container.authRepository.authState.value?.uid
                var progress: Map<String, LevelProgress> = emptyMap()
                if (uid != null) {
                    try {
                        progress = container.progressRepository.observeProgress(uid)
                            .catch { emit(emptyMap()) }
                            .first()
                    } catch (_: Throwable) {
                    }
                }
                val best = progress[itemId]
                val pct = best?.bestScorePct ?: 0
                _state.value = _state.value.copy(
                    loading = false,
                    scorePct = pct,
                    starVisual = StarRules.scoreToStars(pct, isBoss),
                    fallbackMode = true,
                    itemTitle = itemTitle(),
                    nextLessonId = computeNextLesson(progress),
                )
            }

            runCatching {
                container.analyticsTracker.logTestCompleted(levelId = itemId, scorePct = _state.value.scorePct)
            }
        }
    }

    private fun publishFromReward(reward: RewardResult, scorePct: Int) {
        viewModelScope.launch {
            var badges: List<ResultBadgeUi> = emptyList()
            var streakCurrent = reward.streakUpdated?.current ?: 0

            // Newly earned achievements (best-effort, idempotent server-side).
            val uid = container.authRepository.authState.value?.uid
            if (uid != null && reward.accepted) {
                try {
                    val profile = container.profileRepository.observeProfile(uid).first()
                    if (profile != null) {
                        streakCurrent = maxOf(streakCurrent, profile.streakCurrent)
                        val unlockedIds = container.achievementRepository.unlockNew(profile)
                        val defs = container.contentRepository.achievements()
                        badges = defs.filter { it.id in unlockedIds.toSet() }
                            .map { ResultBadgeUi(it.id, it.title, it.emoji.ifBlank { "🏅" }) }
                    }
                } catch (_: Throwable) {
                    // Badges are cosmetic; never block the celebration.
                }
            }

            _state.value = _state.value.copy(
                loading = false,
                scorePct = scorePct.coerceIn(0, 100),
                starVisual = StarRules.scoreToStars(scorePct, isBoss),
                xpAwarded = reward.xpAwarded,
                starsAwarded = reward.starsAwarded,
                milestoneHit = reward.streakUpdated?.milestoneHit ?: 0,
                milestoneXp = reward.streakUpdated?.milestoneXp ?: 0,
                milestoneStars = reward.streakUpdated?.milestoneStars ?: 0,
                streakCurrent = streakCurrent,
                badges = badges,
                accepted = reward.accepted,
                itemTitle = itemTitle(),
                nextLessonId = computeNextLesson(emptyMap()), // refined below
            )
            // Refresh next-lesson with real progress data.
            val uid2 = container.authRepository.authState.value?.uid
            if (uid2 != null) {
                try {
                    val progress = container.progressRepository.observeProgress(uid2)
                        .catch { emit(emptyMap<String, LevelProgress>()) }
                        .first()
                    _state.value = _state.value.copy(nextLessonId = computeNextLesson(progress))
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun itemTitle(): TriText = try {
        container.contentRepository.lesson(itemId)?.title ?: TriText(en = "")
    } catch (_: Throwable) {
        TriText()
    }

    /**
     * Next unlocked lesson inside the same world by order; null when the world
     * is finished or the next node is still locked.
     */
    private fun computeNextLesson(progress: Map<String, LevelProgress>): String? {
        return try {
            val content = container.contentRepository
            val lesson = content.lesson(itemId) ?: return null
            val lessons = content.lessons(lesson.worldId).sortedBy { it.order }
            val currentIndex = lessons.indexOfFirst { it.id == itemId }
            if (currentIndex < 0 || currentIndex + 1 >= lessons.size) return null
            val candidate = lessons[currentIndex + 1]
            val completedLevels = progress.filterValues { it.stars >= 1 }.keys
            if (UnlockEngine.isLevelUnlocked(candidate.order, completedLevels, lessons)) candidate.id else null
        } catch (_: Throwable) {
            null
        }
    }
}

private object QuizKinds {
    const val LEVEL = "level"
    const val BOSS = "boss"
}
