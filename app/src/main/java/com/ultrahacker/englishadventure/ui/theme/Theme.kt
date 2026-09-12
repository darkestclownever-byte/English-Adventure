package com.ultrahacker.englishadventure.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val LightColors = lightColorScheme(
    primary = KidPalette.SkyBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFB3E5FC),
    onPrimaryContainer = KidPalette.InkText,
    secondary = KidPalette.SunnyYellow,
    onSecondary = KidPalette.InkText,
    secondaryContainer = Color(0xFFFFF3C4),
    onSecondaryContainer = KidPalette.InkText,
    tertiary = KidPalette.CoralOrange,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFCCBC),
    onTertiaryContainer = KidPalette.InkText,
    background = KidPalette.CreamBackground,
    onBackground = KidPalette.InkText,
    surface = KidPalette.CreamSurface,
    onSurface = KidPalette.InkText,
    surfaceVariant = KidPalette.SoftLavender,
    onSurfaceVariant = KidPalette.MutedText,
    error = KidPalette.WrongRed,
    onError = Color.White,
)

private val DarkColors = darkColorScheme(
    primary = KidPalette.NightSkyBlue,
    onPrimary = Color(0xFF003251),
    primaryContainer = Color(0xFF004A70),
    onPrimaryContainer = Color(0xFFCDEAFF),
    secondary = KidPalette.NightSunny,
    onSecondary = Color(0xFF3E2E00),
    secondaryContainer = Color(0xFF5B4300),
    onSecondaryContainer = Color(0xFFFFE9B8),
    tertiary = KidPalette.NightCoral,
    onTertiary = Color(0xFF531400),
    tertiaryContainer = Color(0xFF74301B),
    onTertiaryContainer = Color(0xFFFFDBD1),
    background = KidPalette.NightBackground,
    onBackground = Color(0xFFECEFF1),
    surface = KidPalette.NightSurface,
    onSurface = Color(0xFFECEFF1),
    surfaceVariant = Color(0xFF37474F),
    onSurfaceVariant = Color(0xFFB0BEC5),
    error = KidPalette.WrongRed,
    onError = Color.White,
)

/**
 * App theme. [reducedMotion] comes from user settings; screens read it to
 * skip/simplify animations (accessibility + sensory-friendly mode).
 */
@Composable
fun EnglishAdventureTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = AppTypography,
        content = content,
    )
}

/** Convenience accessor for kid-friendly semantic colours in screens. */
object SemanticColors {
    val correct: Color get() = KidPalette.CorrectGreen
    val wrong: Color get() = KidPalette.WrongRed
    val star: Color get() = KidPalette.StarGold
}
