package com.ultrahacker.englishadventure.ui.screens.stories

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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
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
import com.ultrahacker.englishadventure.data.model.StorySpec
import com.ultrahacker.englishadventure.data.model.StoryStep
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Answer state for one embedded story question. */
data class ReaderAnswer(
    val tries: Int = 0,
    val solved: Boolean = false,
    /** True after 2 failed tries: correct answer + explanation revealed. */
    val revealed: Boolean = false,
    val firstTryCorrect: Boolean = false,
)

data class StoryReaderUiState(
    val loading: Boolean = true,
    val fatalError: Boolean = false,
    val story: StorySpec? = null,
    val pageIndex: Int = 0,
    /** questionId -> answer state. */
    val answers: Map<String, ReaderAnswer> = emptyMap(),
    /** Kid reached the final celebration page. */
    val onLastPage: Boolean = false,
    val submitting: Boolean = false,
    val reward: RewardResult? = null,
    val submitIssue: Boolean = false,
) {
    val questionSteps: List<StoryStep>
        get() = story?.steps?.filter { it.type == "question" && it.question != null } ?: emptyList()
}

class StoryReaderViewModel(
    private val container: AppContainer,
    private val storyId: String,
) : ViewModel() {

    private val _state = MutableStateFlow(StoryReaderUiState())
    val state: StateFlow<StoryReaderUiState> = _state.asStateFlow()

    private var startedElapsedMs: Long = SystemClock.elapsedRealtime()

    init {
        val story = try {
            container.contentRepository.story(storyId)
        } catch (_: Throwable) {
            null
        }
        _state.value = if (story == null || story.steps.isEmpty()) {
            _state.value.copy(loading = false, fatalError = true)
        } else {
            _state.value.copy(loading = false, story = story)
        }
    }

    fun currentPage(): StoryStep? =
        _state.value.story?.steps?.getOrNull(_state.value.pageIndex)

    fun nextPage() {
        val s = _state.value
        val story = s.story ?: return
        if (s.onLastPage) return
        if (s.pageIndex + 1 >= story.steps.size) {
            _state.value = s.copy(onLastPage = true)
        } else {
            _state.value = s.copy(pageIndex = s.pageIndex + 1)
        }
    }

    fun prevPage() {
        val s = _state.value
        when {
            s.onLastPage -> _state.value = s.copy(onLastPage = false)
            s.pageIndex > 0 -> _state.value = s.copy(pageIndex = s.pageIndex - 1)
        }
    }

    /**
     * Handles one embedded-question attempt. Wrong answers show gentle help;
     * after 2 failed tries the answer reveals (never a dead end).
     */
    fun submitAnswer(question: QuestionSpec, provided: String) {
        val s = _state.value
        val current = s.answers[question.id] ?: ReaderAnswer()
        if (current.solved || current.revealed) return
        val correct = normAnswer(provided) == normAnswer(question.answer)
        val updated = if (correct) {
            ReaderAnswer(
                tries = current.tries + 1,
                solved = true,
                firstTryCorrect = current.tries == 0,
            )
        } else {
            val tries = current.tries + 1
            ReaderAnswer(
                tries = tries,
                solved = false,
                revealed = tries >= 2,
                firstTryCorrect = false,
            )
        }
        _state.value = s.copy(answers = s.answers + (question.id to updated))
    }

    /** Submits the story attempt and returns; UI watches [StoryReaderUiState.reward]. */
    fun finishStory() {
        val s = _state.value
        val story = s.story ?: return
        val questions = s.questionSteps
        if (s.submitting || s.finishedSubmitting()) return
        val correctFirstTry = questions.count { step ->
            s.answers[step.question?.id]?.firstTryCorrect == true
        }
        val total = questions.size
        val scorePct = if (total > 0) correctFirstTry * 100 / total else 100
        viewModelScope.launch {
            _state.value = _state.value.copy(submitting = true)
            runCatching { container.analyticsTracker.logStoryCompleted(storyId) }
            val reward = submitPlayAttempt(
                container = container,
                itemId = storyId,
                kind = AttemptKinds.STORY,
                scorePct = scorePct.coerceIn(0, 100),
                correct = correctFirstTry,
                total = total,
                startedElapsedMs = startedElapsedMs,
                bestKey = "story_$storyId",
            )
            _state.value = _state.value.copy(
                submitting = false,
                reward = reward,
                submitIssue = !reward.accepted,
            )
        }
    }

    private fun StoryReaderUiState.finishedSubmitting(): Boolean = reward != null

    fun retrySubmit() {
        _state.value = _state.value.copy(reward = null, submitIssue = false)
        finishStory()
    }

    fun continueWithoutReward() {
        _state.value = _state.value.copy(submitIssue = false)
    }

    /** Praise rotation index for the current page's feedback. */
    fun praiseIndex(): Int = _state.value.answers.size
}

/**
 * Page-by-page bilingual reader: narration lines with TTS + tappable vocab
 * chips, compact embedded questions, and a confetti celebration finale.
 */
@Composable
fun StoryReaderScreen(
    storyId: String,
    onBack: () -> Unit,
) {
    val container = appContainer()
    val viewModel: StoryReaderViewModel = screenViewModel { StoryReaderViewModel(container, storyId) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val reducedMotion = settings.reducedMotion

    // TTS for narration lines.
    val tts = remember { container.newTextToSpeechManager() }
    DisposableEffect(Unit) {
        onDispose { tts.shutdown() }
    }

    var confettiTick by remember { mutableIntStateOf(0) }
    var openVocabWord by remember(state.pageIndex) { mutableStateOf<String?>(null) }

    LaunchedEffect(state.onLastPage, reducedMotion) {
        if (state.onLastPage && !reducedMotion) confettiTick++
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = (state.story?.emoji?.ifBlank { "📖" } ?: "📖") + " " +
                    (state.story?.title?.get(lang) ?: str(lang, "Story", "कहानी", "Kahani")),
                backContentDesc = str(lang, "Back to stories", "कहानियों पर वापस", "Stories par wapas"),
                onBack = onBack,
            )

            when {
                state.loading -> LoadingBox(label = str(lang, "Opening the book…", "किताब खुल रही है…", "Kitab khul rahi hai…"))
                state.fatalError -> Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
                ) {
                    Text(text = "📕", fontSize = 56.sp)
                    Text(
                        text = str(lang, "This story is missing!", "यह कहानी गायब है!", "Ye kahani gayab hai!"),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                    GhostKidButton(text = str(lang, "Go back", "वापस जाओ", "Wapas jao"), onClick = onBack)
                }

                else -> {
                    val totalSteps = state.story?.steps?.size ?: 0
                    Text(
                        text = if (state.onLastPage) {
                            str(lang, "The End 🎉", "समाप्त 🎉", "The End 🎉")
                        } else {
                            "${state.pageIndex + 1}/$totalSteps"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        if (state.onLastPage) {
                            FinishPage(
                                state = state,
                                lang = lang,
                                submitting = state.submitting,
                                onFinish = viewModel::finishStory,
                            )
                        } else {
                            val step = viewModel.currentPage()
                            when (step?.type) {
                                "question" -> step.question?.let { question ->
                                    QuestionPage(
                                        question = question,
                                        answer = state.answers[question.id] ?: ReaderAnswer(),
                                        lang = lang,
                                        ttsEnabled = settings.ttsEnabled,
                                        speak = { text -> tts.speak(text) },
                                        onSubmit = viewModel::submitAnswer,
                                    )
                                }

                                else -> LinePage(
                                    step = step,
                                    lang = lang,
                                    ttsEnabled = settings.ttsEnabled,
                                    speak = { text -> tts.speak(text) },
                                    openVocabWord = openVocabWord,
                                    onToggleVocab = { word ->
                                        openVocabWord = if (openVocabWord == word) null else word
                                    },
                                    autoSpeakKey = state.pageIndex,
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                    }

                    // Pager controls.
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (!(state.pageIndex == 0 && !state.onLastPage)) {
                            GhostKidButton(
                                text = "⬅️ " + str(lang, "Back", "पीछे", "Peeche"),
                                onClick = viewModel::prevPage,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        if (!state.onLastPage) {
                            KidButton(
                                text = str(lang, "Next ➡️", "आगे ➡️", "Next ➡️"),
                                onClick = viewModel::nextPage,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }

        ConfettiOverlay(trigger = confettiTick, enabled = !reducedMotion)

        if (state.reward != null && !state.submitIssue) {
            val earnedReward = state.reward
            if (earnedReward != null) {
                RewardDoneOverlay(
                    lang = lang,
                    reward = earnedReward,
                    animate = !reducedMotion,
                    onDone = onBack,
                )
            }
        }
    }

    if (state.submitIssue && state.reward != null) {
        SubmitRetryDialogShared(
            lang = lang,
            onRetry = viewModel::retrySubmit,
            onContinue = viewModel::continueWithoutReward,
        )
    }
}

@Composable
private fun SubmitRetryDialogShared(lang: Lang, onRetry: () -> Unit, onContinue: () -> Unit) {
    com.ultrahacker.englishadventure.ui.screens.games.SubmitRetryDialog(
        lang = lang,
        onRetry = onRetry,
        onContinue = onContinue,
    )
}

// ---------------------------------------------------------------------------
// Page types
// ---------------------------------------------------------------------------

@Composable
private fun LinePage(
    step: StoryStep?,
    lang: Lang,
    ttsEnabled: Boolean,
    speak: (String) -> Unit,
    openVocabWord: String?,
    onToggleVocab: (String) -> Unit,
    autoSpeakKey: Int,
) {
    if (step == null) return
    val narrationEn = step.ttsEnglish.ifBlank { step.text.en }

    // Auto-speak each narration line once (respecting the TTS setting).
    if (ttsEnabled && narrationEn.isNotBlank()) {
        LaunchedEffect(autoSpeakKey) {
            delay(350)
            speak(narrationEn)
        }
    }

    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(
                text = step.text.get(lang),
                style = MaterialTheme.typography.titleLarge.copy(fontSize = 24.sp, lineHeight = 34.sp),
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (ttsEnabled && narrationEn.isNotBlank()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KidButton(
                        text = "🔊 " + str(lang, "Read to me", "मेरे लिए पढ़ो", "Mere liye padho"),
                        onClick = { speak(narrationEn) },
                    )
                }
            }

            if (step.vocabNotes.isNotEmpty()) {
                Text(
                    text = str(lang, "Tap a word for its meaning 👇", "मतलब के लिए शब्द पर टैप करो 👇", "Matlab ke liye word pe tap karo 👇"),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    step.vocabNotes.take(4).forEach { note ->
                        val isOpen = openVocabWord == note.word
                        Surface(
                            onClick = { onToggleVocab(note.word) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isOpen) KidPalette.StarGold.copy(alpha = 0.5f) else KidPalette.SoftLavender,
                            modifier = Modifier.heightIn(min = 44.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text(text = note.word, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                            }
                        }
                    }
                }
                openVocabWord?.let { activeWord ->
                    step.vocabNotes.firstOrNull { it.word == activeWord }?.let { note ->
                        Surface(shape = RoundedCornerShape(16.dp), color = KidPalette.StarGold.copy(alpha = 0.22f)) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(text = "📌 ${note.word}", fontWeight = FontWeight.Bold)
                                if (note.meaningHi.isNotBlank()) Text(text = note.meaningHi)
                                if (note.meaningHinglish.isNotBlank()) Text(text = note.meaningHinglish, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuestionPage(
    question: QuestionSpec,
    answer: ReaderAnswer,
    lang: Lang,
    ttsEnabled: Boolean,
    speak: (String) -> Unit,
    onSubmit: (QuestionSpec, String) -> Unit,
) {
    var typedText by remember(question.id) { mutableStateOf("") }
    val locked = answer.solved || answer.revealed

    Surface(shape = RoundedCornerShape(24.dp), color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
        Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = "❓ " + str(lang, "Quick question!", "एक छोटा सवाल!", "Ek chhota sawaal!"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                text = question.prompt.get(lang),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (question.type == QuestionTypes.LISTENING && ttsEnabled && question.ttsPromptEnglish.isNotBlank()) {
                KidButton(
                    text = "🔊 " + str(lang, "Play", "चलाओ", "Chalao"),
                    onClick = { speak(question.ttsPromptEnglish) },
                )
            }

            when (question.type) {
                QuestionTypes.TRUE_FALSE -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        KidButton(
                            text = "✓ " + str(lang, "True", "सही", "True"),
                            enabled = !locked,
                            containerColor = KidPalette.CorrectGreen,
                            onClick = { onSubmit(question, "true") },
                            modifier = Modifier.weight(1f),
                        )
                        KidButton(
                            text = "✗ " + str(lang, "False", "गलत", "False"),
                            enabled = !locked,
                            containerColor = KidPalette.WrongRed,
                            onClick = { onSubmit(question, "false") },
                            modifier = Modifier.weight(1f),
                        )
                    }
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
                        onClick = { onSubmit(question, typedText) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                else -> {
                    val options = remember(question.id) {
                        question.options.filter { it.isNotBlank() }.stableShuffled(question.id)
                    }
                    options.forEach { option ->
                        Surface(
                            onClick = { if (!locked) onSubmit(question, option) },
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

            // Gentle, never-dead-end feedback.
            when {
                answer.solved -> {
                    Surface(color = KidPalette.CorrectGreen.copy(alpha = 0.16f), shape = RoundedCornerShape(16.dp)) {
                        Text(
                            text = praiseFor(answer.tries, lang),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                answer.revealed -> {
                    Surface(color = KidPalette.WrongRed.copy(alpha = 0.12f), shape = RoundedCornerShape(16.dp)) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = encourageFor(answer.tries, lang),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                            )
                            if (question.explanation.get(lang).isNotBlank()) {
                                Text(text = "💬 " + question.explanation.get(lang), style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                text = "✅ ${question.answer}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                }

                answer.tries > 0 -> {
                    Text(
                        text = encourageFor(answer.tries, lang) + " " +
                            str(lang, "(1 more try, then I'll show you 💡)", "(1 और कोशिश, फिर मैं दिखाऊँगा 💡)", "(1 aur try, phir dikha dunga 💡)"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    )
                }
            }
        }
    }
}

@Composable
private fun FinishPage(
    state: StoryReaderUiState,
    lang: Lang,
    submitting: Boolean,
    onFinish: () -> Unit,
) {
    val answered = state.answers
    val solvedCount = state.questionSteps.count { answered[it.question?.id]?.solved == true }
    Surface(shape = RoundedCornerShape(24.dp), color = KidPalette.StarGold.copy(alpha = 0.22f)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(text = state.story?.emoji?.ifBlank { "🎉" } ?: "🎉", fontSize = 52.sp)
            Text(
                text = str(lang, "You finished the story!", "तुमने कहानी खत्म की!", "Tune kahani khatam ki!"),
                style = MaterialTheme.typography.headlineSmall,
                textAlign = TextAlign.Center,
            )
            Text(
                text = str(lang, "Questions solved", "सवाल हल किए", "Sawaal hal kiye") + ": $solvedCount/${state.questionSteps.size}",
                style = MaterialTheme.typography.titleMedium,
            )
            when {
                submitting -> LoadingBox(label = str(lang, "Saving your stars…", "तारे सेव हो रहे हैं…", "Stars save ho rahe hain…"))
                state.reward == null -> KidButton(
                    text = str(lang, "Collect my stars ⭐", "अपने तारे लो ⭐", "Apne stars lo ⭐"),
                    onClick = onFinish,
                )
            }
        }
    }
}

@Composable
private fun RewardDoneOverlay(
    lang: Lang,
    reward: RewardResult,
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
                Text(text = "🌟", fontSize = 46.sp)
                Text(
                    text = str(lang, "+${reward.xpAwarded} XP earned!", "+${reward.xpAwarded} XP मिले!", "+${reward.xpAwarded} XP mile!"),
                    style = MaterialTheme.typography.titleLarge,
                )
                if (reward.starsAwarded > 0) {
                    Text(
                        text = "⭐ +${reward.starsAwarded}",
                        style = MaterialTheme.typography.titleMedium,
                        color = KidPalette.StarGold,
                    )
                }
                KidButton(
                    text = str(lang, "Back to stories 📚", "कहानियों पर वापस 📚", "Stories par wapas 📚"),
                    onClick = onDone,
                )
            }
        }
    }
}
