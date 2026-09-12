package com.ultrahacker.englishadventure.ui.screens.shop

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.AvatarDef
import com.ultrahacker.englishadventure.data.model.ShopItemDef
import com.ultrahacker.englishadventure.data.model.UserProfile
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.screens.common.AvatarBubble
import com.ultrahacker.englishadventure.ui.screens.common.AvatarCatalog
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.launch

data class InventoryUiState(
    val loading: Boolean = true,
    val profile: UserProfile? = null,
    /** itemId -> owned quantity. */
    val inventory: Map<String, Int> = emptyMap(),
)

class InventoryViewModel(private val container: AppContainer) : ViewModel() {

    private val _state = MutableStateFlow(InventoryUiState())
    val state: StateFlow<InventoryUiState> = _state.asStateFlow()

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

    fun defs(): List<ShopItemDef> =
        try {
            container.shopRepository.defs()
        } catch (_: Throwable) {
            emptyList()
        }

    fun avatars(): List<AvatarDef> =
        try {
            container.contentRepository.avatars()
        } catch (_: Throwable) {
            emptyList()
        }

    fun equipAvatar(avatarId: String) {
        val uid = container.authRepository.authState.value?.uid ?: return
        viewModelScope.launch {
            try {
                container.profileRepository.updateBasics(uid = uid, avatarId = avatarId)
            } catch (_: Throwable) {
            }
        }
    }
}

/** The kid's bag: hint pack quantities, equippable avatars, pet companions. */
@Composable
fun InventoryScreen(onBack: () -> Unit, onGoShop: () -> Unit) {
    val container = appContainer()
    val viewModel: InventoryViewModel = screenViewModel { InventoryViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    val allDefs = remember { viewModel.defs() }
    val avatars = remember { viewModel.avatars() }
    val hintPacks = allDefs.filter { it.type == "hint_pack" && (state.inventory[it.id] ?: 0) > 0 }
    val pets = allDefs.filter { it.type == "pet" && (state.inventory[it.id] ?: 0) > 0 }
    val equippedId = state.profile?.avatarId ?: "fox"

    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = str(lang, "🎒 My Bag", "🎒 मेरा बैग", "🎒 Mera Bag"),
                backContentDesc = str(lang, "Back", "वापस", "Wapas"),
                onBack = onBack,
            )

            when {
                state.loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {}

                state.inventory.isEmpty() -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier.padding(24.dp),
                    ) {
                        Text(text = "🎒", fontSize = 54.sp)
                        Text(
                            text = str(
                                lang,
                                "Your bag is empty! Get magic from the Shop!",
                                "आपका बैग खाली है! दुकान से जादू लो!",
                                "Bag khaali hai! Shop se jaadu lo!",
                            ),
                            style = MaterialTheme.typography.titleMedium,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        )
                        KidButton(
                            text = str(lang, "Go to Shop 🛍️", "दुकान जाओ 🛍️", "Shop chalo 🛍️"),
                            onClick = onGoShop,
                        )
                    }
                }

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    if (hintPacks.isNotEmpty()) {
                        item(key = "hints_header") {
                            SectionTitle(str(lang, "💡 Hint Packs", "💡 हिंट पैक", "💡 Hint Packs"))
                        }
                        items(hintPacks, key = { it.id }) { item ->
                            Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
                                Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(text = item.emoji.ifBlank { "💡" }, fontSize = 32.sp)
                                    Text(
                                        text = item.name.get(lang),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                                    )
                                    Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.primaryContainer) {
                                        Text(
                                            text = "×${state.inventory[item.id] ?: 0}",
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "avatars_header") {
                        SectionTitle(str(lang, "🐼 Buddies — tap to wear!", "🐼 दोस्त — पहनने के लिए टैप करो!", "🐼 Buddies — pehenne ke liye tap karo!"))
                    }
                    items(avatars, key = { it.id }) { avatarDef ->
                        val owned = avatarDef.id in AvatarCatalog.FREE_BASE_IDS ||
                            (state.inventory["avatar_${avatarDef.id}"] ?: 0) > 0
                        val equipped = equippedId == avatarDef.id
                        Surface(
                            onClick = { if (owned && !equipped) viewModel.equipAvatar(avatarDef.id) },
                            enabled = owned,
                            shape = RoundedCornerShape(20.dp),
                            color = if (equipped) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            border = if (owned && !equipped) BorderStroke(2.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)) else null,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                if (owned) {
                                    AvatarBubble(emoji = avatarDef.emoji, size = 48.dp)
                                } else {
                                    AvatarBubble(emoji = "🔒", size = 48.dp, background = MaterialTheme.colorScheme.surfaceVariant)
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = avatarDef.name.get(lang),
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        text = when {
                                            equipped -> str(lang, "Wearing now ✓", "अभी पहना हुआ ✓", "Abhi pehna hua ✓")
                                            owned -> str(lang, "Tap to wear", "पहनने के लिए टैप करो", "Pehne ke liye tap karo")
                                            else -> str(lang, "Buy in the Star Shop 🛍️", "स्टार दुकान में खरीदो 🛍️", "Star Shop mein kharido 🛍️")
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                                    )
                                }
                                if (equipped) {
                                    Text(text = "✓", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }

                    if (pets.isNotEmpty()) {
                        item(key = "pets_header") {
                            SectionTitle(str(lang, "🦜 My Pets (just vibes!)", "🦜 मेरे पालतू (मस्ती के लिए!)", "🦜 Mere pets (bas vibes!)"))
                        }
                        item(key = "pets_row") {
                            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                pets.forEach { pet ->
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        AvatarBubble(emoji = pet.emoji.ifBlank { "🐾" }, size = 56.dp)
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = pet.name.get(lang),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item(key = "footer_spacer") { Spacer(modifier = Modifier.height(20.dp)) }
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(title: String) {
    Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}
