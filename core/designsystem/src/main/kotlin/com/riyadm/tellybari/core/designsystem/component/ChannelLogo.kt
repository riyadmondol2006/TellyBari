package com.riyadm.tellybari.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.riyadm.tellybari.core.designsystem.R
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.designsystem.theme.TellyMonogramPalette
import java.text.BreakIterator
import java.util.Locale

enum class ChannelLogoShape { Rounded, Circle }

/**
 * Plate behind the logo. [Dark] blends with the cinematic UI (default, lists); [Light] guarantees that dark,
 * transparent logos stay visible (grids where the logo is the main identifier).
 */
enum class ChannelLogoPlate { Dark, Light }

/**
 * A channel logo in a fixed-size plate, so rows never jump while images load.
 *
 * - The image is contain-fitted with padding; while it loads only the plate is shown (no flashing placeholder).
 * - Missing, non-http(s) or broken logos fall back to a monogram: up to two initials (grapheme-cluster aware, so
 *   Bengali conjuncts and vowel signs stay intact) on a tint chosen deterministically from the name.
 *
 * @param contentDescription null when the channel name is already announced next to the logo (the usual case).
 */
@Composable
fun ChannelLogo(
    url: String?,
    name: String,
    modifier: Modifier = Modifier,
    size: Dp = if (Telly.isTv) 56.dp else 44.dp,
    shape: ChannelLogoShape = ChannelLogoShape.Rounded,
    plate: ChannelLogoPlate = ChannelLogoPlate.Dark,
    contentDescription: String? = null,
) {
    val safeUrl = remember(url) { url?.trim()?.takeIf(::isAllowedLogoUrl) }
    var failed by remember(safeUrl) { mutableStateOf(false) }
    val clip: Shape = when (shape) {
        ChannelLogoShape.Rounded -> RoundedCornerShape(size * 0.22f)
        ChannelLogoShape.Circle -> CircleShape
    }
    val plateColor = when (plate) {
        ChannelLogoPlate.Dark -> Telly.colors.surfaceHigh
        ChannelLogoPlate.Light -> LightPlate
    }
    val description = contentDescription?.let { stringResource(R.string.telly_cd_channel_logo, it) }
    val semantics = if (description != null) {
        Modifier.clearAndSetSemantics { this.contentDescription = description }
    } else {
        Modifier.clearAndSetSemantics { }
    }
    Box(
        modifier = modifier
            .then(semantics)
            .size(size)
            .clip(clip)
            .background(plateColor),
        contentAlignment = Alignment.Center,
    ) {
        if (safeUrl == null || failed) {
            Monogram(name = name, size = size)
        } else {
            val context = LocalPlatformContext.current
            val motion = Telly.motion
            val request = remember(safeUrl, context, motion.reduced) {
                ImageRequest.Builder(context)
                    .data(safeUrl)
                    .crossfade(motion.duration(motion.medium))
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onError = { failed = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(size * 0.12f),
            )
        }
    }
}

/** Near-white plate for [ChannelLogoPlate.Light] (Fog200-ish, softer than pure white on a dark UI). */
private val LightPlate = Color(0xFFE3E9E8)

@Composable
private fun Monogram(name: String, size: Dp) {
    val initials = remember(name) { monogramInitials(name) }
    val (container, ink) = remember(name) { monogramTint(name) }
    val fontScale = LocalDensity.current.fontScale
    // Size the letters to the plate, independent of the user's font scale, so they never overflow it.
    val factor = if (initials.length <= 1) 0.46f else 0.36f
    Box(Modifier.fillMaxSize().background(container), contentAlignment = Alignment.Center) {
        Text(
            text = initials,
            color = ink,
            fontSize = (size.value * factor / fontScale).sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Only remote http(s) logos are loaded; anything else (file:, content:, data:, javascript:) shows the monogram. */
internal fun isAllowedLogoUrl(url: String): Boolean =
    url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

/** Deterministic (container, initials colour) pair for a channel name. */
internal fun monogramTint(name: String): Pair<Color, Color> {
    val tints = TellyMonogramPalette.tints
    val key = name.trim().lowercase(Locale.ROOT)
    return tints[Math.floorMod(key.hashCode(), tints.size)]
}

/**
 * Up to two initials: the first grapheme cluster of the first two words. Grapheme clusters keep combining marks
 * (e.g. Bengali vowel signs) with their base letter; clusters that end in a virama or ZWJ are extended so
 * conjuncts are not split on older ICU versions. Latin initials are upper-cased.
 */
internal fun monogramInitials(name: String): String {
    val words = name.trim()
        .split(WordSeparators)
        .filter { w -> w.codePoints().anyMatch { Character.isLetterOrDigit(it) } }
    if (words.isEmpty()) return ""
    val first = firstGrapheme(words[0])
    val second = if (words.size > 1) firstGrapheme(words[1]) else ""
    return (first + second).uppercase(Locale.ROOT)
}

private val WordSeparators = Regex("[\\s\\-_.,:;/|()\\[\\]{}+&]+")

private fun firstGrapheme(word: String): String {
    var start = 0
    while (start < word.length && !Character.isLetterOrDigit(word.codePointAt(start))) {
        start += Character.charCount(word.codePointAt(start))
    }
    if (start >= word.length) return ""
    val it = BreakIterator.getCharacterInstance(Locale.ROOT)
    it.setText(word)
    var end = it.following(start)
    while (end != BreakIterator.DONE && end < word.length && word[end - 1].isJoiner()) {
        end = it.next()
    }
    if (end == BreakIterator.DONE) end = word.length
    return word.substring(start, end)
}

/** Virama (halant) of the major Indic scripts, and the zero-width joiner. */
private fun Char.isJoiner(): Boolean = this == '‍' || this in Viramas

private val Viramas = charArrayOf(
    '्', // Devanagari
    '্', // Bengali
    '੍', // Gurmukhi
    '્', // Gujarati
    '୍', // Oriya
    '்', // Tamil
    '్', // Telugu
    '್', // Kannada
    '്', // Malayalam
)
