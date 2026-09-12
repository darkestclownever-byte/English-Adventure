package com.ultrahacker.englishadventure.ui.screens.revision

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.AttemptKinds
import com.ultrahacker.englishadventure.data.model.MistakeRecord
import com.ultrahacker.englishadventure.data.model.QuestionSpec
import com.ultrahacker.englishadventure.data.model.QuestionTypes
import com.ultrahacker.englishadventure.data.model.RewardResult
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.screens.common.ConfettiOverlay
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.encourageFor
import com.ultrahacker.englishadventure.ui.screens.common.normAnswer
import com.ultrahacker.englishadventure.ui.screens.common.praiseFor
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.stableShuffled
import com.ultrahacker.englishadventure.ui.screens.common.str
import com.ultrahacker.englishadventure.ui.screens.common.submitPlayAttempt
import com.ultrahacker.englishadventure.ui.theme.KidPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** One resolvable practice item: the stored mistake plus its full question. */
data class PracticeItem(val mistake: MistakeRecord, val question: QuestionSpec)

data class RevisionPracticeUiState(
    val loading: Boolean = true,
    val items: List<PracticeItem> = emptyList(),
    val index: Int = 0,
    val feedbackCorrect: Boolean? = null,
    /** True when the kid already fixed this one before (mistake was mastered). */
    val score: Int = 0,
    val finished: Boolean = false,
    val submitting: Boolean = false,
    val reward: RewardResult? = null,
    val submitIssue: Boolean = false,
    val fatalError: Boolean = false,
)

class RevisionPracticeViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(RevisionPracticeUiState())
    val state: StateFlow<RevisionPracticeUiState> = _state.asStateFlow()

    private var startedElapsedMs: Long = SystemClock.elapsedRealtime()
    private var answeredCount: Int = 0

    init {
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid
            if (uid == null) {
                _state.value = _state.value.copy(loading = false, fatalError = true)
                return@launch
            }
            val mistakes: List<MistakeRecord> = try {
                container.mistakeRepository.observeMistakes(uid)
                    .catch { emit(emptyList<MistakeRecord>()) }
                    .first()
            } catch (_: Throwable) {
                emptyList()
            }
            val ordered: List<MistakeRecord> = mistakes.sortedWith(
                compareByDescending<MistakeRecord> { it.timesWrong }.thenByDescending { it.lastWrongAt },
            )
            // Resolve full QuestionSpecs via the cached id index; unresolvable ids are skipped.
            val items: List<PracticeItem> = try {
                val index = container.contentRepository.allQuestionsById()
                ordered.mapNotNull { mistake ->
                    index[mistake.questionId]?.let { (_, question) -> PracticeItem(mistake, question) }
                }
            } catch (_: Throwable) {
                emptyList()
            }
            startedElapsedMs = SystemClock.elapsedRealtime()
            _state.value = if (items.isEmpty()) {
                _state.value.copy(loading = false, fatalError = true)
            } else {
                _state.value.copy(loading = false, items = items)
            }
        }
    }

    fun currentItem(): PracticeItem? = _state.value.items.getOrNull(_state.value.index)

    fun submitAnswer(provided: String) {
        val s = _state.value
        if (s.feedbackCorrect != null || s.finished || s.submitting) return
        val item = s.items.getOrNull(s.index) ?: return
        val correct = normAnswer(provided) == normAnswer(item.question.answer)
        answeredCount++
        _state.value = s.copy(
            feedbackCorrect = correct,
            score = if (correct) s.score + 1 else s.score,
        )
        // Persist mastery/mistake updates best-effort.
        val uid = container.authRepository.authState.value?.uid ?: return
        viewModelScope.launch {
            try {
                if (correct) {
                    container.mistakeRepository.markMastered(uid, item.mistake.questionId)
                    container.progressRepository.recordAnswer(uid, item.question.topicId, true)
                } else {
                    container.mistakeRepository.addOrUpdate(
                        uid = uid,
                        questionId = item.mistake.questionId,
                        topicId = item.question.topicId.ifBlank { item.mistake.topicId },
                        questionText = item.question.prompt.get(Lang.EN).ifBlank { item.mistake.questionText },
                        yourAnswer = provided,
                        correctAnswer = item.question.answer.ifBlank { item.mistake.correctAnswer },
                    )
                    container.progressRepository.recordAnswer(uid, item.question.topicId, false)
                }
            } catch (_: Throwable) {
                // offline-safe: syncs retry on the next session
            }
        }
    }

    fun next() {
        val s = _state.value
        val nextIndex = s.index + 1
        if (nextIndex < s.items.size) {
            _state.value = s.copy(index = nextIndex, feedbackCorrect = null)
        } else {
            finishSession()
        }
    }

    private fun finishSession() {
        val total = _state.value.items.size
        if (total <= 0) return
        val scorePct = _state.value.score * 100 / total
        viewModelScope.launch {
            _state.value = _state.value.copy(submitting = true)
            val reward = submitPlayAttempt(
                container = container,
                itemId = "revision_session",
                kind = AttemptKinds.REVISION,
                scorePct = scorePct,
                correct = _state.value.score,
                total = total,
                startedElapsedMs = startedElapsedMs,
                countAsDailyProgress = false,
            )
            _state.value = _state.value.copy(
                submitting = false,
                finished = true,
                reward = reward,
                submitIssue = !reward.accepted,
            )
        }
    }

    fun retrySubmit() {
        _state.value = _state.value.copy(reward = null, submitIssue = false)
        finishSession()
    }

    fun continueWithoutReward() {
        _state.value = _state.value.copy(submitIssue = false)
    }
}

/**
 * Self-contained revision practice: mirrors QuizScreen feedback (praise /
 * gentle explanation), marks mastered mistakes and submits a `revision`
 * attempt at the end.
 */
@Composable
fun RevisionPracticeScreen(onExit: () -> Unit) {
    val container = appContainer()
    val viewModel: RevisionPracticeViewModel = screenViewModel { RevisionPracticeViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val reducedMotion = settings.reducedMotion
    val item = viewModel.currentItem()

    var confettiTick by remember { mutableIntStateOf(0) }
    var typedText by remember(state.index) { mutableStateOf("") }
    val shakeX = remember { androidx.compose.animation.core.Animatable(0f) }

    androidx.compose.runtime.LaunchedEffect(state.feedbackCorrect) {
        if (state.feedbackCorrect == false && !reducedMotion) {
            listOf(-14f, 12f, -9f, 5f, 0f).forEach { offsetValue ->
                shakeX.animateTo(offsetValue, androidx.compose.animation.core.tween(55))
            }
        } else {
            shakeX.snapTo(0f)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp)
                .graphicsLayer { translationX = shakeX.value },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KidTopBar(
                title = str(lang, "🩹 Practice", "🩹 अभ्यास", "🩹 Practice") +
                    "  ${state.index + 1}/${state.items.size}",
                backContentDesc = str(lang, "Exit practice", "अभ्यास छोड़ो", "Practice chhodo"),
                onBack = onExit,
            )

            when {
                state.loading -> LoadingBox(label = str(lang, "Preparing your set…", "आपका सेट तैयार हो रहा है…", "Aapka set taiyaar ho raha hai…"))

                state.fatalError -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text = "🎉", fontSize = 48.sp)
                    Text(
                        text = str(lang, "Nothing to practice right now!", "अभी कुछ practice करने को नहीं!", "Abhi kuch practice karne ko nahi!"),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    GhostKidButton(text = str(lang, "Go back", "वापस जाओ", "Wapas jao"), onClick = onExit)
                }

                !state.finished && item != null -> {
                    val question = item.question
                    val locked = state.feedbackCorrect != null

                    Text(
                        text = question.prompt.get(lang).ifBlank { item.mistake.questionText },
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                    )

                    when (question.type) {
                        QuestionTypes.TRUE_FALSE -> Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            KidButton(
                                text = "✓ " + str(lang, "True", "सही", "True"),
                                enabled = !locked,
                                containerColor = KidPalette.CorrectGreen,
                                onClick = { viewModel.submitAnswer("true") },
                                modifier = Modifier.weight(1f),
                            )
                            KidButton(
                                text = "✗ " + str(lang, "False", "गलत", "False"),
                                enabled = !locked,
                                containerColor = KidPalette.WrongRed,
                                onClick = { viewModel.submitAnswer("false") },
                                modifier = Modifier.weight(1f),
                            )
                        }

                        QuestionTypes.FILL_BLANK, QuestionTypes.SPELLING -> {
                            OutlinedTextField(
                                value = typedText,
                                onValueChange = { if (!locked) typedText = it.take(40) },
                                label = { Text(str(lang, "Type your answer", "अपना उत्तर लिखो", "Apna jawab likho")) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            KidButton(
                                text = str(lang, "Check ✓", "जाँचो ✓", "Check karo ✓"),
                                enabled = !locked && typedText.isNotBlank(),
                                onClick = { viewModel.submitAnswer(typedText) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        else -> {
                            // MCQ / ODD_ONE_OUT / LISTENING / MATCHING fallback: option cards.
                            val options = remember(question.id) {
                                (question.options.filter { it.isNotBlank() }.ifEmpty {
                                    question.pairs.map { "${it.left} → ${it.right}" }
                                }).stableShuffled(question.id)
                            }
                            options.forEach { option ->
                                Surface(
                                    onClick = { if (!locked) viewModel.submitAnswer(option) },
                                    enabled = !locked,
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                                ) {
                                    Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                        Text(text = option, style = MaterialTheme.typography.titleSmall)
                                    }
                                }
                            }
                        }
                    }

                    when (state.feedbackCorrect) {
                        null -> {}
                        true -> {
                            Surface(color = KidPalette.CorrectGreen.copy(alpha = 0.16f), shape = RoundedCornerShape(20.dp)) {
                                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(text = praiseFor(state.score, lang), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = str(lang, "Mistake fixed! It leaves your list 🎉", "गलती ठीक हो गई! यह सूची से निकल गई 🎉", "Galti fix ho gayi! List se nikal gayi 🎉"),
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    KidButton(
                                        text = if (state.index + 1 < state.items.size) {
                                            str(lang, "Next ➡️", "आगे ➡️", "Next ➡️")
                                        } else {
                                            str(lang, "Finish 🏁", "खत्म करो 🏁", "Finish 🏁")
                                        },
                                        onClick = {
                                            if (!reducedMotion) confettiTick++
                                            viewModel.next()
                                        },
                                        containerColor = KidPalette.CorrectGreen,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                        false -> {
                            Surface(color = KidPalette.WrongRed.copy(alpha = 0.12f), shape = RoundedCornerShape(20.dp)) {
                                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(text = encourageFor(state.index, lang), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    if (question.explanation.get(lang).isNotBlank()) {
                                        Text(text = "💬 " + question.explanation.get(lang), style = MaterialTheme.typography.bodyMedium)
                                    }
                                    Text(
                                        text = "✅ " + str(lang, "Correct:", "सही:", "Sahi:") + " ${question.answer.ifBlank { item.mistake.correctAnswer }}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    KidButton(
                                        text = if (state.index + 1 < state.items.size) {
                                            str(lang, "Got it, next ➡️", "समझ गया, आगे ➡️", "Samajh gaya, next ➡️")
                                        } else {
                                            str(lang, "Finish 🏁", "खत्म करो 🏁", "Finish 🏁")
                                        },
                                        onClick = viewModel::next,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                }

                state.finished -> Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(top = 30.dp),
                ) {
                    Text(text = "🌟", fontSize = 52.sp)
                    Text(
                        text = str(lang, "Revision complete!", "रिवीज़न पूरा!", "Revision complete!"),
                        style = MaterialTheme.typography.headlineSmall,
                    )
                    Text(
                        text = str(lang, "Fixed", "ठीक किए", "Fix kiye") + ": ${state.score}/${state.items.size}",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    if ((state.reward?.xpAwarded ?: 0) > 0) {
                        Text(text = "⚡ +${state.reward?.xpAwarded} XP", style = MaterialTheme.typography.titleSmall)
                    }
                    KidButton(
                        text = str(lang, "Done ✅", "हो गया ✅", "Done ✅"),
                        onClick = onExit,
                    )
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
        }

        ConfettiOverlay(trigger = confettiTick, enabled = !reducedMotion)
    }

    if (state.submitIssue && state.reward != null) {
        com.ultrahacker.englishadventure.ui.screens.games.SubmitRetryDialog(
            lang = lang,
            onRetry = viewModel::retrySubmit,
            onContinue = viewModel::continueWithoutReward,
        )
    }
}
