package com.ultrahacker.englishadventure.ui.screens.common

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import com.ultrahacker.englishadventure.EnglishAdventureApp
import com.ultrahacker.englishadventure.core.util.Lang
import com.ultrahacker.englishadventure.data.settings.UserSettings
import com.ultrahacker.englishadventure.di.AppContainer
import com.ultrahacker.englishadventure.ui.theme.KidPalette
import kotlin.math.roundToInt
import kotlin.random.Random
import androidx.compose.ui.platform.LocalContext

// ---------------------------------------------------------------------------
// DI + settings accessors
// ---------------------------------------------------------------------------

/** Resolves the app-wide manual DI container from any composable context. */
@Composable
fun appContainer(): AppContainer = EnglishAdventureApp.container(LocalContext.current)

/** Collects the persisted user settings (lang / tts / reduced motion). */
@Composable
fun collectSettings(): UserSettings {
    val container = appContainer()
    val settings by container.userSettingsRepository.settingsFlow.collectAsState(
        initial = UserSettings(),
    )
    return settings
}

/**
 * Trilingual inline copy resolver: picks [hi]/[hinglish] when [lang] asks for
 * it, gracefully falling back to English.
 */
fun str(lang: Lang, en: String, hi: String, hinglish: String): String = when (lang) {
    Lang.HI -> hi.ifBlank { en }
    Lang.HINGLISH -> hinglish.ifBlank { en }
    Lang.EN -> en
}

// ---------------------------------------------------------------------------
// ViewModel helper (manual factory; no Hilt by design)
// ---------------------------------------------------------------------------

@Composable
inline fun <reified VM : ViewModel> screenViewModel(noinline create: () -> VM): VM {
    val factory = remember {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = create() as T
        }
    }
    return viewModel(factory = factory)
}

// ---------------------------------------------------------------------------
// Text + answer helpers
// ---------------------------------------------------------------------------

/** Stable shuffle keyed by a string seed (question ids) so recompositions agree. */
fun <T> List<T>.stableShuffled(seed: String): List<T> = shuffled(Random(seed.hashCode()))

/** Kid-friendly answer normalisation used by every question checker. */
fun normAnswer(raw: String): String =
    raw.trim().lowercase().replace(Regex("\\s+"), " ")

fun parseHexColor(hex: String, fallback: Color = KidPalette.SkyBlue): Color = try {
    Color(android.graphics.Color.parseColor(hex))
} catch (_: Exception) {
    fallback
}

// ---------------------------------------------------------------------------
// Reusable kid UI pieces
// ---------------------------------------------------------------------------

@Composable
fun KidGradientBackground(
    modifier: Modifier = Modifier,
    colors: List<Color> = listOf(KidPalette.SkyBlue.copy(alpha = 0.9f), KidPalette.SunnyYellow.copy(alpha = 0.65f), KidPalette.CreamBackground),
    content: @Composable () -> Unit = {},
) {
    Box(modifier = modifier.background(brush = Brush.verticalGradient(colors))) {
        content()
    }
}

@Composable
fun AvatarBubble(emoji: String, size: Dp, background: Color = KidPalette.SoftLavender, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = emoji, fontSize = (size.value * 0.55f).sp)
    }
}

@Composable
fun AnimatedCounterText(
    target: Int,
    animate: Boolean,
    modifier: Modifier = Modifier,
    style: TextStyle = MaterialTheme.typography.titleMedium,
    color: Color = Color.Unspecified,
) {
    val value = remember(target) { Animatable(if (animate) 0f else target.toFloat()) }
    LaunchedEffect(target, animate) {
        if (!animate) {
            value.snapTo(target.toFloat())
        } else {
            value.snapTo(0f)
            value.animateTo(target.toFloat(), tween(durationMillis = 800, easing = FastOutSlowInEasing))
        }
    }
    Text(
        text = value.value.roundToInt().toString(),
        modifier = modifier,
        style = style,
        color = color,
        fontWeight = FontWeight.Bold,
    )
}

@Composable
fun StatPill(
    emoji: String,
    value: Int,
    label: String,
    animate: Boolean,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.secondaryContainer,
    contentColor: Color = KidPalette.InkText,
) {
    Surface(shape = RoundedCornerShape(20.dp), color = containerColor, modifier = modifier) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(text = emoji, fontSize = 18.sp)
            AnimatedCounterText(target = value, animate = animate, style = MaterialTheme.typography.titleSmall, color = contentColor)
            Text(text = label, style = MaterialTheme.typography.labelSmall, color = contentColor.copy(alpha = 0.75f))
        }
    }
}

@Composable
fun KidButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = Color.White,
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(26.dp),
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor),
    ) {
        Text(text = text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun GhostKidButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 52.dp),
        shape = RoundedCornerShape(26.dp),
    ) {
        Text(text = text, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun ErrorBubble(text: String, modifier: Modifier = Modifier) {
    Surface(
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(text = "⚠️", fontSize = 16.sp)
            Text(
                text = text,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
fun LoadingBox(modifier: Modifier = Modifier, label: String = "…") {
    Box(modifier = modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CircularProgressIndicator()
            Text(text = label, style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
fun KidTopBar(
    title: String,
    backContentDesc: String?,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null && backContentDesc != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = backContentDesc,
                )
            }
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(text = title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Gentle looping scale pulse for "you are up next!" highlights. */
@Composable
fun Modifier.pulseIf(enabled: Boolean): Modifier {
    if (!enabled) return this
    val transition = rememberInfiniteTransition(label = "pulse")
    val scale by transition.animateFloat(
        initialValue = 0.97f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(tween(550), RepeatMode.Reverse),
        label = "pulseScale",
    )
    return this.graphicsLayer { scaleX = scale; scaleY = scale }
}

// ---------------------------------------------------------------------------
// Confetti burst (Canvas particles; disabled in reduced-motion mode)
// ---------------------------------------------------------------------------

private class ConfettiParticle(
    val xFraction: Float,
    val speedFactor: Float,
    val drift: Float,
    val radius: Float,
    val square: Boolean,
    val color: Color,
    val delay: Float,
)

@Composable
fun ConfettiOverlay(trigger: Int, enabled: Boolean, modifier: Modifier = Modifier) {
    if (!enabled || trigger <= 0) return
    val progress = remember(trigger) { Animatable(0f) }
    LaunchedEffect(trigger) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(durationMillis = 1700, easing = LinearOutSlowInEasing))
    }
    val palette = listOf(KidPalette.StarGold, KidPalette.CorrectGreen, KidPalette.SkyBlue, KidPalette.CoralOrange, KidPalette.SoftLavender)
    val particles = remember(trigger) {
        val rnd = Random(trigger)
        List(70) {
            ConfettiParticle(
                xFraction = rnd.nextFloat(),
                speedFactor = 0.75f + rnd.nextFloat() * 0.5f,
                drift = (rnd.nextFloat() - 0.5f) * 0.25f,
                radius = 5f + rnd.nextFloat() * 7f,
                square = rnd.nextBoolean(),
                color = palette[it % palette.size],
                delay = rnd.nextFloat() * 0.25f,
            )
        }
    }
    val p = progress.value
    if (p >= 1f) return
    Canvas(modifier = modifier.fillMaxSize()) {
        particles.forEach { particle ->
            val t = ((p - particle.delay) / (1f - particle.delay)).coerceIn(0f, 1f)
            if (t <= 0f) return@forEach
            val alpha = if (t > 0.78f) ((1f - t) / 0.22f).coerceIn(0f, 1f) else 1f
            val y = -40f + t * (size.height + 80f) * particle.speedFactor
            val x = size.width * particle.xFraction + particle.drift * t * size.width
            if (particle.square) {
                drawRect(
                    color = particle.color.copy(alpha = alpha),
                    topLeft = Offset(x, y),
                    size = Size(particle.radius * 2f, particle.radius * 2f),
                )
            } else {
                drawCircle(color = particle.color.copy(alpha = alpha), radius = particle.radius, center = Offset(x, y))
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Small shared widgets
// ---------------------------------------------------------------------------

@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (onClick != null) {
        Card(onClick = onClick, shape = RoundedCornerShape(22.dp), modifier = modifier) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        }
    } else {
        Card(shape = RoundedCornerShape(22.dp), modifier = modifier) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
        }
    }
}
