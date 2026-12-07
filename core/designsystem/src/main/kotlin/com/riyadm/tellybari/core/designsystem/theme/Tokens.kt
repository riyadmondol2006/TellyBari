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

/**
 * Raw palette. Feature code uses [TellyColors] roles, not these. Brand assets (launcher icon, banner, splash) are
 * generated from the same values by branding/tools/build_branding.py and mirrored in app/src/main/res/values/colors.xml.
 * Contrast ratios quoted below are WCAG 2.x, computed with branding/tools/contrast.py.
 */
internal object Palette {
    // Near-black, slightly cool charcoal ramp.
    val Ink950 = Color(0xFF07090A)
    val Ink900 = Color(0xFF0B0E10)
    val Ink850 = Color(0xFF101417)
    val Ink800 = Color(0xFF141A1D)
    val Ink750 = Color(0xFF1A2125)
    val Ink700 = Color(0xFF212A2F)
    /** Focused surface ("lift"): Fog50 text 10.6:1, Fog300 5.4:1. */
    val Ink650 = Color(0xFF2E3B42)
    val Ink600 = Color(0xFF2C373D)
    val Ink500 = Color(0xFF3C4A51)

    // Text greys. On Ink900: Fog50 17.8:1, Fog200 12.7:1, Fog300 9.1:1, Fog500 5.5:1 (but only 4.1:1 on Ink700,
    // so Fog500 is for large or non-essential text only).
    val Fog50 = Color(0xFFF2F6F5)
    val Fog200 = Color(0xFFC9D3D2)
    val Fog300 = Color(0xFFA7B4B3)
    val Fog500 = Color(0xFF7D8B8B)

    // Teal / emerald accent ramp.
    val Teal200 = Color(0xFF7EEBD6)
    val Teal300 = Color(0xFF4FE0C4)
    val Teal400 = Color(0xFF19C3A6)
    /** End of the logo gradient (Teal300 -> Teal500). */
    val Teal500 = Color(0xFF10A88F)
    val Teal600 = Color(0xFF0E8F7A)
    val Teal800 = Color(0xFF0A4F45)
    val Teal950 = Color(0xFF04201B)

    /** White text on it 4.7:1 (the previous #FF5A5F was only 3.1:1); 4.1:1 against Ink900. */
    val LiveRed = Color(0xFFD93036)
    val Amber = Color(0xFFFFC857)
    val ErrorRed = Color(0xFFFF7A7A)
    val Warning = Color(0xFFFFB547)
    val White = Color(0xFFFFFFFF)
    val Black = Color(0xFF000000)
}

/**
 * Monogram tints for channels without a usable logo: (container, initials). Muted hues spaced around the wheel so
 * neighbouring rows rarely match, all harmonious with the teal accent. Initials contrast 7.3:1 to 8.6:1.
 */
object TellyMonogramPalette {
    val tints: List<Pair<Color, Color>> = listOf(
        Color(0xFF12443D) to Color(0xFF8FEEDB), // teal
        Color(0xFF173A57) to Color(0xFFA9D3F5), // blue
        Color(0xFF28315C) to Color(0xFFBCC4F7), // indigo
        Color(0xFF3B2B57) to Color(0xFFD6C4F5), // violet
        Color(0xFF4D2333) to Color(0xFFF6BFCE), // rose
        Color(0xFF46340F) to Color(0xFFF5D48E), // amber
        Color(0xFF25401F) to Color(0xFFBFE3A1), // green
        Color(0xFF2A353B) to Color(0xFFCDD7D6), // slate
    )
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
    /** Container of a focused row/card/chip ("surface lift"). Always paired with the focus ring and scale. */
    val surfaceFocused: Color = Palette.Ink650,
    /** Content on [surfaceFocused]. */
    val onSurfaceFocused: Color = Palette.Fog50,
    /** Container of a selected-but-not-focused item (also shown with a check / selection bar, never colour alone). */
    val selected: Color = Palette.Teal800,
    val onSelected: Color = Palette.Fog50,
    /** Logo gradient, for brand moments only (splash-like screens, empty states). */
    val brandGradientStart: Color = Palette.Teal300,
    val brandGradientEnd: Color = Palette.Teal500,
)

object TellyPalettes {
    val Dark = TellyColors(
        background = Palette.Ink900,
        surface = Palette.Ink850,
        surfaceRaised = Palette.Ink750,
        surfaceHigh = Palette.Ink700,
        // 80 % keeps Fog300 secondary text at >= 5.3:1 even over a pure-white video frame (70 % gave 3.6:1).
        // 88 % (UX review: 80 % let bright video bleed through panels). Fog300 stays >= 7:1 over a white frame.
        scrim = Color(0xE0070A0B),
        scrimStrong = Color(0xF0070A0B),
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
        scrim = Color(0xE0000000),
        scrimStrong = Color(0xF5000000),
        surfaceFocused = Color(0xFF2A3135),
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
        // Inverse focus: the focused item turns near-white with near-black content (18.3:1).
        surfaceFocused = Palette.Fog50,
        onSurfaceFocused = Palette.Ink950,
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
    /**
     * Content padding for lazy lists/grids of focusable items on TV, so the focus ring (gap + width) and the focus
     * scale are never clipped by the list viewport.
     */
    val listFocusPadding: Dp = 16.dp,
    /**
     * Height of the fade at the top / bottom edge of a TV list that can scroll further, so rows that run under a header,
     * a footer or the screen edge fade out instead of being sliced mid-glyph. Never a blur.
     */
    val listEdgeFade: Dp = 24.dp,
)

@Immutable
data class TellyRadius(
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    val pill: Dp = 999.dp,
    /** Badges and other tiny elements. */
    val xs: Dp = 4.dp,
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
    /** Period of looping indicators (now-playing bars, loading). They are static under reduced motion. */
    val ambient: Int = 1100,
) {
    fun duration(ms: Int): Int = if (reduced) 0 else ms

    companion object {
        val EmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
        val EmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)
        val Standard: Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)
        val Reduced = TellyMotion(reduced = true)
    }
}

/**
 * How long things stay on screen by themselves. Unlike [TellyMotion] durations these never collapse under reduced
 * motion: they give the viewer time to read and react.
 */
@Immutable
data class TellyTimeouts(
    /** The TV playback controls hide after this long without a key press. */
    val controlsHideMs: Long = 10_000L,
    /**
     * After the controls hid by themselves, D-pad presses are ignored for this long: a press meant for the bar must not
     * change the channel or open a panel instead.
     */
    val afterAutoHideKeyGuardMs: Long = 1_000L,
    /** A one-line tip (e.g. where Simple Mode is) stays this long. */
    val tipMs: Long = 10_000L,
) {
    companion object {
        /** Simple Mode: more time to read and to reach the remote. */
        val Simple = TellyTimeouts(controlsHideMs = 15_000L)
    }
}

/**
 * Focus treatment. Focus = ring (with a dark gap so it reads on any background) + scale + surface lift
 * ([TellyColors.surfaceFocused]). Selected and now-playing use distinct icons/labels/shapes, never colour alone.
 */
@Immutable
data class TellyFocus(
    val ringWidth: Dp = 3.dp,
    val ringGap: Dp = 2.dp,
    /** List rows and other wide items. */
    val scale: Float = 1.03f,
    /** Cards and tiles. */
    val scaleLarge: Float = 1.06f,
    /** Small controls: buttons, chips, icon buttons. */
    val scaleSmall: Float = 1.08f,
) {
    /** How far the ring extends outside the item's bounds. */
    val outset: Dp get() = ringGap + ringWidth
}
