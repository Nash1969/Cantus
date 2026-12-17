package com.cantus.player.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.cantus.player.data.AudioFormat
import com.cantus.player.data.ThemeMode

private val Light = lightColorScheme(
    primary = Color(0xFF5B48B5), onPrimary = Color.White,
    primaryContainer = Color(0xFFE8DEF8), onPrimaryContainer = Color(0xFF21005D),
    secondaryContainer = Color(0xFFE8DEF8), onSecondaryContainer = Color(0xFF1D192B),
    background = Color(0xFFFEF7FF), onBackground = Color(0xFF1D1B20),
    surface = Color(0xFFFEF7FF), onSurface = Color(0xFF1D1B20),
    surfaceVariant = Color(0xFFE7E0EC), onSurfaceVariant = Color(0xFF49454F),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFF7F2FA),
    surfaceContainer = Color(0xFFF3EDF7), surfaceContainerHigh = Color(0xFFECE6F0), surfaceContainerHighest = Color(0xFFE6E0E9),
    outline = Color(0xFF79747E), outlineVariant = Color(0xFFCAC4D0),
    error = Color(0xFFB3261E), onError = Color.White,
    inverseSurface = Color(0xFF322F35), inverseOnSurface = Color(0xFFF5EFF7), inversePrimary = Color(0xFFD0BCFF),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFD0BCFF), onPrimary = Color(0xFF381E72),
    primaryContainer = Color(0xFF4F378B), onPrimaryContainer = Color(0xFFEADDFF),
    secondaryContainer = Color(0xFF4A4458), onSecondaryContainer = Color(0xFFE8DEF8),
    background = Color(0xFF141218), onBackground = Color(0xFFE6E0E9),
    surface = Color(0xFF141218), onSurface = Color(0xFFE6E0E9),
    surfaceVariant = Color(0xFF49454F), onSurfaceVariant = Color(0xFFCAC4D0),
    surfaceContainerLowest = Color(0xFF0F0D13), surfaceContainerLow = Color(0xFF1D1B20),
    surfaceContainer = Color(0xFF211F26), surfaceContainerHigh = Color(0xFF2B2930), surfaceContainerHighest = Color(0xFF36343B),
    outline = Color(0xFF938F99), outlineVariant = Color(0xFF49454F),
    error = Color(0xFFF2B8B5), onError = Color(0xFF601410),
    inverseSurface = Color(0xFFE6E0E9), inverseOnSurface = Color(0xFF322F35), inversePrimary = Color(0xFF5B48B5),
)

@Composable
fun CantusTheme(mode: ThemeMode, dynamic: Boolean, accent: Int = 0, content: @Composable () -> Unit) {
    val dark = when (mode) { ThemeMode.SYSTEM -> isSystemInDarkTheme(); ThemeMode.LIGHT -> false; ThemeMode.DARK -> true }
    val ctx = LocalContext.current
    val scheme: ColorScheme = when {
        dynamic && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> withAccent(Dark, accent, true)
        else -> withAccent(Light, accent, false)
    }
    MaterialTheme(colorScheme = scheme) {
        // Text without its own colour uses the theme's text colour (light in dark mode), not Android's default black.
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides scheme.onBackground, content = content)
    }
}

/** Badge colours, best format to lowest: WAV, FLAC, ALAC, OPUS, M4A, OGG, MP3. (text, background) */
fun badgeColors(f: AudioFormat, dark: Boolean): Pair<Color, Color> {
    val (fg, bg) = when (f) {
        AudioFormat.WAV -> 0xFF00695C to 0xFFD7F2EE
        AudioFormat.FLAC -> 0xFF8A5A00 to 0xFFFFEFC7
        AudioFormat.ALAC -> 0xFF8A5A00 to 0xFFFFE6B3
        AudioFormat.OPUS -> 0xFF2E7D32 to 0xFFDDF3DE
        AudioFormat.M4A -> 0xFF1E5BB8 to 0xFFDCE8FB
        AudioFormat.OGG -> 0xFF7B1FA2 to 0xFFF0DDF7
        AudioFormat.MP3 -> 0xFFC62828 to 0xFFFBE0E0
        AudioFormat.OTHER -> 0xFF49454F to 0xFFE7E0EC
    }
    return if (dark) Color(bg) to Color(fg).copy(alpha = 0.35f) else Color(fg) to Color(bg)
}

/** Colourful gradients for songs/albums without album art (picked from the name, so it's always the same). */
val placeholderGradients: List<Pair<Color, Color>> = listOf(
    Color(0xFFFF8F00) to Color(0xFFE53935), Color(0xFF7E57C2) to Color(0xFF5B48B5), Color(0xFF26A69A) to Color(0xFF00695C),
    Color(0xFFEC407A) to Color(0xFFAD1457), Color(0xFF29B6F6) to Color(0xFF1565C0), Color(0xFFFFB300) to Color(0xFF6D4C41),
    Color(0xFF66BB6A) to Color(0xFF2E7D32), Color(0xFFAB47BC) to Color(0xFF6A1B9A), Color(0xFF5C6BC0) to Color(0xFF283593),
    Color(0xFFFF7043) to Color(0xFFBF360C),
)

/** The six accent colours on Appearance (purple is the original Cantus colour). */
val accentColors = listOf(Color(0xFF5B48B5), Color(0xFF1565C0), Color(0xFF2E7D32), Color(0xFFE65100), Color(0xFFC2185B), Color(0xFF00838F))

private fun mix(a: Color, b: Color, t: Float) = Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t)

/** Swaps the purple parts of the colours for the chosen accent. */
private fun withAccent(base: ColorScheme, accent: Int, dark: Boolean): ColorScheme {
    if (accent <= 0 || accent >= accentColors.size) return base
    val c = accentColors[accent]
    return if (dark) base.copy(
        primary = mix(c, Color.White, 0.55f), onPrimary = mix(c, Color.Black, 0.7f),
        primaryContainer = mix(c, Color.Black, 0.45f), onPrimaryContainer = mix(c, Color.White, 0.8f),
        secondaryContainer = mix(c, Color(0xFF141218), 0.65f), inversePrimary = c,
    ) else base.copy(
        primary = c, primaryContainer = mix(c, Color.White, 0.82f), onPrimaryContainer = mix(c, Color.Black, 0.6f),
        secondaryContainer = mix(c, Color.White, 0.82f), onSecondaryContainer = mix(c, Color.Black, 0.6f),
        inversePrimary = mix(c, Color.White, 0.55f),
    )
}
