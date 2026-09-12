package com.ultrahacker.englishadventure.ui.screens.games

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.AttemptKinds
import com.ultrahacker.englishadventure.data.model.RewardResult
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.screens.common.AnimatedCounterText
import com.ultrahacker.englishadventure.ui.screens.common.ConfettiOverlay
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.encourageFor
import com.ultrahacker.englishadventure.ui.screens.common.praiseFor
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.stableShuffled
import com.ultrahacker.englishadventure.ui.screens.common.str
import com.ultrahacker.englishadventure.ui.screens.common.submitPlayAttempt
import com.ultrahacker.englishadventure.ui.theme.KidPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch

/** Grammar property targeted by one catcher round. */
enum class WordKind(val emoji: String, val en: String, val hi: String, val hinglish: String) {
    NOUN("📦", "the NOUN", "संज्ञा", "noun"),
    VERB("🏃", "the VERB", "क्रिया", "verb"),
    ADJECTIVE("🎨", "the ADJECTIVE", "विशेषण", "adjective"),
}

// Small curated word pools (explicitly allowed mini-lists).
private val KIND_WORDS: Map<WordKind, List<String>> = mapOf(
    WordKind.NOUN to listOf(
        "cat", "dog", "apple", "school", "ball", "book", "car", "tree",
        "milk", "sun", "house", "pencil",
    ),
    WordKind.VERB to listOf(
        "run", "jump", "eat", "sing", "swim", "read", "dance", "sleep",
        "catch", "write", "climb", "laugh",
    ),
    WordKind.ADJECTIVE to listOf(
        "happy", "sad", "brave", "big", "small", "fast", "slow",
        "angry", "polite", "tired", "sweet", "bright",
    ),
)

private const val GAME_ID = "game_word_catcher"
private const val TOTAL_ROUNDS = 10
private const val CHIPS_PER_ROUND = 8

/** One falling word chip; exactly one chip per round satisfies the target. */
data class CatcherChip(val id: Int, val word: String, val correct: Boolean)

data class WordCatcherUiState(
    val loading: Boolean = true,
    val roundIndex: Int = 0,
    val promptKind: WordKind = WordKind.NOUN,
    val chips: List<CatcherChip> = emptyList(),
    /** Chip the kid just tapped; null while the round is live. */
    val pickedChipId: Int? = null,
    val feedbackCorrect: Boolean? = null,
    val score: Int = 0,
    val totalRounds: Int = TOTAL_ROUNDS,
    val finished: Boolean = false,
    val submitting: Boolean = false,
    val reward: RewardResult? = null,
    /** True while a failed submission waits on the kid's retry choice. */
    val submitIssue: Boolean = false,
)

class WordCatcherViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(WordCatcherUiState())
    val state: StateFlow<WordCatcherUiState> = _state.asStateFlow()

    private var rounds: List<Pair<WordKind, List<CatcherChip>>> = emptyList()
    private var startedElapsedMs: Long = SystemClock.elapsedRealtime()

    init {
        runCatching { container.analyticsTracker.logGameStarted(GAME_ID) }
        rounds = buildRounds()
        val first = rounds.first()
        _state.value = _state.value.copy(
            loading = false,
            promptKind = first.first,
            chips = first.second,
        )
    }

    /** 10 rounds cycling noun/verb/adjective targets with fresh chip sets. */
    private fun buildRounds(): List<Pair<WordKind, List<CatcherChip>>> {
        val daySeed = com.ultrahacker.englishadventure.core.util.currentDayKey()
        val rnd = kotlin.random.Random(daySeed.hashCode() * 31 + (System.currentTimeMillis() % 97L).toInt())
        val kinds = WordKind.entries
        return (0 until TOTAL_ROUNDS).map { index ->
            val kind = kinds[index % kinds.size]
            val correctPool = KIND_WORDS.getValue(kind)
            val otherPool = KIND_WORDS.filterKeys { it != kind }.values.flatten()
            val correctWord = correctPool[rnd.nextInt(correctPool.size)]
            val distractors = otherPool.distinct().shuffled(rnd).take(CHIPS_PER_ROUND - 1)
            val chips = (distractors.map { CatcherChip(it.hashCode() * 31 + index, it, false) } +
                CatcherChip(correctWord.hashCode() * 31 + index + CHIPS_PER_ROUND, correctWord, true))
                .stableShuffled("$GAME_ID$daySeed$index")
            kind to chips
        }
    }

    fun onChipTapped(chipId: Int) {
        val s = _state.value
        if (s.feedbackCorrect != null || s.finished || s.submitting) return
        val chip = s.chips.firstOrNull { it.id == chipId } ?: return
        _state.value = s.copy(
            pickedChipId = chipId,
            feedbackCorrect = chip.correct,
            score = if (chip.correct) s.score + 1 else s.score,
        )
    }

    fun nextRound() {
        val s = _state.value
        val nextIndex = s.roundIndex + 1
        if (nextIndex < rounds.size) {
            val round = rounds[nextIndex]
            _state.value = s.copy(
                roundIndex = nextIndex,
                promptKind = round.first,
                chips = round.second,
                pickedChipId = null,
                feedbackCorrect = null,
            )
        } else {
            finishGame()
        }
    }

    private fun finishGame() {
        val total = _state.value.totalRounds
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

/** Tap-the-right-word arcade: chips rain down, kid taps the target grammar type. */
@Composable
fun WordCatcherGame(onExit: () -> Unit) {
    val container = appContainer()
    val viewModel: WordCatcherViewModel = screenViewModel { WordCatcherViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val reducedMotion = settings.reducedMotion

    var confettiTick by remember { mutableIntStateOf(0) }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = str(lang, "🎯 Word Catcher", "🎯 वर्ड कैचर", "🎯 Word Catcher") +
                    "  ${state.roundIndex + 1}/${state.totalRounds}",
                backContentDesc = str(lang, "Exit game", "गेम छोड़ो", "Game chhodo"),
                onBack = onExit,
            )

            Surface(
                color = KidPalette.SkyBlue.copy(alpha = 0.22f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(text = state.promptKind.emoji, fontSize = 28.sp)
                    Text(
                        text = str(
                            lang,
                            "Tap ${state.promptKind.en}!",
                            "${state.promptKind.hi} पर टैप करो!",
                            "${state.promptKind.hinglish} pe tap karo!",
                        ),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            Text(
                text = "🎯 " + str(lang, "Score", "स्कोर", "Score") + ": ${state.score}/${state.totalRounds}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
            )

            // Falling-chip play field.
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
            ) {
                val fieldHeight: Dp = maxHeight
                val fieldWidth: Dp = maxWidth
                val locked = state.feedbackCorrect != null
                val fallAnims = remember(state.roundIndex) {
                    state.chips.map { Animatable(-0.18f - (it.id % 8) * 0.07f) }
                }

                LaunchedEffect(state.roundIndex, state.feedbackCorrect, reducedMotion) {
                    if (locked || state.chips.isEmpty()) return@LaunchedEffect
                    if (reducedMotion) {
                        // Static accessible layout: zigzag grid rows.
                        fallAnims.forEachIndexed { i, anim ->
                            anim.snapTo(0.05f + i * 0.115f)
                        }
                    } else {
                        while (isActive) {
                            val jobs = fallAnims.mapIndexed { i, anim ->
                                launch {
                                    anim.snapTo(-0.18f - i * 0.07f)
                                    anim.animateTo(
                                        targetValue = 1.15f,
                                        animationSpec = tween(
                                            durationMillis = FALL_MS_BASE_MS + i * 300,
                                            easing = LinearEasing,
                                        ),
                                    )
                                }
                            }
                            jobs.joinAll()
                        }
                    }
                }

                state.chips.forEachIndexed { index, chip ->
                    val fraction = fallAnims.getOrNull(index)?.value ?: -0.2f
                    val xOffset = if (index % 2 == 0) fieldWidth * 0.14f else fieldWidth * 0.52f
                    FallingChip(
                        word = chip.word,
                        modifier = Modifier.offset(
                            x = xOffset,
                            y = fieldHeight * fraction.coerceIn(-0.25f, 1.05f),
                        ),
                        verdict = when (state.pickedChipId) {
                            chip.id -> state.feedbackCorrect
                            else -> null
                        },
                        reducedMotion = reducedMotion,
                        enabled = !locked,
                        onClick = {
                            viewModel.onChipTapped(chip.id)
                            if (chip.correct && !reducedMotion) confettiTick++
                        },
                    )
                }
            }

            // Gentle feedback bar.
            when (val feedback = state.feedbackCorrect) {
                null -> Spacer(modifier = Modifier.height(84.dp))
                else -> {
                    val correctChip = state.chips.firstOrNull { it.correct }
                    Surface(
                        color = if (feedback) {
                            KidPalette.CorrectGreen.copy(alpha = 0.16f)
                        } else {
                            KidPalette.WrongRed.copy(alpha = 0.12f)
                        },
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = if (feedback) {
                                    praiseFor(state.score, lang)
                                } else {
                                    encourageFor(state.roundIndex, lang)
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f),
                            )
                            if (!feedback && correctChip != null) {
                                Text(
                                    text = "\"${correctChip.word}\"",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = KidPalette.CorrectGreen,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                            KidButton(
                                text = if (state.roundIndex + 1 < state.totalRounds) {
                                    str(lang, "Next ➡️", "आगे ➡️", "Next ➡️")
                                } else {
                                    str(lang, "Finish 🏁", "खत्म करो 🏁", "Finish 🏁")
                                },
                                onClick = viewModel::nextRound,
                            )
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
                scoreLine = str(lang, "You caught", "तुमने पकड़े", "Tune pakde") + " ${state.score}/${state.totalRounds}",
                reward = state.reward,
                animate = !reducedMotion,
                onDone = onExit,
            )
        }

        if (state.submitting && !state.finished) {
            LoadingBox(
                modifier = Modifier.align(Alignment.Center),
                label = str(lang, "Counting your stars…", "तारे गिने जा रहे हैं…", "Stars gine ja rahe hain…"),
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

private const val FALL_MS_BASE_MS = 5200

/** One falling word chip with tap verdict styling (green pop / red shake). */
@Composable
private fun FallingChip(
    word: String,
    modifier: Modifier,
    verdict: Boolean?,
    reducedMotion: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shakeX = remember { Animatable(0f) }
    LaunchedEffect(verdict) {
        if (verdict == false && !reducedMotion) {
            listOf(-14f, 12f, -9f, 5f, 0f).forEach { offsetValue ->
                shakeX.animateTo(offsetValue, tween(durationMillis = 55))
            }
        } else {
            shakeX.snapTo(0f)
        }
    }
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        color = when (verdict) {
            true -> KidPalette.CorrectGreen
            false -> KidPalette.WrongRed.copy(alpha = 0.85f)
            null -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.92f)
        },
        border = BorderStroke(2.dp, KidPalette.StarGold),
        modifier = modifier.graphicsLayer { translationX = shakeX.value },
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp),
        ) {
            Text(
                text = word,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = if (verdict == true) Color.White else Color.Unspecified,
            )
        }
    }
}

/** Shared victory/reward card used by all three games. */
@Composable
internal fun ResultOverlay(
    lang: Lang,
    title: String,
    scoreLine: String,
    reward: RewardResult?,
    animate: Boolean,
    onDone: () -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.45f)),
        contentAlignment = Alignment.Center,
    ) {
        Surface(shape = RoundedCornerShape(24.dp), modifier = Modifier.padding(24.dp)) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(text = title, style = MaterialTheme.typography.headlineSmall, textAlign = TextAlign.Center)
                Text(text = scoreLine, style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = "⚡", fontSize = 20.sp)
                        AnimatedCounterText(target = reward?.xpAwarded ?: 0, animate = animate)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = "⭐", fontSize = 20.sp)
                        AnimatedCounterText(target = reward?.starsAwarded ?: 0, animate = animate)
                    }
                }
                if ((reward?.starsAwarded ?: 0) == 0) {
                    Text(
                        text = str(
                            lang,
                            "Play again tomorrow for bonus stars! 🌙",
                            "कल फिर खेलोगे तो बोनस सितारे मिलेंगे! 🌙",
                            "Kal phir kheloge to bonus stars milenge! 🌙",
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                    )
                }
                KidButton(
                    text = str(lang, "Done ✅", "हो गया ✅", "Done ✅"),
                    onClick = onDone,
                )
            }
        }
    }
}

/** Shared retry dialog shown when a game's reward submission fails. */
@Composable
internal fun SubmitRetryDialog(
    lang: Lang,
    onRetry: () -> Unit,
    onContinue: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        title = { Text(str(lang, "Rewards didn't sync 😕", "रिवॉर्ड सिंक नहीं हुए 😕", "Reward sync nahi hue 😕")) },
        text = {
            Text(
                str(
                    lang,
                    "Your score is safe! Retry saving your rewards?",
                    "तुम्हारा स्कोर सुरक्षित है! रिवॉर्ड सेव करने की फिर कोशिश?",
                    "Score safe hai! Reward save karne ki phir try karein?",
                ),
            )
        },
        confirmButton = {
            KidButton(text = str(lang, "Retry 🔄", "फिर कोशिश 🔄", "Retry 🔄"), onClick = onRetry)
        },
        dismissButton = {
            GhostKidButton(
                text = str(lang, "Continue anyway", "फिर भी आगे बढ़ो", "Phir bhi aage badho"),
                onClick = onContinue,
            )
        },
    )
}
