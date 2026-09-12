package com.ultrahacker.englishadventure.ui.screens.profile

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.AchievementDef
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.screens.common.ConfettiOverlay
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
import kotlinx.coroutines.launch

data class AchievementsUiState(
    val loading: Boolean = true,
    val profile: UserProfile? = null,
    val defs: List<AchievementDef> = emptyList(),
    /** Ids unlocked by the automatic check on open (drives celebration banner). */
    val newlyUnlockedIds: List<String> = emptyList(),
)

class AchievementsViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(AchievementsUiState())
    val state: StateFlow<AchievementsUiState> = _state.asStateFlow()

    /** Guards the one-time auto evaluation per fresh profile snapshot. */
    private var evaluatedForAchievements: Set<String>? = null

    init {
        viewModelScope.launch {
            _state.value = _state.value.copy(defs = try {
                container.achievementRepository.loadDefs()
            } catch (_: Throwable) {
                emptyList()
            })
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

    /**
     * Best-effort unlock evaluation on open; grants star rewards for anything
     * newly satisfied and surfaces a celebration banner.
     */
    fun evaluateOnOpen() {
        val profile = _state.value.profile ?: return
        if (evaluatedForAchievements == profile.achievements.toSet()) return
        evaluatedForAchievements = profile.achievements.toSet()
        viewModelScope.launch {
            val unlockedIds = try {
                container.achievementRepository.unlockNew(profile)
            } catch (_: Throwable) {
                emptyList()
            }
            if (unlockedIds.isNotEmpty()) {
                // Star rewards are granted by the caller (per AchievementRepository contract).
                val totalStars = _state.value.defs
                    .filter { it.id in unlockedIds }
                    .sumOf { it.starsReward }
                if (totalStars > 0) {
                    runCatching {
                        container.profileRepository.bumpStats(uid = profile.uid, starsDelta = totalStars)
                    }
                }
                _state.value = _state.value.copy(newlyUnlockedIds = unlockedIds)
            }
        }
    }

    fun dismissCelebration() {
        _state.value = _state.value.copy(newlyUnlockedIds = emptyList())
    }
}

/** Client mirror of AchievementRepository.isSatisfied for progress bars. */
private fun achievementValue(def: AchievementDef, profile: UserProfile?): Int {
    if (profile == null) return 0
    return when (def.conditionType) {
        "lessons_completed" -> profile.stats.lessonsCompleted
        "streak_days" -> profile.streakCurrent
        "xp_total" -> profile.xpTotal
        "perfect_tests" -> profile.stats.testsCompleted
        "games_played" -> profile.stats.gamesPlayed
        "stories_completed" -> profile.stats.storiesCompleted
        "vocab_learned" -> profile.stats.vocabLearned
        else -> 0
    }
}

/** Trophy cabinet: unlocked gold cards + locked progress cards. */
@Composable
fun AchievementsScreen(onBack: () -> Unit) {
    val container = appContainer()
    val viewModel: AchievementsViewModel = screenViewModel { AchievementsViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val reducedMotion = settings.reducedMotion

    var confettiTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(state.profile?.achievements) {
        viewModel.evaluateOnOpen()
    }
    LaunchedEffect(state.newlyUnlockedIds) {
        if (state.newlyUnlockedIds.isNotEmpty() && !reducedMotion) confettiTick++
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = str(lang, "🏅 Achievements", "🏅 उपलब्धियाँ", "🏅 Achievements"),
                backContentDesc = str(lang, "Back to profile", "प्रोफ़ाइल पर वापस", "Profile par wapas"),
                onBack = onBack,
            )

            if (state.loading && state.profile == null) {
                LoadingBox(label = str(lang, "Polishing trophies…", "ट्रॉफ़ी चमकाई जा रही हैं…", "Trophy chamkai ja rahi hain…"))
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (state.newlyUnlockedIds.isNotEmpty()) {
                        item {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = KidPalette.StarGold.copy(alpha = 0.35f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text(text = "🎉", fontSize = 26.sp)
                                    Text(
                                        text = str(
                                            lang,
                                            "New achievement${if (state.newlyUnlockedIds.size > 1) "s" else ""} unlocked! +⭐",
                                            "नई उपलब्धि मिली! +⭐",
                                            "Naya achievement mila! +⭐",
                                        ),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButtonDismiss(onClick = viewModel::dismissCelebration)
                                }
                            }
                        }
                    }
                    items(state.defs, key = { it.id }) { def ->
                        val unlocked = state.profile != null && def.id in (state.profile?.achievements ?: emptyList())
                        AchievementCard(def = def, unlocked = unlocked, profile = state.profile, lang = lang)
                    }
                    item { Spacer(modifier = Modifier.height(20.dp)) }
                }
            }
        }
        ConfettiOverlay(trigger = confettiTick, enabled = !reducedMotion)
    }
}

@Composable
private fun TextButtonDismiss(onClick: () -> Unit) {
    androidx.compose.material3.TextButton(onClick = onClick) {
        Text(text = "✕")
    }
}

@Composable
private fun AchievementCard(
    def: AchievementDef,
    unlocked: Boolean,
    profile: UserProfile?,
    lang: Lang,
) {
    val value = achievementValue(def, profile)
    val fraction = if (def.threshold <= 0) 1f else (value.toFloat() / def.threshold).coerceIn(0f, 1f)
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (unlocked) KidPalette.StarGold.copy(alpha = 0.28f) else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        border = if (!unlocked) androidx.compose.foundation.BorderStroke(1.dp, Color.LightGray) else null,
        modifier = Modifier.fillMaxWidth().alpha(if (unlocked) 1f else 0.82f),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(text = if (unlocked) def.emoji.ifBlank { "🏆" } else "🔒", fontSize = 34.sp)
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = def.title.get(lang),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        if (unlocked) Text(text = "✨", fontSize = 13.sp)
                    }
                    Text(
                        text = def.description.get(lang),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    )
                }
                Text(text = "⭐${def.starsReward}", style = MaterialTheme.typography.labelMedium)
            }
            if (!unlocked) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.weight(1f).height(8.dp),
                        color = KidPalette.SkyBlue,
                    )
                    Text(
                        text = "$value/${def.threshold}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            } else {
                Text(
                    text = str(lang, "Unlocked!", "अनलॉक हुआ!", "Unlock ho gaya!"),
                    style = MaterialTheme.typography.labelMedium,
                    color = KidPalette.CorrectGreen,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}
