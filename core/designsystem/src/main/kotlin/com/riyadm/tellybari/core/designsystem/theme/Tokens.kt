package com.riyadm.tellybari.core.designsystem.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * TellyBari design tokens. Every colour, size, radius and duration used by the UI comes from here so that
 * TV and mobile share one visual language. Do not hard-code values in feature modules.
 */

/** Raw palette. Feature code uses [TellyColors] roles, not these. */
internal object Palette {
    // Near-black, slightly cool charcoal ramp.
    val Ink950 = Color(0xFF07090A)
    val Ink900 = Color(0xFF0B0E10)
    val Ink850 = Color(0xFF101417)
    val Ink800 = Color(0xFF141A1D)
    val Ink750 = Color(0xFF1A2125)
    val Ink700 = Color(0xFF212A2F)
    val Ink600 = Color(0xFF2C373D)
    val Ink500 = Color(0xFF3C4A51)

    // Text greys (checked for >= 4.5:1 on Ink900 except Fog500 which is for large/decorative text only).
    val Fog50 = Color(0xFFF2F6F5)
    val Fog200 = Color(0xFFC9D3D2)
    val Fog300 = Color(0xFFA7B4B3)
    val Fog500 = Color(0xFF7D8B8B)

    // Teal / emerald accent ramp.
    val Teal200 = Color(0xFF7EEBD6)
    val Teal300 = Color(0xFF4FE0C4)
    val Teal400 = Color(0xFF19C3A6)
    val Teal600 = Color(0xFF0E8F7A)
    val Teal800 = Color(0xFF0A4F45)
    val Teal950 = Color(0xFF04201B)

    val LiveRed = Color(0xFFFF5A5F)
    val Amber = Color(0xFFFFC857)
    val ErrorRed = Color(0xFFFF7A7A)
    val Warning = Color(0xFFFFB547)
    val White = Color(0xFFFFFFFF)
    val Black = Color(0xFF000000)
}

/** Semantic colour roles. */
@Immutable
data class TellyColors(
    val background: Color,
    /** Sidebars, panels, cards at rest. */
    val surface: Color,
    /** Raised elements on [surface]: chips, list rows at rest on TV. */
    val surfaceRaised: Color,
    /** Highest elevation: dialogs, focused row backgrounds. */
    val surfaceHigh: Color,
    /** Video overlays: scrims drawn over live video. Partially transparent. */
    val scrim: Color,
    val scrimStrong: Color,
    val outline: Color,
    val outlineStrong: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    /** Only for large text (>= 18sp) or non-essential decoration. */
    val textTertiary: Color,
    val accent: Color,
    val accentBright: Color,
    val accentMuted: Color,
    val onAccent: Color,
    /** Focus ring. Always paired with a shape/scale change — never colour alone. */
    val focus: Color,
    val focusInner: Color,
    val live: Color,
    val onLive: Color,
    val favorite: Color,
    val error: Color,
    val warning: Color,
    val isTrueBlack: Boolean,
    val isHighContrast: Boolean,
)

object TellyPalettes {
    val Dark = TellyColors(
        background = Palette.Ink900,
        surface = Palette.Ink850,
        surfaceRaised = Palette.Ink750,
        surfaceHigh = Palette.Ink700,
        scrim = Color(0xB3070A0B),
        scrimStrong = Color(0xE6070A0B),
        outline = Palette.Ink600,
        outlineStrong = Palette.Ink500,
        textPrimary = Palette.Fog50,
        textSecondary = Palette.Fog300,
        textTertiary = Palette.Fog500,
        accent = Palette.Teal400,
        accentBright = Palette.Teal300,
        accentMuted = Palette.Teal800,
        onAccent = Palette.Teal950,
        focus = Palette.Teal300,
        focusInner = Palette.Ink950,
        live = Palette.LiveRed,
        onLive = Palette.White,
        favorite = Palette.Amber,
        error = Palette.ErrorRed,
        warning = Palette.Warning,
        isTrueBlack = false,
        isHighContrast = false,
    )

    /** OLED true-black variant. */
    val TrueBlack = Dark.copy(
        background = Palette.Black,
        surface = Color(0xFF0A0B0C),
        surfaceRaised = Color(0xFF141718),
        surfaceHigh = Color(0xFF1C2022),
        scrim = Color(0xC7000000),
        scrimStrong = Color(0xF0000000),
        isTrueBlack = true,
    )

    /** High-contrast overlay applied on top of Dark or TrueBlack. */
    fun highContrast(base: TellyColors) = base.copy(
        outline = Palette.Fog300,
        outlineStrong = Palette.White,
        textPrimary = Palette.White,
        textSecondary = Palette.Fog50,
        textTertiary = Palette.Fog200,
        accent = Palette.Teal300,
        accentBright = Palette.Teal200,
        focus = Palette.White,
        focusInner = Palette.Black,
        scrim = Color(0xE6000000),
        scrimStrong = Color(0xF5000000),
        isHighContrast = true,
    )
}

/** 4dp spacing grid. */
@Immutable
data class TellySpacing(
    val xxs: Dp = 2.dp,
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val xxl: Dp = 32.dp,
    val xxxl: Dp = 48.dp,
    /** TV overscan-safe insets (Android TV guideline: 48dp horizontal, 27dp vertical at 960x540dp). */
    val tvSafeHorizontal: Dp = 48.dp,
    val tvSafeVertical: Dp = 27.dp,
    /** Minimum touch target on mobile. */
    val minTouchTarget: Dp = 48.dp,
)

@Immutable
data class TellyRadius(
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val pill: Dp = 999.dp,
)

/**
 * Motion tokens. Durations collapse to 0 (instant) when reduced motion is active, so animations never delay
 * a remote-control response.
 */
@Immutable
data class TellyMotion(
    val fast: Int = 150,
    val medium: Int = 200,
    val slow: Int = 250,
    val enter: Easing = EmphasizedDecelerate,
    val exit: Easing = EmphasizedAccelerate,
    val standard: Easing = Standard,
    val reduced: Boolean = false,
) {
    fun duration(ms: Int): Int = if (reduced) 0 else ms

    companion object {
        val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
        val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
        val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
        val Reduced = TellyMotion(reduced = true)
    }
}

/** Focus treatment. Focus = ring + scale + surface lift; selection/playing use distinct icons/labels too. */
@Immutable
data class TellyFocus(
    val ringWidth: Dp = 3.dp,
    val ringGap: Dp = 2.dp,
    val scale: Float = 1.04f,
    val scaleLarge: Float = 1.06f,
)
