package com.ultrahacker.englishadventure.ui.screens.leaderboard

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.firestore.DocumentSnapshot
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.core.util.currentWeekId
import com.ultrahacker.englishadventure.data.model.LeaderboardEntry
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.screens.common.AvatarBubble
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class LeaderboardTab { WEEKLY, LEAGUE }

data class LeaderboardUiState(
    val tab: LeaderboardTab = LeaderboardTab.WEEKLY,
    val loading: Boolean = true,
    val loadingMore: Boolean = false,
    /** Coarse machine cause; UI maps it to friendly copy (null = fine). */
    val errorCause: String? = null,
    val entries: List<LeaderboardEntry> = emptyList(),
    val hasMore: Boolean = false,
    val myUid: String = "",
    val profile: UserProfile? = null,
)

class LeaderboardViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(LeaderboardUiState())
    val state: StateFlow<LeaderboardUiState> = _state.asStateFlow()

    private var cursor: DocumentSnapshot? = null

    init {
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid
            if (uid == null) {
                _state.value = _state.value.copy(loading = false)
                return@launch
            }
            _state.value = _state.value.copy(myUid = uid)
            var name = ""
            var avatarId = "fox"
            try {
                container.profileRepository.observeProfile(uid).first()?.let { profile ->
                    name = profile.displayName
                    avatarId = profile.avatarId.ifBlank { "fox" }
                    _state.value = _state.value.copy(profile = profile)
                }
            } catch (_: Throwable) {
            }
            // Refresh my row so today's XP shows even before the next attempt.
            runCatching {
                container.leaderboardRepository.upsertMyEntry(
                    uid = uid,
                    name = name.ifBlank { "Explorer" },
                    avatarId = avatarId,
                    weeklyXpDelta = 0,
                )
            }
            loadFirstPage()
        }
    }

    fun selectTab(tab: LeaderboardTab) {
        _state.value = _state.value.copy(tab = tab)
    }

    fun retry() {
        cursor = null
        _state.value = _state.value.copy(errorCause = null, entries = emptyList(), hasMore = false)
        fetchPage(reset = true)
    }

    fun loadFirstPage() {
        cursor = null
        fetchPage(reset = true)
    }

    fun loadNextPage() {
        if (_state.value.loadingMore) return
        fetchPage(reset = false)
    }

    private fun fetchPage(reset: Boolean) {
        viewModelScope.launch {
            _state.value = _state.value.copy(loadingMore = !reset)
            val result = container.leaderboardRepository.weeklyBoard(
                weekId = currentWeekId(),
                pageSize = PAGE_SIZE,
                startAfter = if (reset) null else cursor,
            )
            when (result) {
                is com.ultrahacker.englishadventure.data.repo.RepoResult.Success -> {
                    val pageEntries = result.data.first
                    val pageCursor = result.data.second
                    cursor = pageCursor
                    _state.value = _state.value.copy(
                        loading = false,
                        loadingMore = false,
                        errorCause = null,
                        entries = if (reset) {
                            pageEntries
                        } else {
                            (_state.value.entries + pageEntries).distinctBy { it.uid }
                        },
                        hasMore = pageCursor != null,
                    )
                }
                is com.ultrahacker.englishadventure.data.repo.RepoResult.Error -> {
                    _state.value = _state.value.copy(
                        loading = false,
                        loadingMore = false,
                        errorCause = result.cause,
                    )
                }
            }
        }
    }

    private companion object {
        const val PAGE_SIZE = 20
    }
}

/** Weekly XP race + inline league ladder tab (the LEAGUE route wraps this content). */
@Composable
fun LeaderboardScreen(
    onBack: () -> Unit,
    initialTab: LeaderboardTab = LeaderboardTab.WEEKLY,
) {
    val container = appContainer()
    val viewModel: LeaderboardViewModel = screenViewModel { LeaderboardViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    LaunchedEffect(Unit) {
        viewModel.selectTab(initialTab)
    }

    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = str(lang, "🏆 Leaderboard", "🏆 लीडरबोर्ड", "🏆 Leaderboard"),
                backContentDesc = str(lang, "Back", "वापस", "Wapas"),
                onBack = onBack,
            )

            TabRow(selected = state.tab, lang = lang, onSelect = viewModel::selectTab)

            when (state.tab) {
                LeaderboardTab.LEAGUE -> LeagueContent(profile = state.profile, lang = lang)
                LeaderboardTab.WEEKLY -> WeeklyBoard(
                    state = state,
                    lang = lang,
                    onLoadMore = viewModel::loadNextPage,
                    onRetry = viewModel::retry,
                )
            }
        }
    }
}

/** Thin wrapper keeping the standalone LEAGUE route working. */
@Composable
fun LeagueRoute(onBack: () -> Unit) {
    LeaderboardScreen(onBack = onBack, initialTab = LeaderboardTab.LEAGUE)
}

@Composable
private fun TabRow(selected: LeaderboardTab, lang: Lang, onSelect: (LeaderboardTab) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        TabPill(
            label = str(lang, "Weekly ⚡", "साप्ताहिक ⚡", "Weekly ⚡"),
            selected = selected == LeaderboardTab.WEEKLY,
            onClick = { onSelect(LeaderboardTab.WEEKLY) },
            modifier = Modifier.weight(1f),
        )
        TabPill(
            label = str(lang, "League 🏅", "लीग 🏅", "League 🏅"),
            selected = selected == LeaderboardTab.LEAGUE,
            onClick = { onSelect(LeaderboardTab.LEAGUE) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun TabPill(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
        modifier = modifier.height(48.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun WeeklyBoard(
    state: LeaderboardUiState,
    lang: Lang,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
) {
    when {
        state.errorCause != null && state.entries.isEmpty() -> Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Text(text = "📡", fontSize = 48.sp)
            Text(
                text = str(lang, "The board flew away! Check internet 🌐", "बोर्ड उड़ गया! इंटरनेट जाँचो 🌐", "Board ud gaya! Internet check karo 🌐"),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
            GhostKidButton(text = str(lang, "Try again 🔄", "फिर कोशिश करो 🔄", "Phir try karo 🔄"), onClick = onRetry)
        }

        state.loading -> LoadingBox(label = str(lang, "Loading champions…", "चैंपियन लोड हो रहे हैं…", "Champions load ho rahe hain…"))

        state.entries.isEmpty() -> Column(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Text(text = "🚀", fontSize = 52.sp)
            Text(
                text = str(
                    lang,
                    "The board is empty — be the first star this week!",
                    "बोर्ड खाली है - इस हफ़्ते के पहले स्टार बनो!",
                    "Board khaali hai — is hafte ke pehle star bano!",
                ),
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
        }

        else -> WeeklyEntries(state = state, lang = lang, onLoadMore = onLoadMore)
    }
}

@Composable
private fun WeeklyEntries(state: LeaderboardUiState, lang: Lang, onLoadMore: () -> Unit) {
    val avatarEmojis = rememberAvatarEmojis()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (state.entries.isNotEmpty()) {
            item { Podium(entries = state.entries.take(3), emojis = avatarEmojis) }
        }

        val myIndex = state.entries.indexOfFirst { it.uid == state.myUid }
        val mine = state.entries.getOrNull(myIndex)
        if (mine != null) {
            item(key = "me") {
                EntryRow(
                    entry = mine,
                    displayRank = mine.rank.takeIf { it > 0 } ?: (myIndex + 1),
                    emoji = avatarEmojis[mine.avatarId] ?: "🦊",
                    highlight = true,
                    isMe = true,
                    lang = lang,
                )
            }
        } else if (state.hasMore) {
            item {
                Text(
                    text = str(lang, "Load more to find your rank! 🔍", "अपनी रैंक ढूँढ़ने के लिए और लोड करो! 🔍", "Apni rank dhoondhne ke liye aur load karo! 🔍"),
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }

        itemsIndexed(state.entries, key = { _, entry -> entry.uid }) { index, entry ->
            // Podium members are already shown above; my row gets its own card.
            if (entry.uid == state.myUid) return@itemsIndexed
            if (index < 3) return@itemsIndexed
            EntryRow(
                entry = entry,
                displayRank = entry.rank.takeIf { it > 0 } ?: (index + 1),
                emoji = avatarEmojis[entry.avatarId] ?: "🦊",
                highlight = false,
                isMe = false,
                lang = lang,
            )
        }

        if (state.hasMore) {
            item {
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    GhostKidButton(
                        text = if (state.loadingMore) "…" else str(lang, "Load more ⬇️", "और दिखाओ ⬇️", "Aur dikhao ⬇️"),
                        enabled = !state.loadingMore,
                        onClick = onLoadMore,
                    )
                }
            }
        }
        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

@Composable
private fun Podium(entries: List<LeaderboardEntry>, emojis: Map<String, String>) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        PodiumSpot(entry = entries.getOrNull(1), medal = "🥈", baseHeight = 36.dp, emojis = emojis, modifier = Modifier.weight(1f))
        PodiumSpot(entry = entries.getOrNull(0), medal = "🥇", baseHeight = 52.dp, emojis = emojis, modifier = Modifier.weight(1f))
        PodiumSpot(entry = entries.getOrNull(2), medal = "🥉", baseHeight = 30.dp, emojis = emojis, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun PodiumSpot(
    entry: LeaderboardEntry?,
    medal: String,
    baseHeight: Dp,
    emojis: Map<String, String>,
    modifier: Modifier = Modifier,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier,
    ) {
        Text(text = medal, fontSize = 26.sp)
        if (entry != null) {
            AvatarBubble(emoji = emojis[entry.avatarId] ?: "🦊", size = 46.dp)
            Text(
                text = entry.name.ifBlank { "Explorer" },
                style = MaterialTheme.typography.labelMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(text = "${entry.weeklyXp} ⚡", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(baseHeight)
                .clip(RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
        )
    }
}

@Composable
private fun EntryRow(
    entry: LeaderboardEntry,
    displayRank: Int,
    emoji: String,
    highlight: Boolean,
    isMe: Boolean,
    lang: Lang,
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (highlight) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        border = if (highlight) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "#$displayRank",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.widthIn(min = 44.dp),
            )
            AvatarBubble(emoji = emoji, size = 40.dp, background = MaterialTheme.colorScheme.secondaryContainer)
            Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.name.ifBlank { "Explorer" } +
                            if (isMe) " (" + str(lang, "you", "तुम", "tum") + ")" else "",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${entry.weeklyXp} ⚡ XP",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                    )
                }
                // Transparent honesty: bots wear a tiny robot badge.
                if (entry.isBot) {
                    Text(text = "🤖", fontSize = 13.sp)
                }
            }
        }
    }
}

@Composable
private fun rememberAvatarEmojis(): Map<String, String> {
    val container = appContainer()
    return remember { container.contentRepository.avatars().associate { it.id to it.emoji } }
}
