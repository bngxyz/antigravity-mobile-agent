package com.antigravity.mobileagent.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import com.antigravity.mobileagent.model.AgentSettings
import com.antigravity.mobileagent.model.ThemeMode

/** Colors used by the app's own composables, derived from the user's theme settings. */
data class AppColors(
    val bg: Color,
    val surface: Color,
    val surfaceHigh: Color,
    val border: Color,
    val text: Color,
    val textMuted: Color,
    val accent: Color,
    val onAccent: Color,
    val success: Color,
    val warning: Color,
    val error: Color,
    val isLight: Boolean,
)

val LocalAppColors = staticCompositionLocalOf<AppColors> {
    error("LocalAppColors not provided — wrap content in AgentTheme")
}

object AppPalette {
    /** Accent / cursor choices offered in Settings. */
    val swatches: List<Color> = listOf(
        Color(0xFF60A5FA), // blue
        Color(0xFF34D399), // green
        Color(0xFFA78BFA), // violet
        Color(0xFFF472B6), // pink
        Color(0xFFFB923C), // orange
        Color(0xFFFACC15), // yellow
        Color(0xFF22D3EE), // cyan
        Color(0xFFF87171), // red
        Color(0xFFFFFFFF), // white
    )
}

fun appColors(settings: AgentSettings): AppColors {
    val accent = Color(settings.accentColor)
    val onAccent = if (accent.luminance() > 0.45f) Color(0xFF0B0B0F) else Color.White
    return when (settings.themeMode) {
        ThemeMode.DARK -> AppColors(
            bg = Color(0xFF0E0E12), surface = Color(0xFF18181D), surfaceHigh = Color(0xFF23232A),
            border = Color(0xFF2E2E37), text = Color(0xFFF4F4F5), textMuted = Color(0xFFA1A1AA),
            accent = accent, onAccent = onAccent,
            success = Color(0xFF4ADE80), warning = Color(0xFFFBBF24), error = Color(0xFFF87171),
            isLight = false,
        )
        ThemeMode.AMOLED -> AppColors(
            bg = Color(0xFF000000), surface = Color(0xFF0F0F12), surfaceHigh = Color(0xFF1A1A1F),
            border = Color(0xFF26262C), text = Color(0xFFF4F4F5), textMuted = Color(0xFF9A9AA3),
            accent = accent, onAccent = onAccent,
            success = Color(0xFF4ADE80), warning = Color(0xFFFBBF24), error = Color(0xFFF87171),
            isLight = false,
        )
        ThemeMode.LIGHT -> AppColors(
            bg = Color(0xFFF6F6F9), surface = Color(0xFFFFFFFF), surfaceHigh = Color(0xFFECECF1),
            border = Color(0xFFDADAE2), text = Color(0xFF18181B), textMuted = Color(0xFF63636E),
            accent = accent, onAccent = onAccent,
            success = Color(0xFF16A34A), warning = Color(0xFFB45309), error = Color(0xFFDC2626),
            isLight = true,
        )
    }
}

@Composable
fun AgentTheme(settings: AgentSettings, content: @Composable () -> Unit) {
    val c = appColors(settings)
    val scheme = if (c.isLight) {
        lightColorScheme(
            primary = c.accent, onPrimary = c.onAccent, background = c.bg, surface = c.surface,
            onBackground = c.text, onSurface = c.text, surfaceVariant = c.surfaceHigh,
            onSurfaceVariant = c.textMuted, outline = c.border, error = c.error,
        )
    } else {
        darkColorScheme(
            primary = c.accent, onPrimary = c.onAccent, background = c.bg, surface = c.surface,
            onBackground = c.text, onSurface = c.text, surfaceVariant = c.surfaceHigh,
            onSurfaceVariant = c.textMuted, outline = c.border, error = c.error,
        )
    }
    CompositionLocalProvider(LocalAppColors provides c) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
