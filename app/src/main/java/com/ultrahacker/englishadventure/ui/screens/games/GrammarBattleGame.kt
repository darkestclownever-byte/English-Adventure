package com.ultrahacker.englishadventure.ui.screens.games

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.AttemptKinds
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val GAME_ID = "game_grammar_battle"
private const val BATTLE_SIZE = 8
private const val QUESTION_MS = 15_000L
private const val BOSS_MAX_HP = 100
private const val HIT_DAMAGE = 12

/** One battle round: an easy MCQ pulled from the bundled curriculum. */
data class BattleRound(val question: QuestionSpec, val options: List<String>)

data class GrammarBattleUiState(
    val loading: Boolean = true,
    val fatalError: Boolean = false,
    val rounds: List<BattleRound> = emptyList(),
    val index: Int = 0,
    val bossHp: Int = BOSS_MAX_HP,
    val pickedOption: String? = null,
    /** null = awaiting answer / timer running; true/false = verdict showing. */
    val feedbackCorrect: Boolean? = null,
    val timeUp: Boolean = false,
    val score: Int = 0,
    val finished: Boolean = false,
    val victory: Boolean = false,
    val submitting: Boolean = false,
    val reward: RewardResult? = null,
    val submitIssue: Boolean = false,
)

class GrammarBattleViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(GrammarBattleUiState())
    val state: StateFlow<GrammarBattleUiState> = _state.asStateFlow()

    private var startedElapsedMs: Long = SystemClock.elapsedRealtime()
    private var answeredCount: Int = 0

    init {
        startBattle()
    }

    /** Day-seeded so every kid on the same day sees the same boss fight. */
    fun startBattle() {
        _state.value = GrammarBattleUiState()
        startedElapsedMs = SystemClock.elapsedRealtime()
        answeredCount = 0
        runCatching { container.analyticsTracker.logGameStarted(GAME_ID) }
        viewModelScope.launch {
            val rounds = try {
                withContext(Dispatchers.Default) { pickRounds() }
            } catch (_: Throwable) {
                emptyList()
            }
            _state.value = if (rounds.isEmpty()) {
                _state.value.copy(loading = false, fatalError = true)
            } else {
                _state.value.copy(loading = false, rounds = rounds)
            }
        }
    }

    private fun pickRounds(): List<BattleRound> {
        val pool = container.contentRepository.allQuestionsById().values
            .map { it.second }
            .filter {
                it.type == QuestionTypes.MCQ && it.difficulty <= 2 &&
                    it.options.size >= 3 && it.answer.isNotBlank()
            }
            .distinctBy { it.id }
        if (pool.isEmpty()) return emptyList()
        val daySeed = com.ultrahacker.englishadventure.core.util.currentDayKey()
        val rnd = kotlin.random.Random(daySeed.hashCode())
        return pool.shuffled(rnd).take(BATTLE_SIZE).map { q ->
            BattleRound(question = q, options = q.options.filter { it.isNotBlank() }.stableShuffled(q.id))
        }
    }

    fun currentRound(): BattleRound? = _state.value.rounds.getOrNull(_state.value.index)

    fun onAnswer(option: String) {
        val s = _state.value
        if (s.feedbackCorrect != null || s.finished || s.submitting) return
        val round = s.rounds.getOrNull(s.index) ?: return
        val correct = normAnswer(option) == normAnswer(round.question.answer)
        answeredCount++
        _state.value = s.copy(
            pickedOption = option,
            feedbackCorrect = correct,
            timeUp = false,
            score = if (correct) s.score + 1 else s.score,
            bossHp = if (correct) (s.bossHp - HIT_DAMAGE).coerceAtLeast(0) else s.bossHp,
        )
    }

    fun onTimeUp() {
        val s = _state.value
        if (s.feedbackCorrect != null || s.finished || s.submitting || s.loading) return
        answeredCount++
        _state.value = s.copy(feedbackCorrect = false, timeUp = true)
    }

    fun next() {
        val s = _state.value
        val nextIndex = s.index + 1
        if (nextIndex < s.rounds.size) {
            _state.value = s.copy(
                index = nextIndex,
                pickedOption = null,
                feedbackCorrect = null,
                timeUp = false,
            )
        } else {
            finishBattle()
        }
    }

    private fun finishBattle() {
        val total = _state.value.rounds.size
        if (total <= 0) return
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
                victory = scorePct >= VICTORY_PCT,
                reward = reward,
                submitIssue = !reward.accepted,
            )
        }
    }

    fun retrySubmit() {
        _state.value = _state.value.copy(reward = null, submitIssue = false)
        finishBattle()
    }

    fun continueWithoutReward() {
        _state.value = _state.value.copy(submitIssue = false)
    }

    private companion object {
        const val VICTORY_PCT = 50
    }
}

/** Boss-style timed MCQ battle with HP bar, hero attacks and friendly defeat copy. */
@Composable
fun GrammarBattleGame(onExit: () -> Unit) {
    val container = appContainer()
    val viewModel: GrammarBattleViewModel = screenViewModel { GrammarBattleViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val reducedMotion = settings.reducedMotion

    var confettiTick by remember { mutableIntStateOf(0) }
    val round = viewModel.currentRound()

    // Per-question countdown; drives both the TimerBar and time-up handling.
    // Keyed ONLY on the question index so the bar freezes (not resets) while
    // verdict feedback is on screen.
    val timerFraction = remember(state.index) { Animatable(1f) }
    LaunchedEffect(state.index, state.feedbackCorrect, state.loading) {
        if (state.loading || state.finished) return@LaunchedEffect
        if (state.feedbackCorrect != null) return@LaunchedEffect // frozen mid-value
        timerFraction.snapTo(1f)
        timerFraction.animateTo(0f, tween(durationMillis = QUESTION_MS.toInt(), easing = LinearEasing))
        viewModel.onTimeUp()
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            KidTopBar(
                title = str(lang, "⚔️ Grammar Battle", "⚔️ ग्रामर बैटल", "⚔️ Grammar Battle") +
                    "  ${state.index + 1}/${state.rounds.size}",
                backContentDesc = str(lang, "Exit game", "गेम छोड़ो", "Game chhodo"),
                onBack = onExit,
            )

            when {
                state.loading -> LoadingBox(label = str(lang, "Summoning the boss…", "बॉस आ रहा है…", "Boss aa raha hai…"))
                state.fatalError -> FatalBattle(lang = lang, onExit = onExit)
                round != null -> {
                    BossRow(bossHp = state.bossHp, lang = lang)

                    // Countdown bar (functional timing element; kept for reduced motion too).
                    TimerBar(fractionProvider = { timerFraction.value })

                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(text = "🤔", fontSize = 24.sp)
                            Text(
                                text = round.question.prompt.get(lang),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    round.options.forEach { option ->
                        val verdict = when (state.pickedOption) {
                            option -> state.feedbackCorrect
                            else -> null
                        }
                        Surface(
                            onClick = { if (state.feedbackCorrect == null) viewModel.onAnswer(option) },
                            enabled = state.feedbackCorrect == null,
                            shape = RoundedCornerShape(18.dp),
                            color = when {
                                verdict == true -> KidPalette.CorrectGreen
                                verdict == false -> KidPalette.WrongRed.copy(alpha = 0.85f)
                                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
                            },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                        ) {
                            Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                                Text(
                                    text = option,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (verdict == true) Color.White else Color.Unspecified,
                                )
                            }
                        }
                    }

                    when (val feedback = state.feedbackCorrect) {
                        null -> {}
                        else -> {
                            Surface(
                                color = if (feedback) KidPalette.CorrectGreen.copy(alpha = 0.16f) else KidPalette.WrongRed.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text(
                                        text = when {
                                            feedback -> praiseFor(state.score, lang)
                                            state.timeUp -> str(
                                                lang,
                                                "Time up! ⏰ No worries -",
                                                "समय समाप्त! ⏰ कोई बात नहीं -",
                                                "Time up! ⏰ Koi baat nahi -",
                                            ) + " " + encourageFor(state.index, lang)
                                            else -> encourageFor(state.index, lang)
                                        },
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    if (!feedback) {
                                        if (round.question.explanation.get(lang).isNotBlank()) {
                                            Text(text = "💬 " + round.question.explanation.get(lang), style = MaterialTheme.typography.bodyMedium)
                                        }
                                        Text(
                                            text = "✅ " + str(lang, "Correct:", "सही:", "Sahi:") + " ${round.question.answer}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    KidButton(
                                        text = if (state.index + 1 < state.rounds.size) {
                                            str(lang, "Next ➡️", "आगे ➡️", "Next ➡️")
                                        } else {
                                            str(lang, "Finish 🏁", "खत्म करो 🏁", "Finish 🏁")
                                        },
                                        onClick = {
                                            if (feedback && !reducedMotion) confettiTick++
                                            viewModel.next()
                                        },
                                        containerColor = if (feedback) KidPalette.CorrectGreen else MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                }
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }

        ConfettiOverlay(trigger = confettiTick, enabled = !reducedMotion)

        if (state.finished && !state.submitIssue) {
            if (state.victory) {
                ResultOverlay(
                    lang = lang,
                    title = str(lang, "🏆 Victory! Boss defeated!", "🏆 जीत! बॉस हरा दिया!", "🏆 Victory! Boss haar gaya!"),
                    scoreLine = "${state.score}/${state.rounds.size} " + str(lang, "correct answers", "सही जवाब", "sahi jawab"),
                    reward = state.reward,
                    animate = !reducedMotion,
                    onDone = onExit,
                )
            } else {
                DefeatOverlay(
                    lang = lang,
                    scoreLine = "${state.score}/${state.rounds.size}",
                    onRetry = viewModel::startBattle,
                    onExit = onExit,
                )
            }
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

@Composable
private fun BossRow(bossHp: Int, lang: Lang) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text = "😈", fontSize = 40.sp)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                    text = str(lang, "Grammar Goblin", "ग्रामर गॉब्लिन", "Grammar Goblin"),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
                Text(text = "$bossHp/$BOSS_MAX_HP HP", style = MaterialTheme.typography.labelMedium)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(Color.LightGray.copy(alpha = 0.4f), RoundedCornerShape(7.dp)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = bossHp.toFloat() / BOSS_MAX_HP)
                        .height(14.dp)
                        .background(hpColor(bossHp), RoundedCornerShape(7.dp)),
                )
            }
        }
        Text(text = "🦸", fontSize = 34.sp)
    }
}

private fun hpColor(hp: Int): Color = when {
    hp >= 60 -> KidPalette.CorrectGreen
    hp >= 30 -> KidPalette.SunnyYellow
    else -> KidPalette.WrongRed
}

@Composable
private fun TimerBar(fractionProvider: () -> Float) {
    val fraction = fractionProvider().coerceIn(0f, 1f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(12.dp)
            .background(KidPalette.SkyBlue.copy(alpha = 0.25f), RoundedCornerShape(6.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(12.dp)
                .background(if (fraction > 0.35f) KidPalette.CorrectGreen else KidPalette.CoralOrange, RoundedCornerShape(6.dp)),
        )
    }
}

@Composable
private fun FatalBattle(lang: Lang, onExit: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 40.dp),
    ) {
        Text(text = "🛡️", fontSize = 56.sp)
        Text(
            text = str(
                lang,
                "The boss didn't show up today!",
                "बॉस आज नहीं आया!",
                "Boss aaj nahi aaya!",
            ),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        GhostKidButton(text = str(lang, "Go back", "वापस जाओ", "Wapas jao"), onClick = onExit)
    }
}

/** Encouraging (never shaming) defeat overlay with instant retry. */
@Composable
private fun DefeatOverlay(
    lang: Lang,
    scoreLine: String,
    onRetry: () -> Unit,
    onExit: () -> Unit,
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
                Text(text = "💪", fontSize = 44.sp)
                Text(
                    text = str(
                        lang,
                        "So close! Practice makes perfect",
                        "बहुत करीब! अभ्यास से ही परफेक्ट बनते हैं",
                        "Bahut kareeb the! Practice se hi perfect bante hain",
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                )
                Text(text = scoreLine, style = MaterialTheme.typography.titleMedium)
                Text(
                    text = str(
                        lang,
                        "The boss got lucky this time. Ready for round two? 🌟",
                        "इस बार बॉस भाग्यशाली था। दूसरे राउंड के लिए तैयार? 🌟",
                        "Is baar boss lucky tha. Doosre round ke liye ready? 🌟",
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
                KidButton(
                    text = str(lang, "Retry 💪", "फिर से 💪", "Phir se 💪"),
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth(),
                )
                GhostKidButton(
                    text = str(lang, "Back to games", "गेम्स पर वापस", "Games par wapas"),
                    onClick = onExit,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}
