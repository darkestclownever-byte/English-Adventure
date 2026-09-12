package com.ultrahacker.englishadventure.ui.screens.world

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.englishadventure.data.model.LessonKinds
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.LoadingBox
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.parseHexColor
import com.ultrahacker.englishadventure.ui.screens.common.pulseIf
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str
import com.ultrahacker.englishadventure.ui.theme.KidPalette

/**
 * Level picker for one world: banner + unit sections of circular nodes with
 * stars, boss markers, locks and a pulsing "next up" highlight.
 */
@Composable
fun WorldScreen(
    worldId: String,
    onOpenLesson: (lessonId: String) -> Unit,
    onBack: () -> Unit,
) {
    val container = appContainer()
    val viewModel: WorldViewModel = screenViewModel { WorldViewModel(container, worldId) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    Column(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when {
            state.loading -> LoadingBox(
                modifier = Modifier.weight(1f),
                label = str(lang, "Loading levels…", "लेवल लोड हो रहे हैं…", "Levels load ho rahe hain…"),
            )
            state.notFound || state.world == null -> MissingWorld(lang = lang, onBack = onBack)
            else -> WorldContent(state = state, lang = lang, reducedMotion = settings.reducedMotion, onOpenLesson = onOpenLesson)
        }
    }
}

@Composable
private fun MissingWorld(lang: com.ultrahacker.englishadventure.core.util.Lang, onBack: () -> Unit) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(text = "🧭", fontSize = 60.sp)
            Text(
                text = str(lang, "This world is taking a nap 😴", "यह दुनिया सो रही है 😴", "Ye duniya so rahi hai 😴"),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            GhostKidButton(text = str(lang, "Go back", "वापस जाओ", "Wapas jao"), onClick = onBack)
        }
    }
}

@Composable
private fun WorldContent(
    state: WorldUiState,
    lang: com.ultrahacker.englishadventure.core.util.Lang,
    reducedMotion: Boolean,
    onOpenLesson: (String) -> Unit,
) {
    val world = state.world ?: return
    val color = parseHexColor(world.colorHex)
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(18.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 32.dp),
    ) {
        // ---- header banner -------------------------------------------------
        item {
            Surface(color = color.copy(alpha = 0.9f), shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 22.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(text = world.emoji.ifBlank { "🌍" }, fontSize = 44.sp)
                    Column {
                        Text(
                            text = world.title.get(lang),
                            style = MaterialTheme.typography.headlineMedium,
                            color = Color.White,
                        )
                        val done = state.units.sumOf { unit -> unit.nodes.count { it.completed } }
                        val total = state.units.sumOf { it.nodes.size }
                        Text(
                            text = "$done/$total ⭐",
                            style = MaterialTheme.typography.titleSmall,
                            color = Color.White.copy(alpha = 0.92f),
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }

        // ---- unit sections ---------------------------------------------------
        state.units.forEach { section ->
            item(key = section.unit.id) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (section.unit.title.get(lang).isNotBlank()) {
                        Text(
                            text = section.unit.title.get(lang),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                        )
                    }
                    section.nodes.chunked(NODE_COLUMNS).forEach { rowNodes ->
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                            rowNodes.forEach { node ->
                                LevelNode(
                                    node = node,
                                    reducedMotion = reducedMotion,
                                    onClick = { if (node.unlocked) onOpenLesson(node.lesson.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LevelNode(node: LevelNodeUi, reducedMotion: Boolean, onClick: () -> Unit) {
    val ringColor = when {
        node.completed -> KidPalette.CorrectGreen
        node.isNext -> MaterialTheme.colorScheme.primary
        node.unlocked -> MaterialTheme.colorScheme.outlineVariant
        else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    }
    val containerColor = when {
        !node.unlocked -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
        node.lesson.kind == LessonKinds.BOSS && !node.completed -> KidPalette.WrongRed.copy(alpha = 0.15f)
        else -> MaterialTheme.colorScheme.surface
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Surface(
            onClick = onClick,
            enabled = node.unlocked,
            shape = CircleShape,
            color = containerColor,
            border = androidx.compose.foundation.BorderStroke(width = if (node.completed) 3.dp else 2.dp, color = ringColor),
            modifier = Modifier
                .size(if (node.lesson.kind == LessonKinds.BOSS) 84.dp else 72.dp)
                .pulseIf(enabled = node.isNext && !reducedMotion),
        ) {
            Box(contentAlignment = Alignment.Center) {
                if (node.unlocked) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        // Kind icon: 📖 lesson / 👹 boss.
                        Text(
                            text = if (node.lesson.kind == LessonKinds.BOSS) "👹" else "📖",
                            fontSize = 20.sp,
                        )
                        Text(
                            text = node.lesson.order.toString(),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                } else {
                    Text(text = "🔒", fontSize = 24.sp)
                }
            }
        }
        StarRow(filled = node.stars)
    }
}

@Composable
private fun StarRow(filled: Int) {
    Row {
        repeat(MAX_STARS) { index ->
            val star = if (index < filled) "⭐" else "☆"
            Text(text = star, fontSize = 13.sp)
        }
    }
}

private const val NODE_COLUMNS = 3
private const val MAX_STARS = 3
