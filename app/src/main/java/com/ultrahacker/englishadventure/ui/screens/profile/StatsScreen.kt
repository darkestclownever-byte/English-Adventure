package com.ultrahacker.englishadventure.ui.screens.profile

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.TopicMastery
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.navigation.Routes
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.SectionCard
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import com.ultrahacker.englishadventure.ui.theme.KidPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class StatsUiState(
    val loading: Boolean = true,
    val profile: UserProfile? = null,
    val mastery: Map<String, TopicMastery> = emptyMap(),
    /** Non-null when the mastery fetch failed; Retry offered. */
    val errorCause: String? = null,
)

class StatsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(StatsUiState())
    val state: StateFlow<StatsUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid
            if (uid == null) {
                _state.value = _state.value.copy(loading = false)
                return@launch
            }
            container.profileRepository.observeProfile(uid)
                .catch { emit(null) }
                .collect { profile ->
                    _state.value = _state.value.copy(loading = false, profile = profile)
                }
        }
    }

    fun loadMastery() {
        val uid = container.authRepository.authState.value?.uid ?: return
        viewModelScope.launch {
            _state.value = _state.value.copy(errorCause = null)
            val result = runCatching { container.progressRepository.fetchMastery(uid) }
            result.fold(
                onSuccess = { mastery ->
                    _state.value = _state.value.copy(loading = false, mastery = mastery, errorCause = null)
                },
                onFailure = {
                    _state.value = _state.value.copy(loading = false, errorCause = "mastery_unavailable")
                },
            )
        }
    }
}

/** Curated kid-friendly topic names (explicitly allowed map). */
private val TOPIC_NAMES: Map<String, String> = mapOf(
    "action_verbs" to "Action Verbs 🏃",
    "adjectives" to "Adjectives 🎨",
    "adverbs" to "Adverbs ✨",
    "alphabet" to "Alphabet 🔤",
    "antonyms" to "Antonyms ↔️",
    "articles" to "Articles (a/an/the) 📝",
    "capital_small_letters" to "Capital & Small Letters 🔠",
    "common_proper_nouns" to "Common & Proper Nouns 🏷️",
    "comparatives_superlatives" to "Comparatives & Superlatives 📏",
    "compound_words_spelling" to "Compound Words 🧩",
    "conjunctions" to "Conjunctions 🔗",
    "contractions" to "Contractions (I'm, don't) ✂️",
    "countable_uncountable" to "Countable & Uncountable 🔢",
    "demonstratives" to "This/That/These/Those 👉",
    "everyday_conversation" to "Everyday Conversation 💬",
    "future_will" to "Future (will) 🔮",
    "has_have" to "Has & Have 🤲",
    "helping_verbs_be" to "Helping Verbs (is/am/are) 🦸",
    "homophones" to "Homophones 🔊",
    "irregular_verbs" to "Irregular Verbs 🎢",
    "mixed_revision" to "Mixed Revision 🌀",
    "mixed_tenses" to "Mixed Tenses ⏰",
    "modals" to "Modals (can/must) 🚦",
    "personal_pronouns" to "Personal Pronouns 🙂",
    "possessives" to "Possessives (my/yours) 🔑",
    "prefixes_suffixes" to "Prefixes & Suffixes 🧱",
    "prepositions" to "Prepositions 📍",
    "present_continuous" to "Present Continuous ⏳",
    "punctuation" to "Punctuation ❗",
    "question_words" to "Question Words ❓",
    "reading_comprehension" to "Reading Comprehension 📖",
    "rearranging_sentences" to "Rearranging Sentences 🧮",
    "regular_verbs" to "Regular Verbs 😊",
    "sentence_building" to "Sentence Building 🏗️",
    "shopping_english" to "Shopping English 🛒",
    "simple_past" to "Simple Past ⬅️",
    "simple_present" to "Simple Present ▶️",
    "singular_plural" to "Singular & Plural 1️⃣",
    "subject_object_pronouns" to "Subject & Object Pronouns 🔄",
    "subject_predicate" to "Subject & Predicate ⚖️",
    "subject_verb_agreement" to "Subject-Verb Agreement 🤝",
    "synonyms" to "Synonyms 👯",
    "vowels_consonants" to "Vowels & Consonants 🅰️",
)

private fun topicDisplayName(topicId: String): String =
    TOPIC_NAMES[topicId] ?: topicId.replace('_', ' ').replaceFirstChar { it.uppercase() }

/** Lifetime counters + per-topic mastery bars with weak-topic nudges. */
@Composable
fun StatsScreen(onBack: () -> Unit, onNavigate: (route: String) -> Unit) {
    val container = appContainer()
    val viewModel: StatsViewModel = screenViewModel { StatsViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    LaunchedEffect(Unit) { viewModel.loadMastery() }

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        KidTopBar(
            title = str(lang, "📊 My Stats", "📊 मेरे आंकड़े", "📊 Meri Stats"),
            backContentDesc = str(lang, "Back", "वापस", "Wapas"),
            onBack = onBack,
        )

        when {
            state.loading -> LoadingBox(label = str(lang, "Counting your wins…", "तुम्हारी जीत गिनी जा रही है…", "Tumhari jeet gini ja rahi hai…"))
            else -> Column(
                modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                state.errorCause?.let {
                    Surface(color = MaterialTheme.colorScheme.error.copy(alpha = 0.1f), shape = RoundedCornerShape(16.dp)) {
                        Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(text = str(lang, "Mastery data didn't load.", "मास्टरी डेटा लोड नहीं हुआ।", "Mastery data load nahi hua."), modifier = Modifier.weight(1f))
                            GhostKidButton(text = str(lang, "Retry 🔄", "फिर कोशिश 🔄", "Retry 🔄"), onClick = viewModel::loadMastery)
                        }
                    }
                }

                // Overall grid.
                SectionCard {
                    Text(
                        text = str(lang, "🏆 Overall", "🏆 कुल मिलाकर", "🏆 Overall"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    StatGrid(profile = state.profile, lang = lang)
                }

                // Mastery bars.
                val masteries = state.mastery.values.sortedBy { it.masteryPct }
                if (masteries.isNotEmpty()) {
                    SectionCard {
                        Text(
                            text = str(lang, "🎯 Topic Powers", "🎯 टॉपिक पावर", "🎯 Topic Powers"),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = str(
                                lang,
                                "Green = strong, orange = getting there, red = needs practice",
                                "हरा = मज़बूत, नारंगी = ठीक-ठाक, लाल = अभ्यास चाहिए",
                                "Green = strong, orange = thoda aur, red = practice chahiye",
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        masteries.forEach { mastery ->
                            MasteryBar(topicId = mastery.topicId, pct = mastery.masteryPct)
                        }
                    }

                    // Weak topics nudge.
                    val weakTopics = masteries.filter { it.masteryPct < WEAK_THRESHOLD }
                    if (weakTopics.isNotEmpty()) {
                        SectionCard {
                            Text(
                                text = str(
                                    lang,
                                    "Inko thoda aur practice karein! 💪",
                                    "इनको थोड़ा और अभ्यास करें! 💪",
                                    "Inko thoda aur practice karein! 💪",
                                ),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            weakTopics.take(5).forEach { weak ->
                                Text(
                                    text = "• ${topicDisplayName(weak.topicId)} (${weak.masteryPct}%)",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = KidPalette.WrongRed,
                                )
                            }
                            GhostKidButton(
                                text = str(lang, "Practice now ➡️ Revision", "अभी अभ्यास करो ➡️ रिवीज़न", "Abhi practice karo ➡️ Revision"),
                                onClick = { onNavigate(Routes.REVISION) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                } else {
                    SectionCard {
                        Text(text = "🌱", fontSize = 34.sp)
                        Text(
                            text = str(
                                lang,
                                "Answer questions in lessons to grow your topic powers!",
                                "पाठों में सवाल हल करो और अपनी टॉपिक पावर बढ़ाओ!",
                                "Lessons mein sawaal solve karo aur topic powers badhao!",
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun StatGrid(profile: UserProfile?, lang: Lang) {
    val stats = profile?.stats
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            Triple("📚", str(lang, "Lessons done", "पाठ पूरे", "Lessens done"), stats?.lessonsCompleted ?: 0),
            Triple("📝", str(lang, "Tests taken", "टेस्ट दिए", "Test diye"), stats?.testsCompleted ?: 0),
            Triple("🎮", str(lang, "Games played", "गेम खेले", "Games khelo"), stats?.gamesPlayed ?: 0),
            Triple("📖", str(lang, "Stories read", "कहानियाँ पढ़ी", "Stories padhi"), stats?.storiesCompleted ?: 0),
            Triple("🔤", str(lang, "Words learned", "शब्द सीखे", "Words seekhe"), stats?.vocabLearned ?: 0),
            Triple("🎯", str(lang, "Avg score", "औसत स्कोर", "Avg score"), stats?.avgScorePct ?: 0),
        ).chunked(2).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                rowItems.forEach { (emoji, label, value) ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(modifier = Modifier.padding(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(text = emoji, fontSize = 20.sp)
                            Text(text = "$value", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text(text = label, style = MaterialTheme.typography.labelSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        }
                    }
                }
                if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
            }
        }
        // Time spent formatted as Xh Ym.
        val minutes = stats?.timeSpentMin ?: 0
        Surface(shape = RoundedCornerShape(16.dp), color = KidPalette.SkyBlue.copy(alpha = 0.18f), modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(text = "⏱️", fontSize = 20.sp)
                Text(
                    text = str(lang, "Learning time", "सीखने का समय", "Seekhne ka time") + ": ${minutes / 60}h ${minutes % 60}m",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}

private const val WEAK_THRESHOLD = 70

@Composable
private fun MasteryBar(topicId: String, pct: Int) {
    val reducedMotion = collectSettings().reducedMotion
    val animatedPct by animateFloatAsState(
        targetValue = pct / 100f,
        animationSpec = tween(if (reducedMotion) 0 else 600),
        label = "mastery",
    )
    val barColor = when {
        pct >= GOOD_THRESHOLD -> KidPalette.CorrectGreen
        pct >= OK_THRESHOLD -> KidPalette.CoralOrange
        else -> KidPalette.WrongRed
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp), modifier = Modifier.padding(vertical = 2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = topicDisplayName(topicId), style = MaterialTheme.typography.bodySmall)
            Text(text = "$pct%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = barColor)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(10.dp)
                .background(Color.LightGray.copy(alpha = 0.35f), RoundedCornerShape(5.dp)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animatedPct.coerceIn(0f, 1f))
                    .height(10.dp)
                    .background(barColor, RoundedCornerShape(5.dp)),
            )
        }
    }
}

private const val GOOD_THRESHOLD = 70
private const val OK_THRESHOLD = 50
