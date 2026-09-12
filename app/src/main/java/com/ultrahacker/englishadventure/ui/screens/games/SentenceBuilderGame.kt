package com.ultrahacker.englishadventure.ui.screens.games

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.AttemptKinds
import com.ultrahacker.englishadventure.data.model.RewardResult
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.screens.common.ConfettiOverlay
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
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
import kotlinx.coroutines.launch

private const val GAME_ID = "game_sentence_builder"
private const val TOTAL_ROUNDS = 6

// Curated kid sentence pool (explicitly allowed in-file pool).
private val SENTENCE_POOL: List<List<String>> = listOf(
    listOf("The", "cat", "drinks", "milk"),
    listOf("I", "love", "my", "school"),
    listOf("The", "sun", "is", "bright"),
    listOf("We", "play", "cricket", "daily"),
    listOf("She", "reads", "a", "book"),
    listOf("Birds", "fly", "in", "the", "sky"),
    listOf("My", "mother", "cooks", "food"),
    listOf("The", "dog", "is", "loyal"),
    listOf("Ravi", "goes", "to", "school"),
    listOf("The", "flowers", "smell", "sweet"),
    listOf("He", "writes", "neatly"),
    listOf("Milk", "is", "good", "for", "health"),
)

data class SentenceRound(
    val index: Int,
    val answerWords: List<String>,
    val bank: List<String>,
)

data class SentenceBuilderUiState(
    val roundIndex: Int = 0,
    val totalRounds: Int = TOTAL_ROUNDS,
    val placedWordIndexes: List<Int> = emptyList(),
    val feedbackCorrect: Boolean? = null,
    val score: Int = 0,
    val finished: Boolean = false,
    val submitting: Boolean = false,
    val reward: RewardResult? = null,
    val submitIssue: Boolean = false,
)

class SentenceBuilderViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(SentenceBuilderUiState())
    val state: StateFlow<SentenceBuilderUiState> = _state.asStateFlow()

    private var rounds: List<SentenceRound> = emptyList()
    private var startedElapsedMs: Long = SystemClock.elapsedRealtime()
    private var answeredCount: Int = 0

    init {
        runCatching { container.analyticsTracker.logGameStarted(GAME_ID) }
        rounds = buildRounds()
    }

    private fun buildRounds(): List<SentenceRound> {
        val sessionRnd = kotlin.random.Random(System.nanoTime())
        val picked = SENTENCE_POOL.shuffled(sessionRnd).take(TOTAL_ROUNDS)
        return picked.mapIndexed { index, words ->
            SentenceRound(
                index = index,
                answerWords = words,
                bank = words.stableShuffled("$GAME_ID${System.currentTimeMillis()}$index"),
            )
        }
    }

    fun currentRound(): SentenceRound? = rounds.getOrNull(_state.value.roundIndex)

    fun placeWord(bankIndex: Int) {
        val s = _state.value
        if (s.feedbackCorrect != null || s.finished || bankIndex in s.placedWordIndexes) return
        _state.value = s.copy(placedWordIndexes = s.placedWordIndexes + bankIndex)
    }

    fun undoLast() {
        val s = _state.value
        if (s.feedbackCorrect != null || s.placedWordIndexes.isEmpty()) return
        _state.value = s.copy(placedWordIndexes = s.placedWordIndexes.dropLast(1))
    }

    fun checkAnswer(lang: Lang) {
        val s = _state.value
        val round = rounds.getOrNull(s.roundIndex) ?: return
        if (s.feedbackCorrect != null || s.finished) return
        val attemptText = s.placedWordIndexes.mapNotNull { round.bank.getOrNull(it) }.joinToString(" ")
        val correct = normAnswer(attemptText) == normAnswer(round.answerWords.joinToString(" "))
        answeredCount++
        _state.value = s.copy(
            feedbackCorrect = correct,
            score = if (correct) s.score + 1 else s.score,
        )
        // remember rotation index for copy rendering
        lastAnswerIndex = answeredCount
    }

    fun nextRound() {
        val s = _state.value
        val nextIndex = s.roundIndex + 1
        if (nextIndex < rounds.size) {
            _state.value = s.copy(
                roundIndex = nextIndex,
                placedWordIndexes = emptyList(),
                feedbackCorrect = null,
            )
        } else {
            finishGame()
        }
    }

    private var lastAnswerIndex: Int = 0

    fun praiseIndex(): Int = lastAnswerIndex

    private fun finishGame() {
        val total = rounds.size
        val scorePct = _state.value.score * 100 / total
        viewModelScope.launch {
            _state.value = _state.value.copy(submitting = true)
            runCatching { container.analyticsTracker.logGameCompleted(GAME_ID, scorePct) }
            val reward = submitPlayAttempt(
                container = container,
                itemId = GAME_ID,
                kind = AttemptKinds.GAME,
                scorePct = scorePct,
                correct = _state.value.score,
                total = total,
                startedElapsedMs = startedElapsedMs,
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
        finishGame()
    }

    fun continueWithoutReward() {
        _state.value = _state.value.copy(submitIssue = false)
    }
}

/** Timer-free tap-to-place sentence building (mirrors QuizScreen REARRANGE UX). */
@Composable
fun SentenceBuilderGame(onExit: () -> Unit) {
    val container = appContainer()
    val viewModel: SentenceBuilderViewModel = screenViewModel { SentenceBuilderViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val reducedMotion = settings.reducedMotion
    val round = viewModel.currentRound()

    var confettiTick by remember { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize().padding(horizontal = 18.dp)) {
            KidTopBar(
                title = str(lang, "🧩 Sentence Builder", "🧩 सेंटेंस बिल्डर", "🧩 Sentence Builder") +
                    "  ${state.roundIndex + 1}/${state.totalRounds}",
                backContentDesc = str(lang, "Exit game", "गेम छोड़ो", "Game chhodo"),
                onBack = onExit,
            )
            Text(
                text = str(
                    lang,
                    "Tap the words in the right order 👇",
                    "शब्दों को सही क्रम में टैप करो 👇",
                    "Words ko sahi order mein tap karo 👇",
                ),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(bottom = 10.dp),
            )

            if (round != null) {
                // Answer slots line.
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Box(modifier = Modifier.padding(14.dp), contentAlignment = Alignment.CenterStart) {
                        val placedText = state.placedWordIndexes.mapNotNull { round.bank.getOrNull(it) }
                        Text(
                            text = if (placedText.isEmpty()) "_ _ _ _" else placedText.joinToString(" "),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                // Word bank chips.
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(vertical = 12.dp)) {
                    BankChipsFlow(
                        bank = round.bank,
                        placedIndexes = state.placedWordIndexes,
                        locked = state.feedbackCorrect != null,
                        onPlace = { bankIndex ->
                            viewModel.placeWord(bankIndex)
                        },
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                    GhostKidButtonLocal(
                        text = "↩️ " + str(lang, "Undo", "वापस", "Undo"),
                        enabled = state.feedbackCorrect == null && state.placedWordIndexes.isNotEmpty(),
                        onClick = viewModel::undoLast,
                    )
                    KidButton(
                        text = str(lang, "Check ✓", "जाँचो ✓", "Check karo ✓"),
                        enabled = state.feedbackCorrect == null &&
                            state.placedWordIndexes.size == round.bank.size,
                        onClick = {
                            viewModel.checkAnswer(lang)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Feedback area.
                when (val feedback = state.feedbackCorrect) {
                    null -> {}
                    else -> {
                        Surface(
                            color = if (feedback) KidPalette.CorrectGreen.copy(alpha = 0.16f) else KidPalette.WrongRed.copy(alpha = 0.12f),
                            shape = RoundedCornerShape(20.dp),
                            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        ) {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    text = if (feedback) praiseFor(state.score, lang) else encourageFor(state.roundIndex, lang),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = "✅ " + round.answerWords.joinToString(" "),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                KidButton(
                                    text = if (state.roundIndex + 1 < state.totalRounds) {
                                        str(lang, "Next ➡️", "आगे ➡️", "Next ➡️")
                                    } else {
                                        str(lang, "Finish 🏁", "खत्म करो 🏁", "Finish 🏁")
                                    },
                                    onClick = {
                                        if (feedback && !reducedMotion) confettiTick++
                                        viewModel.nextRound()
                                    },
                                    containerColor = if (feedback) KidPalette.CorrectGreen else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }

        ConfettiOverlay(trigger = confettiTick, enabled = !reducedMotion)

        if (state.finished && !state.submitIssue) {
            ResultOverlay(
                lang = lang,
                title = str(lang, "🎉 Game Complete!", "🎉 गेम खत्म!", "🎉 Game complete!"),
                scoreLine = str(lang, "Sentences built", "वाक्य बनाए", "Sentences banae") + ": ${state.score}/${state.totalRounds}",
                reward = state.reward,
                animate = !reducedMotion,
                onDone = onExit,
            )
        }
    }

    if (state.submitIssue && state.reward != null) {
        SubmitRetryDialog(
            lang = lang,
            onRetry = viewModel::retrySubmit,
            onContinue = viewModel::continueWithoutReward,
        )
    }
}

/** Wraps word-bank chips into simple rows of three. */
@Composable
private fun BankChipsFlow(
    bank: List<String>,
    placedIndexes: List<Int>,
    locked: Boolean,
    onPlace: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        bank.forEachIndexed { start, _ ->
            if (start % 3 == 0) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    bank.drop(start).take(3).forEachIndexed { subIdx, word ->
                        val bankIndex = start + subIdx
                        val used = bankIndex in placedIndexes
                        Surface(
                            onClick = { if (!locked && !used) onPlace(bankIndex) },
                            enabled = !locked && !used,
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                Text(text = word, style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GhostKidButtonLocal(text: String, enabled: Boolean, onClick: () -> Unit) {
    com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton(
        text = text,
        onClick = onClick,
        enabled = enabled,
    )
}


