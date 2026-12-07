package com.riyadm.tellybari.core.designsystem.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/**
 * Type scale. Uses the platform sans-serif so Bengali (and every other script) falls back to the system's
 * Noto fonts with correct shaping — a bundled Latin-only font would break Bengali conjuncts.
 *
 * Two scales: TV (10-foot, readable at ~3 m on a 960x540dp canvas) and mobile. Both scale with the user's
 * text-size setting on top of the system font scale.
 */
@Immutable
data class TellyTypography(
    /** Huge channel number in the zap banner / number entry. */
    val channelNumberHero: TextStyle,
    /** Screen titles and the channel name in the zap banner. */
    val display: TextStyle,
    val headline: TextStyle,
    val title: TextStyle,
    /** List rows: channel names. */
    val rowTitle: TextStyle,
    val body: TextStyle,
    val bodyStrong: TextStyle,
    /** Secondary info: now-playing, country. */
    val caption: TextStyle,
    /** Chips, badges ("LIVE", "HD"). */
    val label: TextStyle,
    /** Tabular channel numbers in lists. */
    val number: TextStyle,
)

private val Sans = FontFamily.SansSerif

private fun style(size: TextUnit, weight: FontWeight, lineHeight: TextUnit, tracking: TextUnit = 0.em) =
    TextStyle(fontFamily = Sans, fontSize = size, fontWeight = weight, lineHeight = lineHeight, letterSpacing = tracking)

object TellyTypeScales {
    val Tv = TellyTypography(
        channelNumberHero = style(56.sp, FontWeight.Bold, 60.sp, (-0.02).em),
        display = style(34.sp, FontWeight.SemiBold, 42.sp, (-0.01).em),
        headline = style(26.sp, FontWeight.SemiBold, 32.sp),
        title = style(22.sp, FontWeight.Medium, 28.sp),
        rowTitle = style(20.sp, FontWeight.Medium, 26.sp),
        body = style(18.sp, FontWeight.Normal, 26.sp),
        bodyStrong = style(18.sp, FontWeight.SemiBold, 26.sp),
        // Readable from ~3 m by older viewers (UX review): nothing on TV is smaller than 16 sp.
        caption = style(18.sp, FontWeight.Normal, 24.sp),
        label = style(16.sp, FontWeight.SemiBold, 20.sp, 0.04.em),
        number = style(20.sp, FontWeight.SemiBold, 26.sp).copy(fontFeatureSettings = "tnum"),
    )

    val Mobile = TellyTypography(
        channelNumberHero = style(44.sp, FontWeight.Bold, 48.sp, (-0.02).em),
        display = style(28.sp, FontWeight.SemiBold, 34.sp, (-0.01).em),
        headline = style(22.sp, FontWeight.SemiBold, 28.sp),
        title = style(18.sp, FontWeight.SemiBold, 24.sp),
        rowTitle = style(16.sp, FontWeight.Medium, 22.sp),
        body = style(15.sp, FontWeight.Normal, 22.sp),
        bodyStrong = style(15.sp, FontWeight.SemiBold, 22.sp),
        caption = style(13.sp, FontWeight.Normal, 18.sp),
        label = style(12.sp, FontWeight.SemiBold, 16.sp, 0.04.em),
        number = style(15.sp, FontWeight.SemiBold, 20.sp).copy(fontFeatureSettings = "tnum"),
    )

    fun scaled(base: TellyTypography, factor: Float): TellyTypography {
        if (factor == 1f) return base
        fun TextStyle.s() = copy(fontSize = fontSize * factor, lineHeight = lineHeight * factor)
        return TellyTypography(
            channelNumberHero = base.channelNumberHero.s(),
            display = base.display.s(),
            headline = base.headline.s(),
            title = base.title.s(),
            rowTitle = base.rowTitle.s(),
            body = base.body.s(),
            bodyStrong = base.bodyStrong.s(),
            caption = base.caption.s(),
            label = base.label.s(),
            number = base.number.s(),
        )
    }
}
