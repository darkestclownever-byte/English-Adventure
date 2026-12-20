package com.ultrahacker.englishadventure.ui.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.ultrahacker.englishadventure.BuildConfig
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.ui.navigation.Routes
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.KidTopBar
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.str
import kotlinx.coroutines.launch

/** App preferences: language, TTS, reduced motion, parent zone, sign-out. */
@Composable
fun SettingsScreen(onNavigate: (route: String) -> Unit, onSignedOut: () -> Unit) {
    val container = appContainer()
    val settings = collectSettings()
    val lang = settings.lang
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    var signOutDialog by remember { mutableStateOf(false) }

    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            KidTopBar(
                title = str(lang, "⚙️ Settings", "⚙️ सेटिंग्स", "⚙️ Settings"),
                backContentDesc = str(lang, "Back to profile", "प्रोफ़ाइल पर वापस", "Profile par wapas"),
                onBack = { onNavigate(Routes.PROFILE) },
            )

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Spacer(modifier = Modifier.height(4.dp))

                // ---- Language selector -------------------------------------
                SectionTitle(str(lang, "🌐 Language / भाषा", "🌐 भाषा", "🌐 Language"))
                LanguageCard(
                    title = "ENGLISH",
                    sample = "\"Hello! Let's learn!\"",
                    selected = settings.lang == Lang.EN,
                    onClick = { scope.launch { container.userSettingsRepository.setLang(Lang.EN) } },
                )
                LanguageCard(
                    title = "हिंदी",
                    sample = "\"नमस्ते! चलो सीखें!\"",
                    selected = settings.lang == Lang.HI,
                    onClick = { scope.launch { container.userSettingsRepository.setLang(Lang.HI) } },
                )
                LanguageCard(
                    title = "HINGLISH",
                    sample = "\"Chalo seekhein, masti karein!\"",
                    selected = settings.lang == Lang.HINGLISH,
                    onClick = { scope.launch { container.userSettingsRepository.setLang(Lang.HINGLISH) } },
                )

                // ---- Toggles -------------------------------------------------
                ToggleRow(
                    emoji = "🔊",
                    label = str(lang, "Read aloud sounds (TTS)", "पढ़कर सुनाना (TTS)", "Padhkar sunana (TTS)"),
                    checked = settings.ttsEnabled,
                    onToggle = { enabled -> scope.launch { container.userSettingsRepository.setTtsEnabled(enabled) } },
                )
                ToggleRow(
                    emoji = "🐢",
                    label = str(lang, "Calm mode (less motion)", "शांत मोड (कम हलचल)", "Calm mode (kam halchal)"),
                    checked = settings.reducedMotion,
                    onToggle = { enabled -> scope.launch { container.userSettingsRepository.setReducedMotion(enabled) } },
                )

                // ---- Parent zone ---------------------------------------------
                KidButton(
                    text = str(lang, "👨‍👩‍👧 Parent Zone", "👨‍👩‍👧 पैरेंट ज़ोन", "👨‍👩‍👧 Parent Zone"),
                    onClick = { onNavigate(Routes.PARENT_DASHBOARD) },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (BuildConfig.PRIVACY_POLICY_URL.isNotBlank() ||
                    BuildConfig.ACCOUNT_DELETION_URL.isNotBlank()
                ) {
                    SectionTitle(str(lang, "🛡️ Privacy & account", "🛡️ गोपनीयता और खाता", "🛡️ Privacy aur account"))
                    if (BuildConfig.PRIVACY_POLICY_URL.isNotBlank()) {
                        GhostKidButton(
                            text = str(lang, "Read Privacy Policy", "Privacy Policy पढ़ें", "Privacy Policy padhein"),
                            onClick = { openExternalUrl(context, BuildConfig.PRIVACY_POLICY_URL) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (BuildConfig.ACCOUNT_DELETION_URL.isNotBlank()) {
                        GhostKidButton(
                            text = str(lang, "Account deletion help", "खाता हटाने की जानकारी", "Account delete karne ki jaankari"),
                            onClick = { openExternalUrl(context, BuildConfig.ACCOUNT_DELETION_URL) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                GhostKidButton(
                    text = str(lang, "Sign out 🚪", "साइन आउट 🚪", "Sign out 🚪"),
                    onClick = { signOutDialog = true },
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(
                    text = str(lang, "English Adventure v1.0 🌟 Made with ❤️ for young explorers", "English Adventure v1.0 🌟 नन्हे खोजियों के लिए ❤️ से बनाया", "English Adventure v1.0 🌟 Nanhe khojiyon ke liye ❤️ se banaya"),
                    style = MaterialTheme.typography.labelSmall,
                    textAlign = TextAlign.Center,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                )
            }
        }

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
                    KidButton(
                        text = str(lang, "Yes, sign out", "हाँ, साइन आउट", "Haan, sign out"),
                        containerColor = com.ultrahacker.englishadventure.ui.theme.KidPalette.WrongRed,
                        onClick = {
                            signOutDialog = false
                            scope.launch {
                                runCatching { container.authRepository.signOut(context) }
                                onSignedOut()
                            }
                        },
                    )
                },
                dismissButton = {
                    GhostKidButton(text = str(lang, "Stay 👋", "यहीं रहो 👋", "Yahin raho 👋"), onClick = { signOutDialog = false })
                },
            )
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text = text, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
private fun LanguageCard(title: String, sample: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
        border = if (selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    text = sample,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f),
                )
            }
            if (selected) {
                Text(text = "✓", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
}

@Composable
private fun ToggleRow(emoji: String, label: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = emoji, fontSize = 22.sp)
            Text(text = label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(start = 10.dp))
            Switch(checked = checked, onCheckedChange = onToggle)
        }
    }
}


private fun openExternalUrl(context: android.content.Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}
