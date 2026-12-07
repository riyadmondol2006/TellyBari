package com.riyadm.tellybari.core.designsystem.brand

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.R
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.designsystem.theme.TellyColors

/** Fixed brand colours of the mark (identical to the launcher icon); they do not follow the theme. */
private object MarkColors {
    val BezelStart = Color(0xFF4FE0C4)
    val BezelEnd = Color(0xFF10A88F)
    val ScreenTop = Color(0xFF121A1E)
    val ScreenBottom = Color(0xFF07090A)
    val Play = Color(0xFFF2F6F5)
}

/**
 * The TellyBari mark: a house-shaped TV with a play symbol. Same geometry as the launcher icon.
 * Size it by height (or width); the aspect ratio is 78:74.
 *
 * @param contentDescription null when the app name is shown next to it (e.g. in [TellyBariLockup]).
 */
@Composable
fun TellyBariLogo(
    modifier: Modifier = Modifier,
    height: Dp = 48.dp,
    contentDescription: String? = stringResource(R.string.telly_brand_name),
) {
    val vector = remember { buildMark() }
    Image(imageVector = vector, contentDescription = contentDescription, modifier = modifier.height(height))
}

/**
 * The "TellyBari" wordmark (outlined Montserrat SemiBold) with the play-shaped dot on the "i".
 *
 * @param height overall height including the descender of the "y".
 */
@Composable
fun TellyBariWordmark(
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
    color: Color = Telly.colors.textPrimary,
    accent: Color = Telly.colors.accentBright,
    contentDescription: String? = stringResource(R.string.telly_brand_name),
) {
    val vector = remember(color, accent) { buildWordmark(color, accent) }
    Image(imageVector = vector, contentDescription = contentDescription, modifier = modifier.height(height))
}

/**
 * Horizontal lockup: mark + wordmark, with the wordmark's cap height centred on the mark's screen.
 * Use it for splash-like moments, About and empty states. [height] is the mark height.
 */
@Composable
fun TellyBariLockup(
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    colors: TellyColors = Telly.colors,
    contentDescription: String? = stringResource(R.string.telly_brand_name),
) {
    val vector = remember(colors.textPrimary, colors.accentBright) {
        buildLockup(colors.textPrimary, colors.accentBright)
    }
    // The lockup viewport is slightly taller than the mark (descender of the "y").
    val total = height * (Lockup.height / Lockup.markHeight)
    Image(imageVector = vector, contentDescription = contentDescription, modifier = modifier.height(total))
}

private fun ImageVector.Builder.markPaths() {
    addPath(
        pathData = addPathNodes(TellyBrandPaths.BEZEL),
        pathFillType = PathFillType.EvenOdd,
        fill = Brush.linearGradient(
            colors = listOf(MarkColors.BezelStart, MarkColors.BezelEnd),
            start = Offset(TellyBrandPaths.BEZEL_GRADIENT_START_X, TellyBrandPaths.BEZEL_GRADIENT_START_Y),
            end = Offset(TellyBrandPaths.BEZEL_GRADIENT_END_X, TellyBrandPaths.BEZEL_GRADIENT_END_Y),
        ),
    )
    addPath(
        pathData = addPathNodes(TellyBrandPaths.SCREEN),
        fill = Brush.linearGradient(
            colors = listOf(MarkColors.ScreenTop, MarkColors.ScreenBottom),
            start = Offset(0f, TellyBrandPaths.SCREEN_GRADIENT_START_Y),
            end = Offset(0f, TellyBrandPaths.SCREEN_GRADIENT_END_Y),
        ),
    )
    addPath(pathData = addPathNodes(TellyBrandPaths.PLAY), fill = SolidColor(MarkColors.Play))
}

private fun ImageVector.Builder.wordmarkPaths(color: Color, accent: Color) {
    addPath(pathData = addPathNodes(TellyBrandPaths.WORDMARK_LETTERS), fill = SolidColor(color))
    addPath(pathData = addPathNodes(TellyBrandPaths.WORDMARK_DOT), fill = SolidColor(accent))
}

private fun buildMark(): ImageVector = ImageVector.Builder(
    name = "TellyBariMark",
    defaultWidth = TellyBrandPaths.MARK_WIDTH.dp,
    defaultHeight = TellyBrandPaths.MARK_HEIGHT.dp,
    viewportWidth = TellyBrandPaths.MARK_WIDTH,
    viewportHeight = TellyBrandPaths.MARK_HEIGHT,
).apply { markPaths() }.build()

private fun buildWordmark(color: Color, accent: Color): ImageVector = ImageVector.Builder(
    name = "TellyBariWordmark",
    defaultWidth = TellyBrandPaths.WORDMARK_WIDTH.dp,
    defaultHeight = TellyBrandPaths.WORDMARK_HEIGHT.dp,
    viewportWidth = TellyBrandPaths.WORDMARK_WIDTH,
    viewportHeight = TellyBrandPaths.WORDMARK_HEIGHT,
).apply { wordmarkPaths(color, accent) }.build()

/** Lockup geometry in wordmark units; mirrors lockup() in branding/tools/build_branding.py. */
private object Lockup {
    const val markHeight = TellyBrandPaths.WORDMARK_CAP_HEIGHT * 1.62f
    const val markScale = markHeight / TellyBrandPaths.MARK_HEIGHT
    const val gap = markHeight * 0.30f
    const val baseline = TellyBrandPaths.SCREEN_CENTER_Y * markScale + TellyBrandPaths.WORDMARK_CAP_HEIGHT / 2f
    const val wordTop = baseline - TellyBrandPaths.WORDMARK_BASELINE
    const val wordX = TellyBrandPaths.MARK_WIDTH * markScale + gap

    // Union of mark (0..markHeight) and wordmark (wordTop..wordTop+height); wordTop is >= 0 for this geometry.
    val top: Float = minOf(0f, wordTop)
    val height: Float = maxOf(markHeight, wordTop + TellyBrandPaths.WORDMARK_HEIGHT) - top
    val width: Float = wordX + TellyBrandPaths.WORDMARK_WIDTH
}

private fun buildLockup(color: Color, accent: Color): ImageVector = ImageVector.Builder(
    name = "TellyBariLockup",
    defaultWidth = Lockup.width.dp,
    defaultHeight = Lockup.height.dp,
    viewportWidth = Lockup.width,
    viewportHeight = Lockup.height,
).apply {
    group(name = "mark", translationY = -Lockup.top, scaleX = Lockup.markScale, scaleY = Lockup.markScale) {
        markPaths()
    }
    group(name = "wordmark", translationX = Lockup.wordX, translationY = Lockup.wordTop - Lockup.top) {
        wordmarkPaths(color, accent)
    }
}.build()
