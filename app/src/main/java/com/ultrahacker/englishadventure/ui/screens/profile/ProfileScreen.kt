package com.ultrahacker.englishadventure.ui.screens.profile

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.domain.LeagueTiers
import com.ultrahacker.englishadventure.ui.navigation.Routes
import com.ultrahacker.englishadventure.ui.screens.common.AvatarBubble
import com.ultrahacker.englishadventure.ui.screens.common.AvatarCatalog
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.StatPill
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class ProfileUiState(
    val loading: Boolean = true,
    val profile: UserProfile? = null,
    /** Inventory keys -> qty (used to lock shop avatars). */
    val inventory: Map<String, Int> = emptyMap(),
)

class ProfileViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(ProfileUiState())
    val state: StateFlow<ProfileUiState> = _state.asStateFlow()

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
        viewModelScope.launch {
            val uid = container.authRepository.authState.value?.uid ?: return@launch
            container.shopRepository.observeInventory(uid)
                .catch { emit(emptyMap<String, Int>()) }
                .collect { inventory ->
                    _state.value = _state.value.copy(inventory = inventory)
                }
        }
    }

    fun saveAvatar(avatarId: String) {
        val uid = container.authRepository.authState.value?.uid ?: return
        viewModelScope.launch {
            try {
                container.profileRepository.updateBasics(uid = uid, avatarId = avatarId)
            } catch (_: Throwable) {
            }
        }
    }

    fun ownsAvatar(avatarId: String): Boolean =
        avatarId in AvatarCatalog.FREE_BASE_IDS || (state.value.inventory["avatar_$avatarId"] ?: 0) > 0
}

private data class QuickTile(val route: String, val emoji: String, val en: String, val hi: String, val hinglish: String)

private val QUICK_TILES = listOf(
    QuickTile(Routes.STATS, "📊", "My Stats", "मेरे आंकड़े", "Meri Stats"),
    QuickTile(Routes.ACHIEVEMENTS, "🏅", "Achievements", "उपलब्धियाँ", "Achievements"),
    QuickTile(Routes.MY_MISTAKES, "🩹", "My Mistakes", "मेरी गलतियाँ", "Meri Galtiyan"),
    QuickTile(Routes.SHOP, "🛍️", "Star Shop", "स्टार दुकान", "Star Shop"),
    QuickTile(Routes.INVENTORY, "🎒", "Inventory", "बैग", "Bag"),
    QuickTile(Routes.SETTINGS, "⚙️", "Settings", "सेटिंग्स", "Settings"),
    QuickTile(Routes.PARENT_DASHBOARD, "👨‍👩‍👧", "Parent Zone", "पैरेंट ज़ोन", "Parent Zone"),
)

/** Kid identity hub: editable avatar, league badge, stats and quick tiles. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProfileScreen(
    onNavigate: (route: String) -> Unit,
    onSignedOut: () -> Unit,
) {
    val container = appContainer()
    val viewModel: ProfileViewModel = screenViewModel { ProfileViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    var sheetOpen by remember { mutableStateOf(false) }
    var signOutDialog by remember { mutableStateOf(false) }
    var signingOut by remember { mutableStateOf(false) }

    val avatars = remember { container.contentRepository.avatars() }
    val profile = state.profile

    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = str(lang, "👤 My Profile", "👤 मेरी प्रोफ़ाइल", "👤 Meri Profile"),
                backContentDesc = str(lang, "Back to home", "होम पर वापस", "Home par wapas"),
                onBack = { onNavigate(Routes.HOME) },
            )

            if (state.loading && profile == null) {
                LoadingBox(label = str(lang, "Loading profile…", "प्रोफ़ाइल लोड हो रही है…", "Profile load ho rahi hai…"))
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Spacer(modifier = Modifier.height(6.dp))

                    // Editable avatar.
                    Box(contentAlignment = Alignment.BottomEnd) {
                        AvatarBubble(
                            emoji = AvatarCatalog.emojiFor(avatars, profile?.avatarId),
                            size = 96.dp,
                            background = MaterialTheme.colorScheme.primaryContainer,
                        )
                        Surface(
                            onClick = { sheetOpen = true },
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primary,
                        ) {
                            Text(
                                text = "✏️",
                                fontSize = 16.sp,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            )
                        }
                    }

                    Text(
                        text = (profile?.displayName?.ifBlank { null } ?: str(lang, "Explorer", "एक्सप्लोरर", "Explorer")),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )

                    // League badge.
                    Surface(shape = RoundedCornerShape(16.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(text = "🏅", fontSize = 16.sp)
                            Text(
                                text = LeagueTiers.infoFor(profile?.league ?: LeagueTiers.BRONZE).name.get(lang),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }

                    // Stat pills.
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StatPill(
                            emoji = "🔥",
                            value = profile?.streakCurrent ?: 0,
                            label = "",
                            animate = !settings.reducedMotion,
                            containerColor = com.ultrahacker.englishadventure.ui.theme.KidPalette.CoralOrange.copy(alpha = 0.2f),
                            modifier = Modifier.weight(1f),
                        )
                        StatPill(
                            emoji = "🏆",
                            value = profile?.streakLongest ?: 0,
                            label = "",
                            animate = !settings.reducedMotion,
                            containerColor = com.ultrahacker.englishadventure.ui.theme.KidPalette.StarGold.copy(alpha = 0.25f),
                            modifier = Modifier.weight(1f),
                        )
                        StatPill(
                            emoji = "⭐",
                            value = profile?.stars ?: 0,
                            label = "",
                            animate = !settings.reducedMotion,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        StatPill(
                            emoji = "⚡",
                            value = profile?.xpTotal ?: 0,
                            label = "",
                            animate = !settings.reducedMotion,
                            containerColor = com.ultrahacker.englishadventure.ui.theme.KidPalette.SkyBlue.copy(alpha = 0.22f),
                            modifier = Modifier.weight(1f),
                        )
                    }

                    // Quick tiles.
                    QUICK_TILES.chunked(2).forEach { rowTiles ->
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            rowTiles.forEach { tile ->
                                QuickTileCard(tile = tile, lang = lang, onClick = { onNavigate(tile.route) }, modifier = Modifier.weight(1f))
                            }
                            if (rowTiles.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    GhostKidButton(
                        text = str(lang, "Sign out 🚪", "साइन आउट 🚪", "Sign out 🚪"),
                        enabled = !signingOut,
                        onClick = { signOutDialog = true },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text(
                        text = str(
                            lang,
                            "Keep learning, superstar! 🌟",
                            "सीखते रहो, सुपरस्टार! 🌟",
                            "Seekhte raho, superstar! 🌟",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                }
            }
        }

        // ---- avatar picker bottom sheet -------------------------------------
        if (sheetOpen) {
            ModalBottomSheet(onDismissRequest = { sheetOpen = false }) {
                Column(modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)) {
                    Text(
                        text = str(lang, "Pick your buddy!", "अपना दोस्त चुनो!", "Apna dost chuno!"),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    avatars.chunked(4).forEach { rowAvatars ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            rowAvatars.forEach { avatarDef ->
                                val owned = viewModel.ownsAvatar(avatarDef.id)
                                val equipped = profile?.avatarId == avatarDef.id
                                Surface(
                                    onClick = {
                                        when {
                                            equipped -> sheetOpen = false
                                            owned -> viewModel.saveAvatar(avatarDef.id)
                                        }
                                    },
                                    shape = RoundedCornerShape(18.dp),
                                    color = when {
                                        equipped -> MaterialTheme.colorScheme.primaryContainer
                                        owned -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                                        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                                    },
                                    modifier = Modifier.weight(1f).height(84.dp),
                                ) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center,
                                    ) {
                                        Text(text = if (owned) avatarDef.emoji else "🔒", fontSize = 30.sp)
                                        if (equipped) {
                                            Text(text = str(lang, "Wearing ✓", "पहना हुआ ✓", "Pehna hua ✓"), fontSize = 10.sp)
                                        } else if (!owned) {
                                            Text(text = "🛍️", fontSize = 11.sp)
                                        }
                                    }
                                }
                            }
                            repeat(4 - rowAvatars.size) { Spacer(modifier = Modifier.weight(1f)) }
                        }
                    }
                    Text(
                        text = str(
                            lang,
                            "Locked buddies live in the Star Shop 🛍️",
                            "लॉक दोस्त स्टार दुकान में मिलेंगे 🛍️",
                            "Locked buddies Star Shop mein milenge 🛍️",
                        ),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
                        modifier = Modifier.padding(vertical = 10.dp),
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                }
            }
        }

        // ---- sign-out confirm -------------------------------------------------
        if (signOutDialog) {
            AlertDialog(
                onDismissRequest = { signOutDialog = false },
                title = { Text(str(lang, "Sign out?", "साइन आउट करें?", "Sign out karein?")) },
                text = {
                    Text(
                        str(
                            lang,
                            "Your adventure progress is saved on your account.",
                            "आपकी प्रगति आपके खाते पर सुरक्षित है।",
                            "Aapki progress aapke account par safe hai.",
                        ),
                    )
                },
                confirmButton = {
                    com.ultrahacker.englishadventure.ui.screens.common.KidButton(
                        text = str(lang, "Yes, sign out", "हाँ, साइन आउट", "Haan, sign out"),
                        containerColor = com.ultrahacker.englishadventure.ui.theme.KidPalette.WrongRed,
                        onClick = {
                            signingOut = true
                            signOutDialog = false
                            scope.launch {
                                runCatching { container.authRepository.signOut(context) }
                                signingOut = false
                                onSignedOut()
                            }
                        },
                    )
                },
                dismissButton = {
                    GhostKidButton(
                        text = str(lang, "Stay 👋", "यहीं रहो 👋", "Yahin raho 👋"),
                        onClick = { signOutDialog = false },
                    )
                },
            )
        }
    }
}

@Composable
private fun QuickTileCard(tile: QuickTile, lang: Lang, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
        modifier = modifier.height(96.dp),
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = tile.emoji, fontSize = 28.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = str(lang, tile.en, tile.hi, tile.hinglish),
                style = MaterialTheme.typography.labelLarge,
                textAlign = TextAlign.Center,
            )
        }
    }
}
