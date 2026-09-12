package com.ultrahacker.englishadventure.ui.screens.profilesetup

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.ui.screens.common.ErrorBubble
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str

/**
 * Onboarding: name + avatar + grade, saved with ensureProfile then HOME with a
 * cleared back stack.
 */
@Composable
fun ProfileSetupScreen(onSaved: () -> Unit) {
    val container = appContainer()
    val viewModel: ProfileSetupViewModel = screenViewModel { ProfileSetupViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    LaunchedEffect(state.saved) {
        if (state.saved) onSaved()
    }

    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Text(text = "🎨", fontSize = 44.sp)
            Text(
                text = str(lang, "Make your buddy!", "अपना दोस्त बनाओ!", "Apna dost banao!"),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
            )

            // ---- name -----------------------------------------------------
            OutlinedTextField(
                value = state.name,
                onValueChange = viewModel::onNameChange,
                label = {
                    Text(str(lang, "Your name", "तुम्हारा नाम", "Tumhara naam"))
                },
                isError = state.nameError,
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                shape = RoundedCornerShape(18.dp),
                supportingText = {
                    Text(
                        text = if (state.nameError) {
                            str(lang, "Please type your name first 😊", "पहले अपना नाम लिखो 😊", "Pehle apna naam likho 😊")
                        } else {
                            "${state.name.length}/${ProfileSetupViewModel.MAX_NAME_CHARS}"
                        },
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )

            // ---- avatar grid ----------------------------------------------
            Text(
                text = str(lang, "Pick your buddy", "अपना बडी चुनो", "Apna buddy chuno"),
                style = MaterialTheme.typography.titleMedium,
            )
            AvatarGrid(
                avatars = state.avatars,
                selectedId = state.avatarId,
                reducedMotion = settings.reducedMotion,
                onPick = viewModel::onAvatarPick,
            )

            // ---- grade chips ----------------------------------------------
            Text(
                text = str(lang, "Your class", "तुम्हारी कक्षा", "Tumhari class"),
                style = MaterialTheme.typography.titleMedium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(3, 4, 5).forEach { grade ->
                    FilterChip(
                        selected = state.gradeLevel == grade,
                        onClick = { viewModel.onGradePick(grade) },
                        label = {
                            Text(
                                text = str(lang, "Class", "कक्षा", "Class") + " $grade",
                                style = MaterialTheme.typography.titleSmall,
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = androidx.compose.ui.graphics.Color.White,
                        ),
                        modifier = Modifier.height(44.dp),
                    )
                }
            }

            if (state.saveError != null) {
                ErrorBubble(
                    text = str(
                        lang,
                        "Couldn't save. Let's try again!",
                        "सेव नहीं हुआ। फिर कोशिश करें!",
                        "Save nahi hua. Phir try karein!",
                    ),
                )
            }

            KidButton(
                text = if (state.saving) "…" else str(lang, "Start my adventure! 🚀", "मेरी एडवेंचर शुरू! 🚀", "Adventure shuru! 🚀"),
                onClick = { viewModel.save(settings.lang) },
                enabled = !state.saving,
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.saving) {
                CircularProgressIndicator()
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun AvatarGrid(
    avatars: List<com.ultrahacker.englishadventure.data.model.AvatarDef>,
    selectedId: String,
    reducedMotion: Boolean,
    onPick: (String) -> Unit,
) {
    val rows = avatars.chunked(GRID_COLUMNS)
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        rows.forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                row.forEach { avatar ->
                    BouncyAvatarCell(
                        emoji = avatar.emoji,
                        selected = avatar.id == selectedId,
                        reducedMotion = reducedMotion,
                        onClick = { onPick(avatar.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun BouncyAvatarCell(
    emoji: String,
    selected: Boolean,
    reducedMotion: Boolean,
    onClick: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (selected && !reducedMotion) 1.15f else 1f,
        animationSpec = spring(dampingRatio = 0.35f, stiffness = 380f),
        label = "bouncy",
    )
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (selected) 3.dp else 1.dp,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .padding(4.dp),
    ) {
        Box(modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
            Text(text = emoji, fontSize = 40.sp)
        }
    }
}

private const val GRID_COLUMNS = 3
