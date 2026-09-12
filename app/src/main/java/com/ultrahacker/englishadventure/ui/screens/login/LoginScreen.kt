package com.ultrahacker.englishadventure.ui.screens.login

import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.ui.screens.common.ErrorBubble
import com.ultrahacker.englishadventure.ui.screens.common.GhostKidButton
import com.ultrahacker.englishadventure.ui.screens.common.KidGradientBackground
import com.ultrahacker.englishadventure.ui.screens.common.appContainer
import com.ultrahacker.englishadventure.ui.screens.common.collectSettings
import com.ultrahacker.englishadventure.ui.screens.common.screenViewModel
import com.ultrahacker.englishadventure.ui.screens.common.str

/**
 * Playful Google sign-in. Big white rounded "Continue with Google" button.
 * On success routes to PROFILE_SETUP (new user) or HOME (returning player).
 */
@Composable
fun LoginScreen(onAuthed: (isNewUser: Boolean) -> Unit) {
    val container = appContainer()
    val viewModel: LoginViewModel = screenViewModel { LoginViewModel(container) }
    val state by viewModel.state.collectAsState()
    val settings = collectSettings()
    val lang = settings.lang

    LaunchedEffect(state) {
        val done = state as? LoginUiState.Done
        if (done != null) onAuthed(done.isNewUser)
    }

    val context = LocalContext.current

    // Legacy GoogleSignIn fallback: some devices ship a broken Credential
    // Manager broker; the classic account-picker activity still works there.
    val legacyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result -> viewModel.onLegacyResult(result.data) }

    LaunchedEffect(state) {
        if (state is LoginUiState.LegacyFallback) {
            legacyLauncher.launch(container.authRepository.legacySignInIntent(context))
        }
    }

    LoginContent(
        lang = lang,
        loading = state is LoginUiState.Loading,
        errorCause = (state as? LoginUiState.Error)?.cause,
        onGoogleClick = {
            // The hosting context is always the single ComponentActivity.
            viewModel.signIn(context as ComponentActivity)
        },
        onRetry = { viewModel.reset() },
    )
}

@Composable
private fun LoginContent(
    lang: Lang,
    loading: Boolean,
    errorCause: String?,
    onGoogleClick: () -> Unit,
    onRetry: () -> Unit,
) {
    KidGradientBackground(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(text = "🚀 🌈 ⭐", fontSize = 40.sp)
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = str(lang, "Welcome, Explorer!", "स्वागत है, एक्सप्लोरर!", "Welcome, Explorer!"),
                style = MaterialTheme.typography.headlineLarge,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = str(
                    lang,
                    "Sign in to start your English adventure",
                    "अपनी English एडवेंचर शुरू करने के लिए साइन इन करो",
                    "English adventure shuru karne ke liye sign in karo",
                ),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.85f),
            )

            Spacer(modifier = Modifier.height(36.dp))

            // Big white Google button with the classic G mark.
            Surface(
                onClick = onGoogleClick,
                enabled = !loading,
                shape = RoundedCornerShape(28.dp),
                color = Color.White,
                border = BorderStroke(1.dp, Color(0xFFDADCE0)),
                modifier = Modifier.fillMaxWidth().sizeIn(minHeight = 56.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.sizeIn(minWidth = 24.dp, minHeight = 24.dp))
                    } else {
                        Text(
                            text = "G",
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF4285F4),
                        )
                    }
                    Spacer(modifier = Modifier.height(0.dp))
                    Text(
                        text = "  " + str(lang, "Continue with Google", "Google से जारी रखें", "Google se continue karo"),
                        style = MaterialTheme.typography.titleSmall,
                        color = Color(0xFF3C4043),
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }

            errorCause?.let { cause ->
                Spacer(modifier = Modifier.height(16.dp))
                ErrorBubble(text = friendlyError(lang, cause))
                Spacer(modifier = Modifier.height(12.dp))
                GhostKidButton(
                    text = str(lang, "🔄 Try again", "🔄 फिर कोशिश करो", "🔄 Phir try karo"),
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

private fun friendlyError(lang: Lang, cause: String): String = when (cause) {
    "sign_in_failed" -> str(
        lang,
        "Sign-in didn't work. Let's try again! 💪",
        "साइन-इन नहीं हुआ। फिर कोशिश करते हैं! 💪",
        "Sign-in fail ho gaya. Phir try karein! 💪",
    )
    else -> str(
        lang,
        "Something went wrong. Please try again.",
        "कुछ गड़बड़ हो गई। फिर से कोशिश करो।",
        "Kuch gadbad ho gayi. Dobara try karo.",
    )
}

@Preview(showBackground = true)
@Composable
private fun LoginPreview() {
    LoginContent(lang = Lang.EN, loading = false, errorCause = null, onGoogleClick = {}, onRetry = {})
}
