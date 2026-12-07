package com.riyadm.tellybari.core.designsystem.theme

import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.ThemeMode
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
                MaterialTheme(colorScheme = mobileScheme(c), content = content)
            }
        } else {
            MaterialTheme(colorScheme = mobileScheme(c), content = content)
        }
    }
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

fun buildTheme(settings: AppSettings, isTv: Boolean, systemReducedMotion: Boolean): TellyTheme {
    val simple = settings.simpleMode
    val base = if (settings.theme == ThemeMode.TRUE_BLACK) TellyPalettes.TrueBlack else TellyPalettes.Dark
    val colors = if (settings.highContrast || simple) TellyPalettes.highContrast(base) else base
    val reduced = simple || when (settings.motion) {
        MotionPreference.SYSTEM -> systemReducedMotion
        MotionPreference.REDUCED -> true
        MotionPreference.FULL -> false
    }
    val scale = maxOf(settings.textSize.scale, if (simple) 1.15f else 1f)
    val baseType = if (isTv) TellyTypeScales.Tv else TellyTypeScales.Mobile
    return TellyTheme(
        colors = colors,
        type = TellyTypeScales.scaled(baseType, scale),
        spacing = TellySpacing(),
        radius = TellyRadius(),
        motion = if (reduced) TellyMotion.Reduced else TellyMotion(),
        focus = if (simple) TellyFocus(ringWidth = 4.dp, scale = 1.05f, scaleLarge = 1.07f) else TellyFocus(),
        isTv = isTv,
        simpleMode = simple,
    )
}
