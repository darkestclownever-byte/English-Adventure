package com.ultrahacker.englishadventure.ui.screens.quiz

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.PairSpec
import com.ultrahacker.englishadventure.data.model.QuestionSpec
import com.ultrahacker.englishadventure.data.model.QuestionTypes
import com.ultrahacker.englishadventure.data.model.RewardResult
import com.ultrahacker.englishadventure.ui.screens.common.ConfettiOverlay
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.normAnswer
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.stableShuffled
import com.ultrahacker.englishadventure.ui.screens.common.str
import kotlinx.serialization.json.Json

/** Keys used to hand the outcome to the Result destination. */
const val KEY_REWARD_RESULT = "reward_result"
const val KEY_SCORE_PCT = "score_pct"

/**
 * The question engine. One question at a time, forgiving + fun: no lives,
 * mistakes become revision material, hints cost stars, confetti on wins.
 */
@Composable
fun QuizScreen(
    sessionId: String,
    onFinish: (rewardJson: String?, scorePct: Int) -> Unit,
    onExit: () -> Unit,
) {
    val container = appContainer()
    val viewModel: QuizViewModel = screenViewModel { QuizViewModel(container, sessionId) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val reducedMotion = settings.reducedMotion

    // TTS for LISTENING prompts; released with the screen.
    val tts = remember { container.newTextToSpeechManager() }
    DisposableEffect(Unit) {
        onDispose { tts.shutdown() }
    }

    // Local celebration triggers.
    var confettiTick by remember { mutableIntStateOf(0) }

    // ---- hand the outcome to the host for the Result destination -----------
    val reward = state.reward
    val readyToDeliver = reward != null && !state.submitIssue && !state.submitting
    LaunchedEffect(readyToDeliver, reward) {
        if (readyToDeliver && reward != null) {
            val scorePct = if (state.questions.isEmpty()) 0 else state.correctCount * 100 / state.questions.size
            val rewardJson = try {
                Json.encodeToString(RewardResult.serializer(), reward)
            } catch (_: Throwable) {
                null // Result screen falls back to recomputing from progress
            }
            onFinish(rewardJson, scorePct)
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = str(lang, "Question", "सवाल", "Sawaal") +
                    " ${state.index + 1}/${state.questions.size}",
                backContentDesc = str(lang, "Exit practice", "अभ्यास छोड़ो", "Practice chhodo"),
                onBack = onExit,
            ) {
                IconButton(onClick = { viewModel.toggleHintSheet(true) }, modifier = Modifier.size(48.dp)) {
                    Text(
                        text = "💡",
                        fontSize = 24.sp,
                        modifier = Modifier.semantics {
                            contentDescription = str(lang, "Hint", "संकेत", "Hint")
                        },
                    )
                }
            }

            when {
                state.loading -> LoadingBox(label = str(lang, "Loading questions…", "सवाल लोड हो रहे हैं…", "Sawaal load ho rahe hain…"))
                state.fatalError -> QuizFatalError(lang, onExit)
                else -> QuestionArea(
                    state = state,
                    lang = lang,
                    reducedMotion = reducedMotion,
                    ttsEnabled = settings.ttsEnabled,
                    speak = { text -> tts.speak(text) },
                    onSubmit = { question, provided ->
                        val correct = evaluate(question, provided)
                        viewModel.submitAnswer(question, correct, provided.orEmpty(), lang)
                        if (correct && !reducedMotion) confettiTick++
                    },
                    onNext = viewModel::next,
                )
            }
        }

        // Celebration overlay above everything.
        ConfettiOverlay(trigger = confettiTick, enabled = !reducedMotion)
    }

    // ---- hint bottom sheet --------------------------------------------------
    if (state.hintSheetOpen) {
        HintSheet(
            state = state,
            lang = lang,
            onDismiss = { viewModel.toggleHintSheet(false) },
            onReveal = viewModel::revealHint,
        )
    }

    // ---- submission retry dialog ---------------------------------------------
    if (state.submitIssue && reward != null) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text(str(lang, "Rewards didn't sync 😕", "रिवॉर्ड सिंक नहीं हुए 😕", "Reward sync nahi hue 😕")) },
            text = {
                Text(
                    str(
                        lang,
                        "Your score is safe! Retry saving your rewards?",
                        "तुम्हारा स्कोर सुरक्षित है! रिवॉर्ड सेव करने के लिए फिर कोशिश करें?",
                        "Score safe hai! Reward save karne ke liye phir try karein?",
                    ),
                )
            },
            confirmButton = {
                KidButton(text = str(lang, "Retry 🔄", "फिर कोशिश 🔄", "Retry 🔄"), onClick = viewModel::retrySubmit)
            },
            dismissButton = {
                GhostKidButton(text = str(lang, "Continue anyway", "फिर भी आगे बढ़ो", "Phir bhi aage badho"), onClick = viewModel::continueWithoutReward)
            },
        )
    }
}

// ---------------------------------------------------------------------------
// Evaluation
// ---------------------------------------------------------------------------

private fun evaluate(question: QuestionSpec, provided: String?): Boolean =
    normAnswer(provided ?: "") == normAnswer(question.answer)

// ---------------------------------------------------------------------------
// Fatal error
// ---------------------------------------------------------------------------

@Composable
private fun QuizFatalError(lang: Lang, onExit: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(text = "🤔", fontSize = 60.sp)
            Text(
                text = str(
                    lang,
                    "This practice round is missing!",
                    "यह अभ्यास गायब है!",
                    "Ye practice gayab hai!",
                ),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            GhostKidButton(text = str(lang, "Go back", "वापस जाओ", "Wapas jao"), onClick = onExit)
        }
    }
}

// ---------------------------------------------------------------------------
// Question rendering
// ---------------------------------------------------------------------------

@Composable
private fun QuestionArea(
    state: QuizUiState,
    lang: Lang,
    reducedMotion: Boolean,
    ttsEnabled: Boolean,
    speak: (String) -> Unit,
    onSubmit: (QuestionSpec, String?) -> Unit,
    onNext: () -> Unit,
) {
    val question = state.questions.getOrNull(state.index) ?: return
    val locked = state.feedbackCorrect != null

    // Wrong-answer shake + correct flash animations.
    val shakeX = remember { Animatable(0f) }
    val flashAlpha = remember { Animatable(0f) }
    LaunchedEffect(state.feedbackCorrect) {
        when (state.feedbackCorrect) {
            false -> {
                flashAlpha.snapTo(0f)
                if (!reducedMotion) {
                    listOf(-16f, 14f, -10f, 7f, -4f, 0f).forEach { offset ->
                        shakeX.animateTo(offset, tween(durationMillis = 55))
                    }
                } else {
                    shakeX.snapTo(0f)
                }
            }
            true -> {
                shakeX.snapTo(0f)
                if (!reducedMotion) {
                    flashAlpha.snapTo(0.28f)
                    flashAlpha.animateTo(0f, tween(durationMillis = 520))
                } else {
                    flashAlpha.snapTo(0f)
                }
            }
            null -> {
                shakeX.snapTo(0f)
                flashAlpha.snapTo(0f)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp)
            .graphicsLayer { translationX = shakeX.value },
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        ProgressDots(total = state.questions.size, current = state.index)

        PromptCard(question = question, lang = lang, ttsEnabled = ttsEnabled, speak = speak)

        when (question.type) {
            QuestionTypes.TRUE_FALSE -> TrueFalseBody(
                locked = locked,
                lang = lang,
                onAnswer = { value -> onSubmit(question, value) },
            )

            QuestionTypes.FILL_BLANK, QuestionTypes.SPELLING -> TextAnswerBody(
                keySeed = question.id,
                locked = locked,
                lang = lang,
                onSubmit = { value -> onSubmit(question, value) },
            )

            QuestionTypes.REARRANGE -> RearrangeBody(
                question = question,
                locked = locked,
                lang = lang,
                onSubmit = { placedWords -> onSubmit(question, placedWords.joinToString(" ")) },
            )

            QuestionTypes.MATCHING -> MatchingBody(
                question = question,
                locked = locked,
                lang = lang,
                onSubmit = { links, lefts, rights ->
                    val provided = links.sortedBy { it.left }.joinToString(",") { "${lefts[it.left]}=${rights[it.right]}" }
                    // Order-insensitive set check by LABEL: link.left/right are
                    // indices into the SHUFFLED display lists, so they must be
                    // resolved to labels before comparing with question.pairs
                    // (whose order is the original content order).
                    val structurallyCorrect = question.pairs.size == links.size &&
                        links.all { link ->
                            val leftLabel = lefts.getOrNull(link.left).orEmpty()
                            val rightLabel = rights.getOrNull(link.right).orEmpty()
                            question.pairs.any { pair ->
                                normAnswer(pair.left) == normAnswer(leftLabel) &&
                                    normAnswer(pair.right) == normAnswer(rightLabel)
                            }
                        }
                    // Structural verdict decides correctness; the textual mapping is
                    // still recorded so mistakes show what the kid linked.
                    onSubmit(question, if (structurallyCorrect) question.answer else provided)
                },
            )

            QuestionTypes.LISTENING ->
                if (question.options.any { it.isNotBlank() }) {
                    OptionCardsBody(
                        question = question,
                        locked = locked,
                        lang = lang,
                        onPick = { option -> onSubmit(question, option) },
                    )
                } else {
                    // Content-gap guard: a listening question without options
                    // must never be unanswerable — fall back to typing it.
                    TextAnswerBody(
                        keySeed = question.id,
                        locked = locked,
                        lang = lang,
                        onSubmit = { value -> onSubmit(question, value) },
                    )
                }

            else -> OptionCardsBody(
                question = question,
                locked = locked,
                lang = lang,
                onPick = { option -> onSubmit(question, option) },
            )
        }

        FeedbackArea(state = state, lang = lang, question = question, onNext = onNext)
        Spacer(modifier = Modifier.height(20.dp))
    }
}

@Composable
private fun ProgressDots(total: Int, current: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.padding(top = 2.dp)) {
        repeat(total.coerceAtMost(20)) { index ->
            Box(
                modifier = Modifier
                    .size(width = 22.dp, height = 8.dp)
                    .background(
                        color = when {
                            index < current -> MaterialTheme.colorScheme.tertiary
                            index == current -> MaterialTheme.colorScheme.primary
                            else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                        },
                        shape = RoundedCornerShape(4.dp),
                    ),
            )
        }
    }
}

@Composable
fun PromptCard(
    question: QuestionSpec,
    lang: Lang,
    ttsEnabled: Boolean,
    speak: (String) -> Unit,
) {
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Column(modifier = Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (question.type == QuestionTypes.LISTENING) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text = "🔤", fontSize = 26.sp)
                    Text(
                        text = str(lang, "Listen and choose", "सुनो और चुनो", "Suno aur chuno"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
                if (ttsEnabled) {
                    SpeakBigButton(contentDesc = str(lang, "Play again", "दोबारा सुनो", "Dobara suno")) {
                        speak(question.ttsPromptEnglish)
                    }
                }

                // Auto-speak once per question entry.
                AutoSpeakEffect(question = question, ttsEnabled = ttsEnabled, speak = speak)
            } else {
                Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text = typeEmoji(question.type), fontSize = 24.sp)
                    Text(
                        text = question.prompt.get(lang),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
    }
}

@Composable
private fun AutoSpeakEffect(question: QuestionSpec, ttsEnabled: Boolean, speak: (String) -> Unit) {
    if (question.type == QuestionTypes.LISTENING && ttsEnabled && question.ttsPromptEnglish.isNotBlank()) {
        LaunchedEffect(question.id) {
            kotlinx.coroutines.delay(350) // let the UI settle first
            speak(question.ttsPromptEnglish)
        }
    }
}

private fun typeEmoji(type: String): String = when (type) {
    QuestionTypes.MCQ -> "🤔"
    QuestionTypes.ODD_ONE_OUT -> "🧐"
    QuestionTypes.FILL_BLANK -> "✏️"
    QuestionTypes.SPELLING -> "🔤"
    QuestionTypes.TRUE_FALSE -> "⚖️"
    QuestionTypes.REARRANGE -> "🧩"
    QuestionTypes.MATCHING -> "🔗"
    QuestionTypes.LISTENING -> "🎧"
    else -> "❓"
}

// ---------------------------------------------------------------------------
// Type renderers
// ---------------------------------------------------------------------------

@Composable
private fun OptionCardsBody(
    question: QuestionSpec,
    locked: Boolean,
    lang: Lang,
    onPick: (String) -> Unit,
) {
    val options = remember(question.id) { question.options.filter { it.isNotBlank() }.stableShuffled(question.id) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
        options.forEach { option ->
            Surface(
                onClick = { if (!locked) onPick(option) },
                enabled = !locked,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
            ) {
                Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp)) {
                    Text(text = option, style = MaterialTheme.typography.titleSmall)
                }
            }
        }
    }
}

@Composable
private fun TrueFalseBody(locked: Boolean, lang: Lang, onAnswer: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        Surface(
            onClick = { if (!locked) onAnswer("true") },
            enabled = !locked,
            shape = RoundedCornerShape(20.dp),
            color = com.ultrahacker.englishadventure.ui.theme.KidPalette.CorrectGreen.copy(alpha = 0.85f),
            modifier = Modifier.weight(1f).heightIn(min = 96.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(10.dp),
            ) {
                Text(text = "✓", fontSize = 34.sp, color = Color.White, fontWeight = FontWeight.Bold)
                Text(text = str(lang, "True", "सही", "True"), style = MaterialTheme.typography.titleSmall, color = Color.White)
            }
        }
        Surface(
            onClick = { if (!locked) onAnswer("false") },
            enabled = !locked,
            shape = RoundedCornerShape(20.dp),
            color = com.ultrahacker.englishadventure.ui.theme.KidPalette.WrongRed.copy(alpha = 0.85f),
            modifier = Modifier.weight(1f).heightIn(min = 96.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.padding(10.dp),
            ) {
                Text(text = "✗", fontSize = 34.sp, color = Color.White, fontWeight = FontWeight.Bold)
                Text(text = str(lang, "False", "गलत", "False"), style = MaterialTheme.typography.titleSmall, color = Color.White)
            }
        }
    }
}

@Composable
private fun TextAnswerBody(keySeed: String, locked: Boolean, lang: Lang, onSubmit: (String) -> Unit) {
    var text by remember(keySeed) { mutableStateOf("") }
    OutlinedTextField(
        value = text,
        onValueChange = { if (!locked) text = it.take(30) },
        label = { Text(str(lang, "Type your answer", "अपना उत्तर लिखो", "Apna jawab likho")) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    )
    KidButton(
        text = str(lang, "Check ✓", "जाँचो ✓", "Check karo ✓"),
        onClick = { onSubmit(text) },
        enabled = !locked && text.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun RearrangeBody(question: QuestionSpec, locked: Boolean, lang: Lang, onSubmit: (List<String>) -> Unit) {
    val bank = remember(question.id) { question.scrambledWords.filter { it.isNotBlank() }.stableShuffled(question.id + "B") }
    val placed = remember(question.id) { mutableStateListOf<Int>() }

    Text(
        text = str(lang, "Tap words in order 👇", "शब्दों को क्रम में टैप करो 👇", "Words ko order mein tap karo 👇"),
        style = MaterialTheme.typography.labelLarge,
    )
    // Answer slots line.
    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth().padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (placed.isEmpty()) {
                Text(text = "_ _ _ _", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                Text(
                    text = placed.mapNotNull { bank.getOrNull(it) }.joinToString(" "),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
    // Word bank chips.
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        bank.forEachIndexed { index, word ->
            val used = index in placed
            ChipButton(
                label = word,
                enabled = !locked && !used,
                highlighted = false,
                onClick = { placed.add(index) },
            )
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
        ChipButton(
            label = "↩️ " + str(lang, "Undo", "वापस", "Undo"),
            enabled = !locked && placed.isNotEmpty(),
            highlighted = false,
            onClick = { if (placed.isNotEmpty()) placed.removeAt(placed.lastIndex) },
        )
        KidButton(
            text = str(lang, "Check ✓", "जाँचो ✓", "Check karo ✓"),
            enabled = !locked && placed.size == bank.size,
            onClick = { onSubmit(placed.mapNotNull { bank.getOrNull(it) }) },
            modifier = Modifier.weight(1f),
        )
    }
}

data class MatchLink(val left: Int, val right: Int)

private val MATCH_COLORS = listOf(Color(0xFF42A5F5), Color(0xFFFF7043), Color(0xFF66BB6A), Color(0xFFAB47BC), Color(0xFFEC407A))

@Composable
private fun MatchingBody(
    question: QuestionSpec,
    locked: Boolean,
    lang: Lang,
    onSubmit: (List<MatchLink>, List<String>, List<String>) -> Unit,
) {
    val lefts = remember(question.id) { question.pairs.map(PairSpec::left).stableShuffled(question.id + "L") }
    val rights = remember(question.id) { question.pairs.map(PairSpec::right).stableShuffled(question.id + "R") }
    val links = remember(question.id) { mutableStateListOf<MatchLink>() }
    var selectedLeft by remember(question.id) { mutableStateOf<Int?>(null) }

    fun linkColorFor(leftIndex: Int): Color? =
        links.indexOfFirst { it.left == leftIndex }.takeIf { it >= 0 }?.let { MATCH_COLORS[it % MATCH_COLORS.size] }

    Text(
        text = str(lang, "Tap one from each side 🔗", "दोनों ओर से एक टैप करो 🔗", "Dono taraf se ek tap karo 🔗"),
        style = MaterialTheme.typography.labelLarge,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            lefts.forEachIndexed { leftIndex, leftLabel ->
                val linkColor = linkColorFor(leftIndex)
                ChipButton(
                    label = leftLabel,
                    enabled = !locked,
                    highlighted = linkColor != null || selectedLeft == leftIndex,
                    tint = linkColor ?: if (selectedLeft == leftIndex) MaterialTheme.colorScheme.primary else null,
                    onClick = {
                        val existing = links.firstOrNull { it.left == leftIndex }
                        when {
                            existing != null -> links.remove(existing) // undo by tapping linked chip
                            selectedLeft == leftIndex -> selectedLeft = null
                            else -> selectedLeft = leftIndex
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.weight(1f)) {
            rights.forEachIndexed { rightIndex, rightLabel ->
                val link = links.firstOrNull { it.right == rightIndex }
                val linkColor = link?.let { MATCH_COLORS[links.indexOf(it) % MATCH_COLORS.size] }
                ChipButton(
                    label = rightLabel,
                    enabled = !locked,
                    highlighted = linkColor != null,
                    tint = linkColor,
                    onClick = {
                        val sel = selectedLeft ?: return@ChipButton
                        if (links.none { it.left == sel } && links.none { it.right == rightIndex }) {
                            links.add(MatchLink(sel, rightIndex))
                        }
                        selectedLeft = null
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
    KidButton(
        text = str(lang, "Check ✓", "जाँचो ✓", "Check karo ✓"),
        enabled = !locked && links.size == question.pairs.size,
        onClick = { onSubmit(links.toList(), lefts, rights) },
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun ChipButton(
    label: String,
    enabled: Boolean,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color? = null,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = tint ?: if (highlighted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        border = if (highlighted && tint == null) androidx.compose.foundation.BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = modifier.heightIn(min = 48.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                textAlign = TextAlign.Center,
                maxLines = 2,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Feedback
// ---------------------------------------------------------------------------

@Composable
private fun FeedbackArea(state: QuizUiState, lang: Lang, question: QuestionSpec, onNext: () -> Unit) {
    when (val feedback = state.feedbackCorrect) {
        null -> {}
        true -> {
            Surface(shape = RoundedCornerShape(20.dp), color = com.ultrahacker.englishadventure.ui.theme.KidPalette.CorrectGreen.copy(alpha = 0.16f)) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(text = state.praiseLine, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    KidButton(
                        text = if (state.index + 1 < state.questions.size) {
                            str(lang, "Next ➡️", "आगे ➡️", "Next ➡️")
                        } else {
                            str(lang, "Finish 🏁", "खत्म करो 🏁", "Finish 🏁")
                        },
                        onClick = onNext,
                        containerColor = com.ultrahacker.englishadventure.ui.theme.KidPalette.CorrectGreen,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        false -> {
            Surface(shape = RoundedCornerShape(20.dp), color = com.ultrahacker.englishadventure.ui.theme.KidPalette.WrongRed.copy(alpha = 0.12f)) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(text = state.encourageLine, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    if (question.explanation.get(lang).isNotBlank()) {
                        Text(text = "💬 " + question.explanation.get(lang), style = MaterialTheme.typography.bodyMedium)
                    }
                    Text(
                        text = "✅ " + str(lang, "Correct answer:", "सही उत्तर:", "Sahi jawab:") + " ${question.answer}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    KidButton(
                        text = if (state.index + 1 < state.questions.size) {
                            str(lang, "Got it, next ➡️", "समझ गया, आगे ➡️", "Samajh gaya, next ➡️")
                        } else {
                            str(lang, "Finish 🏁", "खत्म करो 🏁", "Finish 🏁")
                        },
                        onClick = onNext,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Hints sheet
// ---------------------------------------------------------------------------

@Composable
private fun HintSheet(
    state: QuizUiState,
    lang: Lang,
    onDismiss: () -> Unit,
    onReveal: (QuestionSpec, Int) -> Unit,
) {
    val lesson = state.lesson ?: return
    val question = state.questions.getOrNull(state.index) ?: return
    val tiers = remember(question.id) {
        (lesson.hintTiers + listOfNotNull(question.hint.takeUnless { it.isBlank() }))
            .filter { !it.isBlank() }
            .take(3)
    }
    val revealedCount = state.hintRevealed[question.id] ?: 0

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(onClick = onDismiss),
        )
        Surface(
            shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth().align(Alignment.BottomCenter),
        ) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(text = "💡 " + str(lang, "Hints", "संकेत", "Hints"), style = MaterialTheme.typography.titleLarge)
                Text(text = "⭐ ${state.stars}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            if (tiers.isEmpty()) {
                Text(
                    text = str(lang, "No hints here — trust yourself! 💪", "यहाँ संकेत नहीं — खुद पर भरोसा रखो! 💪", "Yahan hint nahi — khud par bharosa rakho! 💪"),
                    style = MaterialTheme.typography.bodyLarge,
                )
            }
            tiers.forEachIndexed { tierIndex, tier ->
                if (tierIndex < revealedCount) {
                    Text(
                        text = tier.get(lang),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                    )
                } else {
                    val cost = QuizViewModel.HINT_COSTS.getOrElse(tierIndex) { QuizViewModel.HINT_COSTS.last() }
                    val affordable = state.stars >= cost
                    val isNextTier = tierIndex == revealedCount
                    KidButton(
                        text = str(
                            lang,
                            "Unlock hint ${tierIndex + 1}  −$cost ⭐",
                            "संकेत ${tierIndex + 1} खोलो  −$cost ⭐",
                            "Hint ${tierIndex + 1} kholo  −$cost ⭐",
                        ),
                        enabled = affordable && isNextTier && !state.submitting,
                        onClick = { onReveal(question, tierIndex) },
                        modifier = Modifier.fillMaxWidth(),
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                    )
                    if (isNextTier && !affordable) {
                        Text(
                            text = str(
                                lang,
                                "Need $cost more stars to unlock ⭐",
                                "खोलने के लिए $cost और स्टार चाहिए ⭐",
                                "Kholne ke liye $cost aur star chahiye ⭐",
                            ),
                            style = MaterialTheme.typography.labelMedium,
                        )
                    }
                }
            }
            if (state.hintFailed) {
                Text(
                    text = str(lang, "Couldn't spend stars. Try again!", "स्टार खर्च नहीं हुए। फिर कोशिश करो!", "Star kharch nahi hue. Phir try karo!"),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            GhostKidButton(text = str(lang, "Close ✖️", "बंद करो ✖️", "Band karo ✖️"), onClick = onDismiss, modifier = Modifier.fillMaxWidth())
        }
        }
    }
}

/** Big replay button for LISTENING questions. */
@Composable
private fun SpeakBigButton(contentDesc: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(12.dp)) {
            Text(
                text = "🔊 " + contentDesc,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.semantics { this.contentDescription = contentDesc },
            )
        }
    }
}
