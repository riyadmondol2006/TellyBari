package com.riyadm.tellybari.core.designsystem.theme

import android.provider.Settings
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.ThemeMode
import com.riyadm.tellybari.core.model.effectiveTextSize
import androidx.tv.material3.LocalContentColor as TvLocalContentColor
import androidx.tv.material3.MaterialTheme as TvMaterialTheme
import androidx.tv.material3.darkColorScheme as tvDarkColorScheme

/** Everything the UI needs to know about how to draw, derived from settings + device. */
@Immutable
data class TellyTheme(
    val colors: TellyColors,
    val type: TellyTypography,
    val spacing: TellySpacing,
    val radius: TellyRadius,
    val motion: TellyMotion,
    val focus: TellyFocus,
    val isTv: Boolean,
    val simpleMode: Boolean,
    val timeouts: TellyTimeouts = TellyTimeouts(),
    /** How much the type is scaled (1.0 Normal, 1.15 Large / Simple Mode, 1.3 Extra large), for layouts that adapt. */
    val textScale: Float = 1f,
)

val LocalTellyTheme = staticCompositionLocalOf<TellyTheme> { error("Wrap content in TellyBariTheme") }

/** Shorthand accessors: `Telly.colors.accent`, `Telly.type.title`, ... */
object Telly {
    val colors: TellyColors @Composable get() = LocalTellyTheme.current.colors
    val type: TellyTypography @Composable get() = LocalTellyTheme.current.type
    val spacing: TellySpacing @Composable get() = LocalTellyTheme.current.spacing
    val radius: TellyRadius @Composable get() = LocalTellyTheme.current.radius
    val motion: TellyMotion @Composable get() = LocalTellyTheme.current.motion
    val focus: TellyFocus @Composable get() = LocalTellyTheme.current.focus
    val isTv: Boolean @Composable get() = LocalTellyTheme.current.isTv
    val simpleMode: Boolean @Composable get() = LocalTellyTheme.current.simpleMode
    val timeouts: TellyTimeouts @Composable get() = LocalTellyTheme.current.timeouts
    val textScale: Float @Composable get() = LocalTellyTheme.current.textScale
}

/**
 * Root theme for both form factors. Provides [TellyTheme] plus a matching Material 3 (mobile) or
 * TV Material 3 colour scheme so stock components inherit the palette.
 *
 * Simple Mode implies high contrast, reduced motion and at least LARGE text.
 */
@Composable
fun TellyBariTheme(
    settings: AppSettings,
    isTv: Boolean,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val systemReducedMotion = remember(context) {
        runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
        }.getOrDefault(false)
    }
    val theme = remember(settings, isTv, systemReducedMotion) {
        buildTheme(settings, isTv, systemReducedMotion)
    }
    CompositionLocalProvider(LocalTellyTheme provides theme) {
        val c = theme.colors
        if (isTv) {
            TvMaterialTheme(
                colorScheme = tvDarkColorScheme(
                    primary = c.accent,
                    onPrimary = c.onAccent,
                    primaryContainer = c.accentMuted,
                    onPrimaryContainer = c.textPrimary,
                    secondary = c.accentBright,
                    background = c.background,
                    onBackground = c.textPrimary,
                    surface = c.surface,
                    onSurface = c.textPrimary,
                    surfaceVariant = c.surfaceRaised,
                    onSurfaceVariant = c.textSecondary,
                    border = c.focus,
                    borderVariant = c.outline,
                    error = c.error,
                    inverseSurface = c.textPrimary,
                    inverseOnSurface = c.background,
                ),
            ) {
                // Material 3 (mobile) scheme too, for any shared component that uses androidx.compose.material3.
                MaterialTheme(colorScheme = mobileScheme(c)) {
                    ProvideContentColor(c.textPrimary, content)
                }
            }
        } else {
            MaterialTheme(colorScheme = mobileScheme(c)) {
                ProvideContentColor(c.textPrimary, content)
            }
        }
    }
}

/**
 * Default content colour for text/icons outside of surfaces (Material 3 and TV Material both default to black).
 * Design-system components derive secondary and accent colours from it.
 */
@Composable
private fun ProvideContentColor(color: Color, content: @Composable () -> Unit) {
    CompositionLocalProvider(
        LocalContentColor provides color,
        TvLocalContentColor provides color,
        content = content,
    )
}

private fun mobileScheme(c: TellyColors) = darkColorScheme(
    primary = c.accent,
    onPrimary = c.onAccent,
    primaryContainer = c.accentMuted,
    onPrimaryContainer = c.textPrimary,
    secondary = c.accentBright,
    onSecondary = c.onAccent,
    background = c.background,
    onBackground = c.textPrimary,
    surface = c.background,
    onSurface = c.textPrimary,
    surfaceVariant = c.surfaceRaised,
    onSurfaceVariant = c.textSecondary,
    surfaceContainerLowest = c.background,
    surfaceContainerLow = c.surface,
    surfaceContainer = c.surface,
    surfaceContainerHigh = c.surfaceRaised,
    surfaceContainerHighest = c.surfaceHigh,
    outline = c.outlineStrong,
    outlineVariant = c.outline,
    error = c.error,
    scrim = c.scrimStrong,
)

/** Simple Mode: thicker ring with a wider dark gap and a stronger scale, for viewers who sit far away. */
private val SimpleModeFocus = TellyFocus(ringWidth = 4.dp, ringGap = 3.dp, scale = 1.04f, scaleLarge = 1.08f, scaleSmall = 1.1f)

fun buildTheme(settings: AppSettings, isTv: Boolean, systemReducedMotion: Boolean): TellyTheme {
    val simple = settings.simpleMode
    val base = if (settings.theme == ThemeMode.TRUE_BLACK) TellyPalettes.TrueBlack else TellyPalettes.Dark
    val contrasted = if (settings.highContrast || simple) TellyPalettes.highContrast(base) else base
    // On TV, secondary text is read from ~3 m over video: use the lighter grey (12.7:1 instead of 9.1:1).
    val colors = if (isTv && !contrasted.isHighContrast) contrasted.copy(textSecondary = Palette.Fog200) else contrasted
    val reduced = simple || when (settings.motion) {
        MotionPreference.SYSTEM -> systemReducedMotion
        MotionPreference.REDUCED -> true
        MotionPreference.FULL -> false
    }
    // Simple Mode uses at least Large; Extra large applies when chosen (the larger wins, they do not multiply).
    val scale = settings.effectiveTextSize().scale
    val baseType = if (isTv) TellyTypeScales.Tv else TellyTypeScales.Mobile
    return TellyTheme(
        colors = colors,
        type = TellyTypeScales.scaled(baseType, scale),
        spacing = TellySpacing(),
        radius = TellyRadius(),
        motion = if (reduced) TellyMotion.Reduced else TellyMotion(),
        focus = if (simple) SimpleModeFocus else TellyFocus(),
        isTv = isTv,
        simpleMode = simple,
        timeouts = if (simple) TellyTimeouts.Simple else TellyTimeouts(),
        textScale = scale,
    )
}
