package com.ultrahacker.englishadventure.ui.screens.quiz

import android.util.Log
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.AttemptKinds
import com.ultrahacker.englishadventure.data.model.AttemptRequest
import com.ultrahacker.englishadventure.data.model.LessonSpec
import com.ultrahacker.englishadventure.data.model.QuestionSpec
import com.ultrahacker.englishadventure.data.model.RewardResult
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.screens.common.str
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The question-engine state machine. Hearts-free by design: wrong answers are
 * recorded as mistakes and the kid keeps playing.
 */
data class QuizUiState(
    val loading: Boolean = true,
    val fatalError: Boolean = false,
    val lesson: LessonSpec? = null,
    val questions: List<QuestionSpec> = emptyList(),
    val index: Int = 0,
    val correctCount: Int = 0,
    val answeredCount: Int = 0,
    /** null = awaiting answer; true/false = feedback showing. */
    val feedbackCorrect: Boolean? = null,
    val praiseLine: String = "",
    val encourageLine: String = "",
    val lastGivenAnswer: String = "",
    val stars: Int = 0,
    /** questionId -> number of hint tiers already unlocked. */
    val hintRevealed: Map<String, Int> = emptyMap(),
    val hintSheetOpen: Boolean = false,
    val hintFailed: Boolean = false,
    val submitting: Boolean = false,
    val reward: RewardResult? = null,
    /** True while a failed submission waits on the kid's retry choice. */
    val submitIssue: Boolean = false,
)

class QuizViewModel(
    private val container: AppContainer,
    private val sessionId: String,
) : ViewModel() {

    private val parts = sessionId.split("|")
    private val itemId: String = parts.getOrNull(0).orEmpty()
    private val kindRaw: String = parts.getOrNull(1) ?: KIND_LEVEL
    private val countFromRoute: Int = parts.getOrNull(2)?.toIntOrNull() ?: -1
    private val isBoss: Boolean = kindRaw == KIND_BOSS

    private val _state = MutableStateFlow(QuizUiState())
    val state: StateFlow<QuizUiState> = _state.asStateFlow()

    /** Anti-cheat floor anchor (RewardEngine enforces min ms per question). */
    private var startedElapsedMs: Long = 0L
    /** Stable IDs make a retried callable request free of duplicate charges. */
    private val hintRequestIds = mutableMapOf<String, String>()

    init {
        viewModelScope.launch {
            val lesson: LessonSpec? = try {
                withContext(Dispatchers.Default) { container.contentRepository.lesson(itemId) }
            } catch (_: Throwable) {
                null
            }
            startedElapsedMs = SystemClock.elapsedRealtime()
            _state.value = when {
                lesson == null || lesson.questions.isEmpty() ||
                    (countFromRoute > 0 && lesson.questions.size != countFromRoute) ->
                    _state.value.copy(loading = false, fatalError = true)
                else -> _state.value.copy(
                    loading = false,
                    lesson = lesson,
                    questions = lesson.questions,
                )
            }
            refreshStars()
        }
    }

    // ------------------------------------------------------------------
    // Answering
    // ------------------------------------------------------------------

    fun submitAnswer(question: QuestionSpec, correct: Boolean, givenText: String, lang: Lang) {
        if (_state.value.feedbackCorrect != null) return // already locked
        val praise = PRAISE[(state.value.correctCount) % PRAISE.size]
        val encourage = ENCOURAGE[state.value.answeredCount % ENCOURAGE.size]
        _state.value = _state.value.copy(
            correctCount = _state.value.correctCount + if (correct) 1 else 0,
            answeredCount = _state.value.answeredCount + 1,
            feedbackCorrect = correct,
            praiseLine = str(lang, praise.first, praise.second, praise.third),
            encourageLine = str(lang, encourage.first, encourage.second, encourage.third),
            lastGivenAnswer = givenText,
        )
        val uid = uidOrNull() ?: return
        viewModelScope.launch {
            // Mastery roll + analytics; mistakes persisted best-effort.
            try {
                container.progressRepository.recordAnswer(uid, question.topicId, correct)
                container.analyticsTracker.logQuestionAnswered(question.topicId, correct)
            } catch (_: Throwable) {
                // never block gameplay on telemetry/mastery writes
            }
            if (!correct) {
                try {
                    container.mistakeRepository.addOrUpdate(
                        uid = uid,
                        questionId = question.id,
                        topicId = question.topicId,
                        questionText = question.prompt.get(Lang.EN),
                        yourAnswer = givenText,
                        correctAnswer = question.answer,
                    )
                } catch (_: Throwable) {
                    // offline-safe: revision sync retries next time
                }
            }
        }
    }

    /** Advances to the next question or submits the finished attempt. */
    fun next() {
        val current = _state.value
        if (current.index + 1 < current.questions.size) {
            _state.value = current.copy(
                index = current.index + 1,
                feedbackCorrect = null,
                lastGivenAnswer = "",
                hintSheetOpen = false,
                hintFailed = false,
            )
        } else {
            finishQuiz()
        }
    }

    // ------------------------------------------------------------------
    // Hints
    // ------------------------------------------------------------------

    fun toggleHintSheet(open: Boolean) {
        _state.value = _state.value.copy(hintSheetOpen = open, hintFailed = false)
    }

    /**
     * Unlocks hint tier [tierIndex] (0-based) for [question]; the server applies
     * the fixed [5, 10, 20] star prices and deduplicates retries.
     */
    fun revealHint(question: QuestionSpec, tierIndex: Int) {
        if (tierIndex !in HINT_COSTS.indices) return
        val cost = HINT_COSTS[tierIndex]
        val current = _state.value
        if (current.stars < cost || (current.hintRevealed[question.id] ?: 0) != tierIndex) return
        val uid = uidOrNull() ?: return
        val requestKey = "$itemId:${question.id}:$tierIndex"
        val requestId = hintRequestIds.getOrPut(requestKey) { UUID.randomUUID().toString() }
        viewModelScope.launch {
            val result = try {
                container.profileRepository.spendHintStars(
                    uid = uid,
                    requestId = requestId,
                    tierIndex = tierIndex,
                    levelId = itemId,
                    questionId = question.id,
                )
            } catch (_: Throwable) {
                null
            }
            when {
                result != null && result.isSuccess -> {
                    runCatching {
                        container.analyticsTracker.logHintUsed(levelId = itemId, tierIndex = tierIndex)
                        container.analyticsTracker.logStarSpent(itemId = question.id, amount = cost)
                    }
                    _state.value = _state.value.copy(
                        hintRevealed = _state.value.hintRevealed + (question.id to (tierIndex + 1)),
                        hintFailed = false,
                    )
                    refreshStars()
                }
                else -> _state.value = _state.value.copy(hintFailed = true)
            }
        }
    }

    // ------------------------------------------------------------------
    // Submission
    // ------------------------------------------------------------------

    private fun finishQuiz() {
        val lesson = _state.value.lesson ?: return
        val total = _state.value.questions.size
        if (total <= 0) return
        val uid = uidOrNull()
        if (uid == null) {
            _state.value = _state.value.copy(fatalError = true)
            return
        }
        val scorePct = _state.value.correctCount * 100 / total
        val attempt = AttemptRequest(
            levelOrItemId = lesson.id,
            kind = AttemptKinds.LEVEL, // boss-ness travels via isBoss flag
            scorePct = scorePct.coerceIn(0, 100),
            correct = _state.value.correctCount,
            total = total,
            durationMs = SystemClock.elapsedRealtime() - startedElapsedMs,
            clientEpochMs = System.currentTimeMillis(),
        )
        viewModelScope.launch {
            _state.value = _state.value.copy(submitting = true)
            var prevBest: Int? = null
            try {
                prevBest = container.progressRepository.observeProgress(uid)
                    .first()[lesson.id]?.bestScorePct
            } catch (_: Throwable) {
            }
            Log.i("QuizVM", "[SUBMIT] Starting submission: itemId=$itemId kind=level scorePct=$scorePct correct=${_state.value.correctCount} total=$total durationMs=${SystemClock.elapsedRealtime() - startedElapsedMs}")
            val reward = try {
                val result = container.progressRepository.submitAttempt(
                    uid = uid,
                    attempt = attempt,
                    isBoss = isBoss,
                    prevBest = prevBest,
                )
                Log.i("QuizVM", "[SUBMIT] Result: accepted=${result.accepted} rejectReason=${result.rejectReason} xpAwarded=${result.xpAwarded} starsAwarded=${result.starsAwarded}")
                result
            } catch (t: Throwable) {
                Log.e("QuizVM", "[SUBMIT] EXCEPTION: ${t::class.simpleName}: ${t.message}", t)
                RewardResult(accepted = false, rejectReason = "sync_failed")
            }
            _state.value = _state.value.copy(
                submitting = false,
                reward = reward,
                submitIssue = !reward.accepted,
            )
        }
    }

    /** Re-sends the exact same attempt after a transient failure. */
    fun retrySubmit() {
        _state.value = _state.value.copy(reward = null, submitIssue = false)
        finishQuizRespectingExistingAnswers()
    }

    private fun finishQuizRespectingExistingAnswers() {
        // finishQuiz recomputes from unchanged counters; safe.
        finishQuiz()
    }

    /** Kid chooses to move on even though rewards could not be recorded. */
    fun continueWithoutReward() {
        _state.value = _state.value.copy(submitIssue = false)
    }

    // ------------------------------------------------------------------
    // helpers
    // ------------------------------------------------------------------

    private suspend fun refreshStars() {
        val uid = uidOrNull() ?: return
        try {
            val profile = container.profileRepository.observeProfile(uid).first()
            _state.value = _state.value.copy(stars = profile?.stars ?: 0)
        } catch (_: Throwable) {
            // balance stays stale rather than blocking play
        }
    }

    private fun uidOrNull(): String? = container.authRepository.authState.value?.uid

    companion object {
        const val KIND_LEVEL = "level"
        const val KIND_BOSS = "boss"

        /** Star price of each successive hint tier. */
        val HINT_COSTS = intArrayOf(5, 10, 20)

        private val PRAISE = listOf(
            Triple("Awesome! 🎉", "शाबाश! 🎉", "Awesome! 🎉"),
            Triple("Great job! ⭐", "बहुत बढ़िया! ⭐", "Great job! ⭐"),
            Triple("You are improving! 💪", "तुम सुधर रहे हो! 💪", "You are improving! 💪"),
        )

        private val ENCOURAGE = listOf(
            Triple("Almost there! Try again 🌈", "बस थोड़ा और! फिर कोशिश करो 🌈", "Almost there! Try again 🌈"),
            Triple("Mistakes help us learn 🌱", "गलतियों से ही सीखते हैं 🌱", "Galtiyon se hi seekhte hain 🌱"),
            Triple("You've got this! 💫", "तुम कर सकते हो! 💫", "You've got this! 💫"),
        )
    }
}
