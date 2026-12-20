package com.ultrahacker.englishadventure.ui.screens.parent

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.TopicMastery
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.domain.LeagueTiers
import com.ultrahacker.englishadventure.ui.screens.common.AvatarBubble
import com.ultrahacker.englishadventure.ui.screens.common.AvatarCatalog
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import com.ultrahacker.englishadventure.ui.theme.KidPalette
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Parent-zone state machine: optional first-run PIN creation -> numpad unlock
 * -> read-only dashboard with parental controls. No recovery by design.
 */
data class ParentUiState(
    val settingsLoaded: Boolean = false,
    val pinSet: Boolean = false,
    val unlocked: Boolean = false,
    /** 0 = not creating; 1 = enter new PIN; 2 = confirm new PIN. */
    val createStage: Int = 0,
    val firstPin: String = "",
    val digits: String = "",
    /** Coarse cause of the last failure ("mismatch"/"wrong_pin"); null when fine. */
    val errorCause: String? = null,
    /** Increments to trigger the wrong-PIN shake animation. */
    val shakeTick: Int = 0,
    // Dashboard payload.
    val childProfile: UserProfile? = null,
    val mastery: Map<String, TopicMastery> = emptyMap(),
    val deletingAccount: Boolean = false,
    val deleteErrorCause: String? = null,
)

class ParentDashboardViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ParentUiState())
    val state: StateFlow<ParentUiState> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            container.userSettingsRepository.settingsFlow.first().let { settings ->
                _state.value = _state.value.copy(settingsLoaded = true, pinSet = settings.parentPin.isNotBlank())
            }
        }
    }

    fun onDigit(digit: Char) {
        val s = _state.value
        if (s.digits.length >= 4 || (s.unlocked && s.createStage == 0)) return
        val updated = s.copy(digits = s.digits + digit, errorCause = null)
        if (updated.digits.length < 4) {
            _state.value = updated
            return
        }
        when {
            s.createStage == 1 -> _state.value = updated.copy(
                firstPin = updated.digits,
                digits = "",
                createStage = 2,
                errorCause = null,
            )
            s.createStage == 2 -> {
                if (updated.digits == s.firstPin) {
                    commitNewPin(updated.digits)
                } else {
                    _state.value = updated.copy(
                        digits = "",
                        createStage = 1,
                        firstPin = "",
                        errorCause = "mismatch",
                        shakeTick = s.shakeTick + 1,
                    )
                }
            }
            else -> {
                // Unlock attempt against the stored PIN.
                viewModelScope.launch {
                    val stored = container.userSettingsRepository.settingsFlow.first().parentPin
                    if (stored == updated.digits) {
                        _state.value = updated.copy(unlocked = true, digits = "", errorCause = null)
                        loadDashboard()
                    } else {
                        _state.value = updated.copy(
                            digits = "",
                            errorCause = "wrong_pin",
                            shakeTick = s.shakeTick + 1,
                        )
                    }
                }
            }
        }
    }

    fun backspace() {
        val s = _state.value
        if (s.digits.isNotEmpty()) {
            _state.value = s.copy(digits = s.digits.dropLast(1), errorCause = null)
        }
    }

    /** "Change PIN" inside the dashboard restarts creation flow. */
    fun changePin() {
        _state.value = _state.value.copy(createStage = 1, firstPin = "", digits = "", errorCause = null)
    }

    fun cancelChangePin() {
        _state.value = _state.value.copy(createStage = 0, firstPin = "", digits = "", errorCause = null)
    }

    private fun commitNewPin(pin: String) {
        viewModelScope.launch {
            try {
                container.userSettingsRepository.setParentPin(pin)
                val wasUnlocked = _state.value.unlocked
                _state.value = _state.value.copy(
                    pinSet = true,
                    unlocked = true,
                    createStage = 0,
                    digits = "",
                    firstPin = "",
                    errorCause = null,
                )
                if (!wasUnlocked) loadDashboard()
            } catch (_: Throwable) {
                _state.value = _state.value.copy(errorCause = "save_failed")
            }
        }
    }

    private fun loadDashboard() {
        val uid = container.authRepository.authState.value?.uid ?: return
        viewModelScope.launch {
            val profile = try {
                container.profileRepository.observeProfile(uid).catch { emit(null) }.first()
            } catch (_: Throwable) {
                null
            }
            val mastery = try {
                container.progressRepository.fetchMastery(uid)
            } catch (_: Throwable) {
                emptyMap()
            }
            _state.value = _state.value.copy(childProfile = profile, mastery = mastery)
        }
    }

    fun deleteAccount(context: Context, onDeleted: () -> Unit) {
        if (_state.value.deletingAccount) return
        viewModelScope.launch {
            _state.value = _state.value.copy(deletingAccount = true, deleteErrorCause = null)
            when (val result = container.authRepository.deleteAccount(context)) {
                is com.ultrahacker.englishadventure.data.repo.RepoResult.Success -> {
                    runCatching { container.userSettingsRepository.clearAll() }
                    onDeleted()
                }
                is com.ultrahacker.englishadventure.data.repo.RepoResult.Error -> {
                    _state.value = _state.value.copy(
                        deletingAccount = false,
                        deleteErrorCause = result.cause,
                    )
                }
            }
        }
    }

}

/** PIN-gated, read-only parent dashboard with gentle controls. */
@Composable
fun ParentDashboardScreen(onBack: () -> Unit, onAccountDeleted: () -> Unit) {
    val container = appContainer()
    val viewModel: ParentDashboardViewModel = screenViewModel { ParentDashboardViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val context = LocalContext.current

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        KidTopBar(
            title = str(lang, "👨‍👩‍👧 Parent Zone", "👨‍👩‍👧 पैरेंट ज़ोन", "👨‍👩‍👧 Parent Zone"),
            backContentDesc = str(lang, "Back", "वापस", "Wapas"),
            onBack = onBack,
        )

        when {
            !state.settingsLoaded -> LoadingBox(label = str(lang, "Loading…", "लोड हो रहा है…", "Load ho raha hai…"))

            state.createStage > 0 -> PinCreateSection(
                state = state,
                lang = lang,
                onDigit = viewModel::onDigit,
                onBackspace = viewModel::backspace,
                onCancel = if (state.pinSet) viewModel::cancelChangePin else null,
            )

            !state.pinSet -> PinIntro(
                lang = lang,
                onStart = { viewModel.changePin() },
            )

            !state.unlocked -> PinUnlockSection(
                state = state,
                lang = lang,
                onDigit = viewModel::onDigit,
                onBackspace = viewModel::backspace,
            )

            else -> DashboardContent(
                state = state,
                lang = lang,
                onChangePin = viewModel::changePin,
                onDeleteAccount = { viewModel.deleteAccount(context, onAccountDeleted) },
            )
        }
    }
}

// ---------------------------------------------------------------------------
// PIN sections
// ---------------------------------------------------------------------------

@Composable
private fun PinIntro(lang: Lang, onStart: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
    ) {
        Text(text = "🔒", fontSize = 54.sp)
        Text(
            text = str(lang, "Parents only!", "सिर्फ़ पैरेंट्स के लिए!", "Sirf parents ke liye!"),
            style = MaterialTheme.typography.headlineSmall,
        )
        Text(
            text = str(
                lang,
                "Create a 4-digit PIN to protect this area. Kids can't get in.",
                "इस एरिया को बचाने के लिए 4 अंक का PIN बनाएँ। बच्चे अंदर नहीं आ सकते।",
                "Is area ko bachane ke liye 4-digit PIN banaiye. Bacche andar nahi aa sakte.",
            ),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
        KidButton(text = str(lang, "Create PIN 🔐", "PIN बनाएँ 🔐", "PIN banayein 🔐"), onClick = onStart)
    }
}

@Composable
private fun PinCreateSection(
    state: ParentUiState,
    lang: Lang,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    onCancel: (() -> Unit)?,
) {
    PinEntryLayout(
        title = if (state.createStage == 1) {
            str(lang, "Enter a 4-digit PIN", "4 अंक का PIN डालें", "4-digit PIN daaliye")
        } else {
            str(lang, "Confirm your PIN", "अपना PIN दोबारा डालें", "Apna PIN dobara daaliye")
        },
        subtitle = str(lang, "Keep it safe — there's no recovery 🧠", "इसे सुरक्षित रखें - रिकवरी नहीं होती 🧠", "Ise safe rakhein — recovery nahi hoti 🧠"),
        digits = state.digits,
        errorText = when (state.errorCause) {
            "mismatch" -> str(lang, "PINs didn't match — try again", "PIN मैच नहीं हुआ - फिर कोशिश करें", "PIN match nahi hua — phir try karein")
            "save_failed" -> str(lang, "Couldn't save — please retry", "सेव नहीं हुआ - फिर कोशिश करें", "Save nahi hua — phir try karein")
            else -> null
        },
        shakeTick = state.shakeTick,
        onDigit = onDigit,
        onBackspace = onBackspace,
        trailing = onCancel?.let { cancel ->
            {
                GhostKidButton(text = str(lang, "Cancel", "रद्द करें", "Cancel"), onClick = cancel)
            }
        },
    )
}

@Composable
private fun PinUnlockSection(
    state: ParentUiState,
    lang: Lang,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
) {
    PinEntryLayout(
        title = str(lang, "Enter parent PIN", "पैरेंट PIN डालें", "Parent PIN daaliye"),
        subtitle = str(lang, "No recovery available — ask whoever set it 😊", "कोई रिकवरी नहीं - जिसने सेट किया उससे पूछें 😊", "Koi recovery nahi — jisne set kiya usse poochein 😊"),
        digits = state.digits,
        errorText = if (state.errorCause == "wrong_pin") {
            str(lang, "Wrong PIN — try again", "गलत PIN - फिर कोशिश करें", "Galat PIN — phir try karein")
        } else {
            null
        },
        shakeTick = state.shakeTick,
        onDigit = onDigit,
        onBackspace = onBackspace,
    )
}

@Composable
private fun PinEntryLayout(
    title: String,
    subtitle: String,
    digits: String,
    errorText: String?,
    shakeTick: Int,
    onDigit: (Char) -> Unit,
    onBackspace: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    val reducedMotion = collectSettings().reducedMotion
    val shakeX = remember { Animatable(0f) }
    LaunchedEffect(shakeTick) {
        if (shakeTick == 0) return@LaunchedEffect
        if (!reducedMotion) {
            listOf(-16f, 14f, -10f, 7f, -4f, 0f).forEach { offset ->
                shakeX.animateTo(offset, androidx.compose.animation.core.tween(55))
            }
        } else {
            shakeX.snapTo(0f)
        }
    }

    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(text = title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            textAlign = TextAlign.Center,
        )
        // Dots row.
        Row(modifier = Modifier.graphicsLayer { translationX = shakeX.value }, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(4) { index ->
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(
                            color = if (index < digits.length) MaterialTheme.colorScheme.primary else Color.LightGray.copy(alpha = 0.5f),
                            shape = RoundedCornerShape(9.dp),
                        ),
                )
            }
        }
        errorText?.let {
            Text(text = it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        NumPad(onDigit = onDigit, onBackspace = onBackspace)
        trailing?.invoke()
    }
}

/** Custom numpad — deliberately no system keyboard (child-proofing). */
@Composable
private fun NumPad(onDigit: (Char) -> Unit, onBackspace: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf(listOf('1', '2', '3'), listOf('4', '5', '6'), listOf('7', '8', '9')).forEach { rowDigits ->
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                rowDigits.forEach { digit ->
                    Surface(
                        onClick = { onDigit(digit) },
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(width = 78.dp, height = 58.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = digit.toString(), fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Spacer(modifier = Modifier.width(78.dp))
            Surface(
                onClick = { onDigit('0') },
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.size(width = 78.dp, height = 58.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text = "0", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                }
            }
            Surface(
                onClick = onBackspace,
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier.size(width = 78.dp, height = 58.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(text = "⌫", fontSize = 22.sp)
                }
            }
        }
    }
}


// ---------------------------------------------------------------------------
// Dashboard
// ---------------------------------------------------------------------------

@Composable
private fun DashboardContent(
    state: ParentUiState,
    lang: Lang,
    onChangePin: () -> Unit,
    onDeleteAccount: () -> Unit,
) {
    val container = appContainer()
    val avatarDefs = remember { container.contentRepository.avatars() }
    val achievementDefs = remember { try { container.contentRepository.achievements() } catch (_: Throwable) { emptyList() } }
    val child = state.childProfile
    val stats = child?.stats
    var confirmDeleteAccount by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // ---- Child identity --------------------------------------------------
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                AvatarBubble(
                    emoji = AvatarCatalog.emojiFor(avatarDefs, child?.avatarId),
                    size = 64.dp,
                    background = MaterialTheme.colorScheme.primaryContainer,
                )
                Column(modifier = Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(
                        text = child?.displayName?.ifBlank { null } ?: str(lang, "(no name yet)", "(अभी कोई नाम नहीं)", "(abhi koi naam nahi)"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = str(lang, "League", "लीग", "League") + ": " +
                            LeagueTiers.infoFor(child?.league ?: "bronze").name.get(lang) +
                            str(lang, " • Grade ", " • कक्षा ", " • Grade ") + (child?.gradeLevel ?: 3),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        // ---- Streak card -------------------------------------------------------
        Surface(shape = RoundedCornerShape(22.dp), color = KidPalette.CoralOrange.copy(alpha = 0.15f)) {
            Row(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(text = "🔥", fontSize = 34.sp)
                Column {
                    Text(
                        text = str(lang, "${child?.streakCurrent ?: 0}-day streak!", "${child?.streakCurrent ?: 0} दिन की streak!", "${child?.streakCurrent ?: 0} din ki streak!"),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = str(lang, "Longest: ${child?.streakLongest ?: 0} days", "सबसे लंबी: ${child?.streakLongest ?: 0} दिन", "Longest: ${child?.streakLongest ?: 0} din"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }

        // ---- Counts grid --------------------------------------------------------
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(str(lang, "📚 Learning totals", "📚 सीखने के आंकड़े", "📚 Learning totals"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                listOf(
                    str(lang, "Lessons", "पाठ", "Lessons") to (stats?.lessonsCompleted ?: 0),
                    str(lang, "Tests", "टेस्ट", "Tests") to (stats?.testsCompleted ?: 0),
                    str(lang, "Games", "गेम्स", "Games") to (stats?.gamesPlayed ?: 0),
                    str(lang, "Stories", "कहानियाँ", "Stories") to (stats?.storiesCompleted ?: 0),
                    str(lang, "Words", "शब्द", "Words") to (stats?.vocabLearned ?: 0),
                    str(lang, "Avg score", "औसत", "Avg score") to (stats?.avgScorePct ?: 0),
                ).chunked(3).forEach { rowItems ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        rowItems.forEach { (label, value) ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                                Text(text = "$value", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                                Text(text = label, style = MaterialTheme.typography.labelSmall, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
                Text(
                    text = "⏱️ " + str(lang, "Total learning time", "कुल सीखने का समय", "Total seekhne ka time") + ": ${(stats?.timeSpentMin ?: 0) / 60}h ${(stats?.timeSpentMin ?: 0) % 60}m",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        // ---- Weak topics ---------------------------------------------------------
        val weakTopics = state.mastery.values.filter { it.masteryPct < WEAK_PCT }.sortedBy { it.masteryPct }.take(5)
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(str(lang, "🎯 Topics needing practice (<70%)", "🎯 जिन टॉपिक्स में अभ्यास चाहिए (<70%)", "🎯 Topics needing practice (<70%)"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                if (weakTopics.isEmpty()) {
                    Text(
                        text = str(lang, "All topics look healthy so far! 🌈", "अभी सभी टॉपिक ठीक लग रहे हैं! 🌈", "Abhi sab topics theek lag rahe hain! 🌈"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    weakTopics.forEach { topic ->
                        MiniBar(label = topic.topicId.replace('_', ' '), pct = topic.masteryPct)
                    }
                    Text(
                        text = str(lang, "Tip: Revision mode fixes these gently 💪", "सुझाव: रिवीज़न मोड इन्हें धीरे-धीरे ठीक करता है 💪", "Tip: Revision mode inhe dheere-dheere fix karta hai 💪"),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                    )
                }
            }
        }

        // ---- Recent achievements strip --------------------------------------------
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(str(lang, "🏅 Recent achievements", "🏅 हाल की उपलब्धियाँ", "🏅 Recent achievements"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                val recentIds = child?.achievements.orEmpty().takeLast(6)
                if (recentIds.isEmpty()) {
                    Text(
                        text = str(lang, "None yet — they're close!", "अभी कोई नहीं - बहुत करीब हैं!", "None yet — bahut kareeb hain!"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        recentIds.forEach { id ->
                            val def = achievementDefs.firstOrNull { it.id == id }
                            Text(text = def?.emoji?.ifBlank { "🏅" } ?: "🏅", fontSize = 26.sp)
                        }
                    }
                }
            }
        }

        // ---- Controls ---------------------------------------------------------------
        Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(str(lang, "🛠️ Controls", "🛠️ नियंत्रण", "🛠️ Controls"), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                GhostKidButton(text = str(lang, "Change PIN 🔁", "PIN बदलें 🔁", "PIN badlein 🔁"), onClick = onChangePin, modifier = Modifier.fillMaxWidth())
                if (state.deleteErrorCause != null) {
                    Text(
                        text = str(lang, "Account deletion failed. Check your connection and try again.", "खाता हट नहीं सका। इंटरनेट जाँचकर फिर कोशिश करें।", "Account delete nahi hua. Connection check karke try karein."),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                GhostKidButton(
                    text = if (state.deletingAccount) {
                        str(lang, "Deleting account…", "खाता हट रहा है…", "Account delete ho raha hai…")
                    } else {
                        str(lang, "Delete account permanently", "खाता हमेशा के लिए हटाएँ", "Account hamesha ke liye delete karein")
                    },
                    onClick = { confirmDeleteAccount = true },
                    enabled = !state.deletingAccount,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        // ---- Privacy footer -------------------------------------------------------------
        Surface(shape = RoundedCornerShape(20.dp), color = KidPalette.CorrectGreen.copy(alpha = 0.12f)) {
            Text(
                text = str(
                    lang,
                    "Progress is synced with Firebase. Your display name, avatar and weekly XP may appear on the leaderboard. See Privacy Policy in Settings.",
                    "प्रगति Firebase के साथ sync होती है। नाम, avatar और साप्ताहिक XP leaderboard पर दिख सकते हैं। Settings में Privacy Policy देखें।",
                    "Progress Firebase ke saath sync hoti hai. Display name, avatar aur weekly XP leaderboard par dikh sakte hain. Settings mein Privacy Policy dekhein.",
                ),
                style = MaterialTheme.typography.labelSmall,
                modifier = Modifier.fillMaxWidth().padding(14.dp),
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
    }

    if (confirmDeleteAccount) {
        AlertDialog(
            onDismissRequest = { if (!state.deletingAccount) confirmDeleteAccount = false },
            title = {
                Text(str(lang, "Delete this account?", "यह खाता हटाएँ?", "Yeh account delete karein?"))
            },
            text = {
                Text(
                    str(
                        lang,
                        "This permanently deletes the signed-in account and its learning data. This cannot be undone.",
                        "इससे साइन-इन खाता और उसका learning data हमेशा के लिए मिट जाएगा। इसे वापस नहीं किया जा सकता।",
                        "Isse signed-in account aur learning data hamesha ke liye delete hoga. Yeh undo nahi ho sakta.",
                    ),
                )
            },
            confirmButton = {
                KidButton(
                    text = if (state.deletingAccount) {
                        str(lang, "Deleting…", "हट रहा है…", "Delete ho raha hai…")
                    } else {
                        str(lang, "Delete permanently", "हमेशा के लिए हटाएँ", "Permanently delete karein")
                    },
                    onClick = onDeleteAccount,
                    enabled = !state.deletingAccount,
                    containerColor = KidPalette.WrongRed,
                )
            },
            dismissButton = {
                GhostKidButton(
                    text = str(lang, "Cancel", "रद्द करें", "Cancel"),
                    onClick = { confirmDeleteAccount = false },
                    enabled = !state.deletingAccount,
                )
            },
        )
    }
}

private const val WEAK_PCT = 70

@Composable
private fun MiniBar(label: String, pct: Int) {
    val animated by animateFloatAsState(targetValue = pct / 100f, label = "mini")
    val barColor = when {
        pct >= 70 -> KidPalette.CorrectGreen
        pct >= 50 -> KidPalette.CoralOrange
        else -> KidPalette.WrongRed
    }
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(text = label, style = MaterialTheme.typography.labelSmall)
            Text(text = "$pct%", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
        }
        Box(modifier = Modifier.fillMaxWidth().height(8.dp).background(Color.LightGray.copy(alpha = 0.35f), RoundedCornerShape(4.dp))) {
            Box(modifier = Modifier.fillMaxWidth(animated.coerceIn(0f, 1f)).height(8.dp).background(barColor, RoundedCornerShape(4.dp)))
        }
    }
}
