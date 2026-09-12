package com.ultrahacker.englishadventure.ui.screens.lesson

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.englishadventure.core.tts.TextToSpeechManager
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.core.util.UiState
import com.ultrahacker.englishadventure.data.model.ExampleLine
import com.ultrahacker.englishadventure.data.model.ExplanationBlock
import com.ultrahacker.englishadventure.data.model.LessonKinds
import com.ultrahacker.englishadventure.data.model.LessonSpec
import com.ultrahacker.englishadventure.ui.navigation.Routes
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.SectionCard
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str

/**
 * Teach-before-play pager: objective card, explanation blocks with per-block
 * TTS, bilingual examples (English TTS) and a final "Start Practice" card that
 * launches the quiz engine.
 */
@Composable
fun LessonScreen(
    lessonId: String,
    onStartQuiz: (sessionId: String) -> Unit,
    onBack: () -> Unit,
) {
    val container = appContainer()
    val viewModel: LessonViewModel = screenViewModel { LessonViewModel(container, lessonId) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    // One TTS instance per screen; always released on dispose.
    val tts = remember { container.newTextToSpeechManager() }
    DisposableEffect(Unit) {
        onDispose { tts.shutdown() }
    }

    when (val current = state) {
        is UiState.Loading -> LoadingBox(label = str(lang, "Getting ready…", "तैयार हो रहे हैं…", "Ready ho rahe hain…"))
        is UiState.Error -> LessonError(lang = lang, onBack = onBack)
        is UiState.Success -> LessonPages(
            lesson = current.data,
            lang = lang,
            tts = tts,
            ttsEnabled = settings.ttsEnabled,
            onBack = onBack,
            onStartQuiz = onStartQuiz,
        )
    }
}

@Composable
private fun LessonError(lang: Lang, onBack: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(text = "🧩", fontSize = 60.sp)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = str(lang, "This lesson hid itself! Try again soon.", "यह लेसन छुप गया! जल्द फिर कोशिश करो।", "Ye lesson chhup gaya! Jaldi phir try karo."),
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
        )
        GhostKidButton(text = str(lang, "Go back", "वापस जाओ", "Wapas jao"), onClick = onBack)
    }
}

@Composable
private fun LessonPages(
    lesson: LessonSpec,
    lang: Lang,
    tts: TextToSpeechManager,
    ttsEnabled: Boolean,
    onBack: () -> Unit,
    onStartQuiz: (String) -> Unit,
) {
    // objective + explanation blocks + examples + start-practice
    val pageCount = 1 + lesson.explanations.size + 1 + 1
    val pagerState = rememberPagerState(pageCount = { pageCount })

    Column(modifier = Modifier.fillMaxSize()) {
        KidTopBar(
            title = lesson.title.get(lang),
            backContentDesc = str(lang, "Go back", "वापस जाओ", "Wapas jao"),
            onBack = onBack,
        )
        PageDots(count = pageCount, current = pagerState.currentPage)

        HorizontalPager(state = pagerState, modifier = Modifier.weight(1f)) { page ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                when {
                    page == 0 -> ObjectivePage(lesson, lang)
                    page <= lesson.explanations.size -> ExplanationBlockPage(
                        block = lesson.explanations[page - 1],
                        lang = lang,
                        ttsEnabled = ttsEnabled && tts.available.collectAsState().value,
                        speak = { text -> tts.speak(text) },
                    )
                    page == lesson.explanations.size + 1 -> ExamplesPage(
                        examples = lesson.examples,
                        lang = lang,
                        ttsEnabled = ttsEnabled && tts.available.collectAsState().value,
                        speakEnglish = { line -> tts.speak(line) },
                    )
                    else -> StartPracticePage(
                        lesson = lesson,
                        lang = lang,
                        onStart = {
                            val kind = if (lesson.kind == LessonKinds.BOSS) "boss" else "level"
                            onStartQuiz(Routes.quiz(lesson.id, kind, lesson.questions.size))
                        },
                    )
                }
            }
        }

        Text(
            text = str(lang, "Swipe ➡️", "स्वाइप करो ➡️", "Swipe karo ➡️"),
            style = MaterialTheme.typography.labelLarge,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 14.dp),
        )
    }
}

@Composable
private fun PageDots(count: Int, current: Int) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {}
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(count) { index ->
            Box(
                modifier = Modifier
                    .size(if (index == current) 12.dp else 8.dp)
                    .background(
                        color = if (index == current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        shape = CircleShape,
                    ),
            )
        }
    }
}

@Composable
private fun ObjectivePage(lesson: LessonSpec, lang: Lang) {
    SectionCard(modifier = Modifier.fillMaxWidth()) {
        Text(text = "🎯", fontSize = 46.sp)
        Text(text = str(lang, "Your mission", "तुम्हारा मिशन", "Tumhara mission"), style = MaterialTheme.typography.titleMedium)
        Text(text = lesson.objective.get(lang), style = MaterialTheme.typography.bodyLarge)
        if (lesson.kind == LessonKinds.BOSS) {
            Text(
                text = "👹 " + str(lang, "Boss battle ahead!", "बॉस लड़ाई आगे है!", "Boss battle aage hai!"),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun ExplanationBlockPage(
    block: ExplanationBlock,
    lang: Lang,
    ttsEnabled: Boolean,
    speak: (String) -> Unit,
) {
    SectionCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(text = "💡 " + block.title.get(lang), style = MaterialTheme.typography.titleMedium)
                Text(text = block.body.get(lang), style = MaterialTheme.typography.bodyLarge)
            }
            if (ttsEnabled) {
                SpeakButton(contentDesc = str(lang, "Listen", "सुनो", "Suno")) {
                    speak(block.body.get(Lang.EN))
                }
            }
        }
    }
}

@Composable
private fun ExamplesPage(
    examples: List<ExampleLine>,
    lang: Lang,
    ttsEnabled: Boolean,
    speakEnglish: (String) -> Unit,
) {
    SectionCard(modifier = Modifier.fillMaxWidth()) {
        Text(text = "🌟 " + str(lang, "Examples", "उदाहरण", "Examples"), style = MaterialTheme.typography.titleMedium)
        if (examples.isEmpty()) {
            Text(text = str(lang, "You've got this!", "तुम कर सकते हो!", "Tum kar sakte ho!"), style = MaterialTheme.typography.bodyLarge)
        }
        examples.forEach { example ->
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 6.dp)) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = example.english,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    val local = example.hinglish.ifBlank { example.hindi }
                    if (local.isNotBlank()) {
                        Text(
                            text = local,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                        )
                    }
                }
                if (ttsEnabled && example.english.isNotBlank()) {
                    SpeakButton(contentDesc = str(lang, "Listen", "सुनो", "Suno")) {
                        speakEnglish(example.english)
                    }
                }
            }
        }
    }
}

@Composable
private fun StartPracticePage(lesson: LessonSpec, lang: Lang, onStart: () -> Unit) {
    SectionCard(modifier = Modifier.fillMaxWidth(), onClick = onStart) {
        Text(text = "🎮", fontSize = 52.sp)
        Text(
            text = str(lang, "Start Practice", "अभ्यास शुरू करो", "Practice shuru karo"),
            style = MaterialTheme.typography.headlineMedium,
        )
        Text(
            text = str(
                lang,
                "${lesson.questions.size} questions — no pressure, just fun!",
                "${lesson.questions.size} सवाल — बिना दबाव, बस मज़ा!",
                "${lesson.questions.size} sawaal — no pressure, full fun!",
            ),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        KidButton(
            text = str(lang, "Let's go! 🚀", "चलो चलें! 🚀", "Chalo chalein! 🚀"),
            onClick = onStart,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** Round 🔊 button with a proper accessibility label; min touch target 48dp. */
@Composable
fun SpeakButton(contentDesc: String, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
        Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
            Text(
                text = "🔊",
                fontSize = 20.sp,
                modifier = Modifier
                    .padding(8.dp)
                    .semantics { contentDescription = contentDesc },
            )
        }
    }
}
