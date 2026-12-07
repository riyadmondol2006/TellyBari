package com.riyadm.tellybari.core.designsystem.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.delay
import coil3.compose.LocalPlatformContext
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.riyadm.tellybari.core.designsystem.R
import com.riyadm.tellybari.core.designsystem.icon.TellyIcons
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
 * - The image is contain-fitted with padding; while it loads only the plate is shown, and the monogram appears if
 *   loading takes longer than ~1 s.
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
            // Slow hosts: show the monogram after a short wait so the plate never sits empty; the logo replaces it
            // when it arrives. Cached logos load well within the wait, so normally nothing flashes.
            var loaded by remember(safeUrl) { mutableStateOf(false) }
            var slow by remember(safeUrl) { mutableStateOf(false) }
            LaunchedEffect(safeUrl) {
                delay(SLOW_LOGO_MILLIS)
                slow = true
            }
            if (slow && !loaded) Monogram(name = name, size = size)
            val context = LocalPlatformContext.current
            val motion = Telly.motion
            val isTv = Telly.isTv
            val request = remember(safeUrl, context, motion.reduced, isTv) {
                ImageRequest.Builder(context)
                    .data(safeUrl)
                    // No crossfade on TV (as in the TV ImageLoader): cheap boxes, logos appear at once while scrolling.
                    .crossfade(if (isTv) 0 else motion.duration(motion.medium))
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                onSuccess = { loaded = true },
                onError = { failed = true },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(size * 0.12f),
            )
        }
    }
}

private const val SLOW_LOGO_MILLIS = 1_200L

/** Near-white plate for [ChannelLogoPlate.Light] (Fog200-ish, softer than pure white on a dark UI). */
private val LightPlate = Color(0xFFE3E9E8)

@Composable
private fun Monogram(name: String, size: Dp) {
    val monogram = remember(name) { monogram(name) }
    val (container, ink) = remember(name) { monogramTint(name) }
    val fontScale = LocalDensity.current.fontScale
    // Size the letters to the plate, independent of the user's font scale, so they never overflow it.
    val factor = if (monogram.clusters <= 1) 0.44f else 0.36f
    Box(Modifier.fillMaxSize().background(container), contentAlignment = Alignment.Center) {
        if (monogram.text.isEmpty()) {
            // No usable name either: a neutral TV glyph rather than an empty tile.
            Icon(TellyIcons.Tv, contentDescription = null, tint = ink, modifier = Modifier.size(size * 0.5f))
        } else {
            Text(
                text = monogram.text,
                color = ink,
                fontSize = (size.value * factor / fontScale).sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
                maxLines = 1,
                softWrap = false,
            )
        }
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
 * Monogram initials for a channel name.
 *
 * - Scripts with letter case (Latin, Cyrillic, Greek) and digits: first grapheme of the first two words, upper-cased
 *   ("Riverside News" -> "RN").
 * - Other scripts (Bengali and other Indic scripts, Arabic, CJK): the first grapheme cluster only, kept whole —
 *   combining marks stay with their base letter and conjuncts joined by a virama/ZWJ are not split
 *   ("ক্ষণিকা বাংলা" -> "ক্ষ", "টিভি" -> "টি"), independent of the device's ICU version.
 */
internal fun monogramInitials(name: String): String = monogram(name).text

/** Initials plus how many grapheme clusters they contain (0, 1 or 2), for sizing. */
internal data class MonogramText(val text: String, val clusters: Int)

internal fun monogram(name: String): MonogramText {
    val words = name.trim()
        .split(WordSeparators)
        .filter { w -> w.codePoints().anyMatch { Character.isLetterOrDigit(it) } }
    if (words.isEmpty()) return MonogramText("", 0)
    val first = firstGrapheme(words[0])
    val cased = first.isNotEmpty() && first.codePointAt(0).let { Character.isDigit(it) || hasCase(it) }
    val second = if (cased && words.size > 1) firstGrapheme(words[1]) else ""
    val clusters = (if (first.isEmpty()) 0 else 1) + (if (second.isEmpty()) 0 else 1)
    return MonogramText((first + second).uppercase(Locale.ROOT), clusters)
}

private fun hasCase(codePoint: Int): Boolean =
    Character.isUpperCase(codePoint) || Character.isLowerCase(codePoint) || Character.isTitleCase(codePoint)

private val WordSeparators = Regex("[\\s\\-_.,:;/|()\\[\\]{}+&]+")

private fun firstGrapheme(word: String): String {
    var start = 0
    while (start < word.length && !Character.isLetterOrDigit(word.codePointAt(start))) {
        start += Character.charCount(word.codePointAt(start))
    }
    if (start >= word.length) return ""
    val iterator = BreakIterator.getCharacterInstance(Locale.ROOT)
    iterator.setText(word)
    var end = iterator.following(start).let { if (it == BreakIterator.DONE) word.length else it }
    // Extend explicitly so the result does not depend on the platform's grapheme rules.
    while (end < word.length) {
        val next = word.codePointAt(end)
        val joinsNext = word[end - 1].isJoiner()
        if (!joinsNext && !isCombiningMark(next) && next != ZERO_WIDTH_JOINER.code) break
        end += Character.charCount(next)
    }
    return word.substring(start, end)
}

private fun isCombiningMark(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
    Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> true
    else -> false
}

private const val ZERO_WIDTH_JOINER = '\u200D'

/** Virama (halant) of the major Indic scripts, and the zero-width joiner. */
private fun Char.isJoiner(): Boolean = this == ZERO_WIDTH_JOINER || this in Viramas

private val Viramas = charArrayOf(
    '\u094D', // Devanagari
    '\u09CD', // Bengali
    '\u0A4D', // Gurmukhi
    '\u0ACD', // Gujarati
    '\u0B4D', // Oriya
    '\u0BCD', // Tamil
    '\u0C4D', // Telugu
    '\u0CCD', // Kannada
    '\u0D4D', // Malayalam
)
