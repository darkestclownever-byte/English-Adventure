package com.ultrahacker.englishadventure.ui.screens.shop

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.model.ShopItemDef
import com.ultrahacker.englishadventure.ui.screens.common.ConfettiOverlay
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import com.ultrahacker.englishadventure.ui.theme.KidPalette
import kotlinx.coroutines.delay

/** Star shop with hint/avatar/pet sections and kid-friendly failure copy. */
@Composable
fun ShopScreen(onBack: () -> Unit) {
    val container = appContainer()
    val viewModel: ShopViewModel = screenViewModel { ShopViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang
    val reducedMotion = settings.reducedMotion

    var confettiTick by remember { mutableIntStateOf(0) }
    var toast by remember { mutableStateOf<String?>(null) }
    var showNeedStars by remember { mutableStateOf(false) }
    var busyItemId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(toast) {
        if (toast != null) {
            delay(2200)
            toast = null
        }
    }

    fun handleBuyResult(item: ShopItemDef, cause: String?) {
        busyItemId = null
        when {
            cause == null -> {
                confettiTick++
                toast = "🎒 " + str(lang, "Added:", "मिल गया:", "Added:") + " ${item.name.get(lang)}"
            }
            cause == "not_enough_stars" -> showNeedStars = true
        }
    }

    val defs = remember { viewModel.defs() }
    val hints = defs.filter { it.type == "hint_pack" }
    val avatars = defs.filter { it.type == "avatar" }
    val pets = defs.filter { it.type == "pet" }

    Box(modifier = Modifier.fillMaxSize()) {
        KidGradientBackground(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.fillMaxSize()) {
                KidTopBar(
                    title = str(lang, "🛍️ Star Shop", "🛍️ स्टार दुकान", "🛍️ Star Shop"),
                    backContentDesc = str(lang, "Back", "वापस", "Wapas"),
                    onBack = onBack,
                )

                // Balance pill.
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.Center) {
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(text = "⭐", fontSize = 20.sp)
                            Text(
                                text = "${state.profile?.stars ?: 0}",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }
                }

                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    item(key = "hints_header") { SectionHeader(emoji = "💡", title = str(lang, "Hints", "संकेत", "Hints")) }
                    items(hints, key = { it.id }) { item ->
                        ShopRow(
                            item = item,
                            ownedQty = state.inventory[item.id] ?: 0,
                            stars = state.profile?.stars ?: 0,
                            lang = lang,
                            busy = busyItemId == item.id,
                            onBuy = {
                                busyItemId = item.id
                                viewModel.buy(item) { cause -> handleBuyResult(item, cause) }
                            },
                        )
                    }
                    item(key = "avatars_header") { SectionHeader(emoji = "🐼", title = str(lang, "Avatars", "अवतार", "Avatars")) }
                    items(avatars, key = { it.id }) { item ->
                        ShopRow(
                            item = item,
                            ownedQty = state.inventory[item.id] ?: 0,
                            stars = state.profile?.stars ?: 0,
                            lang = lang,
                            busy = busyItemId == item.id,
                            onBuy = {
                                busyItemId = item.id
                                viewModel.buy(item) { cause -> handleBuyResult(item, cause) }
                            },
                        )
                    }
                    item(key = "pets_header") { SectionHeader(emoji = "🦜", title = str(lang, "Pets", "पालतू दोस्त", "Pets")) }
                    items(pets, key = { it.id }) { item ->
                        ShopRow(
                            item = item,
                            ownedQty = state.inventory[item.id] ?: 0,
                            stars = state.profile?.stars ?: 0,
                            lang = lang,
                            busy = busyItemId == item.id,
                            onBuy = {
                                busyItemId = item.id
                                viewModel.buy(item) { cause -> handleBuyResult(item, cause) }
                            },
                        )
                    }
                    item(key = "footer") {
                        Text(
                            text = str(
                                lang,
                                "Games give bonus stars every day — earn and shop! ⭐",
                                "गेम्स हर दिन बोनस सितारे देते हैं - कमाओ और खरीदो! ⭐",
                                "Games har din bonus stars dete hain — kamao aur kharido! ⭐",
                            ),
                            style = MaterialTheme.typography.labelMedium,
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                        )
                    }
                }
            }

            toast?.let { message ->
                Box(modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp)) {
                    Surface(shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.inverseSurface) {
                        Text(
                            text = message,
                            color = MaterialTheme.colorScheme.inverseOnSurface,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }

        ConfettiOverlay(trigger = confettiTick, enabled = !reducedMotion)
    }

    if (showNeedStars) {
        AlertDialog(
            onDismissRequest = { showNeedStars = false },
            title = { Text(str(lang, "Thode aur stars chahiye! ⭐", "थोड़े और सितारे चाहिए! ⭐", "Thode aur stars chahiye! ⭐")) },
            text = {
                Text(
                    str(
                        lang,
                        "Games khelo, stars kamao! Word Catcher aur Grammar Battle roz bonus stars dete hain 🎮",
                        "गेम्स खेलो, सितारे कमाओ! Word Catcher और Grammar Battle रोज़ बोनस सितारे देते हैं 🎮",
                        "Games khelo, stars kamao! Word Catcher aur Grammar Battle roz bonus stars dete hain 🎮",
                    ),
                )
            },
            confirmButton = {
                KidButton(text = str(lang, "Theek hai! 👍", "ठीक है! 👍", "Theek hai! 👍"), onClick = { showNeedStars = false })
            },
        )
    }
}

@Composable
private fun SectionHeader(emoji: String, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(text = emoji, fontSize = 22.sp)
        Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ShopRow(
    item: ShopItemDef,
    ownedQty: Int,
    stars: Int,
    lang: Lang,
    busy: Boolean,
    onBuy: () -> Unit,
) {
    val owned = ownedQty > 0
    val affordable = stars >= item.priceStars
    val oneTimeOwned = owned && item.type != "hint_pack"
    Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
        Row(modifier = Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text = item.emoji.ifBlank { "🎁" }, fontSize = 36.sp)
            Column(
                modifier = Modifier.weight(1f).padding(horizontal = 12.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(text = item.name.get(lang), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                when {
                    oneTimeOwned -> Text(
                        text = str(lang, "Owned ✓", "आपके पास है ✓", "Owned ✓"),
                        color = KidPalette.CorrectGreen,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    owned -> Text(
                        text = str(lang, "You have ×$ownedQty", "आपके पास ×$ownedQty", "Aapke paas ×$ownedQty"),
                        color = KidPalette.CorrectGreen,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }
            if (oneTimeOwned) {
                Text(text = "✓", fontSize = 24.sp, color = KidPalette.CorrectGreen, fontWeight = FontWeight.Bold)
            } else {
                KidButton(
                    text = "⭐ ${item.priceStars}",
                    enabled = affordable && !busy,
                    onClick = onBuy,
                    containerColor = if (affordable) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = if (affordable) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
