package com.ultrahacker.englishadventure.ui.screens.map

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.englishadventure.ui.screens.common.AvatarBubble
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.parseHexColor
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str

/**
 * Vertical winding world map. Unlocked worlds tap through to their level list;
 * locked ones show a friendly reason under a 🔒 overlay.
 */
@Composable
fun AdventureMapScreen(
    onOpenWorld: (worldId: String) -> Unit,
    onBack: () -> Unit,
) {
    val container = appContainer()
    val viewModel: MapViewModel = screenViewModel { MapViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        KidTopBar(
            title = str(lang, "Adventure Map 🗺️", "एडवेंचर मैप 🗺️", "Adventure Map 🗺️"),
            backContentDesc = str(lang, "Go back", "वापस जाओ", "Wapas jao"),
            onBack = onBack,
        )
        if (state.loading) {
            LoadingBox(label = str(lang, "Loading worlds…", "दुनिया लोड हो रही है…", "Duniya load ho rahi hai…"))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 18.dp, end = 18.dp, bottom = 28.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(state.worlds.size) { index ->
                    val card = state.worlds[index]
                    // Winding path: alternate horizontal offsets.
                    val winding = if (index % 2 == 0) 0.dp else 44.dp
                    Box(modifier = Modifier.fillMaxWidth().padding(start = winding)) {
                        WorldCard(
                            card = card,
                            lang = lang,
                            onClick = { if (card.unlocked) onOpenWorld(card.world.id) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WorldCard(card: WorldCardUi, lang: com.ultrahacker.englishadventure.core.util.Lang, onClick: () -> Unit) {
    val color = parseHexColor(card.world.colorHex)
    Surface(
        onClick = onClick,
        enabled = card.unlocked,
        shape = RoundedCornerShape(26.dp),
        color = color.copy(alpha = 0.85f),
        modifier = Modifier.width(264.dp),
    ) {
        Box {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                AvatarBubble(emoji = card.world.emoji.ifBlank { "🌍" }, size = 58.dp, background = Color.White.copy(alpha = 0.75f))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.weight(1f)) {
                    Text(
                        text = card.world.title.get(lang),
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                    )
                    if (card.levelsTotal > 0) {
                        LinearProgressIndicator(
                            progress = {
                                if (card.levelsTotal == 0) 0f else card.levelsDone.toFloat() / card.levelsTotal
                            },
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.35f),
                            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)),
                        )
                        Text(
                            text = "${card.levelsDone}/${card.levelsTotal} " + str(lang, "levels", "लेवल", "levels"),
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.95f),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }

            if (!card.unlocked) {
                // Friendly lock overlay with the reason.
                Surface(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                    shape = RoundedCornerShape(26.dp),
                    modifier = Modifier.matchParentSize(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text(text = "🔒", fontSize = 30.sp)
                        Spacer(modifier = Modifier.height(4.dp))
                        val reason = card.lockReason.get(lang)
                        if (reason.isNotBlank()) {
                            Text(
                                text = reason,
                                style = MaterialTheme.typography.labelMedium,
                                textAlign = TextAlign.Center,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2,
                            )
                        }
                    }
                }
            }
        }
    }
}
