package com.riyadm.tellybari.feature.mobile.common

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import java.util.Locale

/*
 * Numbers in Latin digits (0–9) in every language. TellyBari's rule: a number always looks the same — the channel
 * numbers, the clock times and the remote all use 0–9 — so "36 min left" is "আর 36 মিনিট" in Bengali, never
 * "আর ৩৬ মিনিট" next to "1:30 PM". Android's `getString(id, args)` formats `%d` in the UI language, which gives
 * Bengali digits; these helpers take the localized pattern (word order, plural form) from the resources as usual and
 * only write the numbers with Locale.ROOT digits. Text arguments (%s: names, titles) are inserted unchanged.
 *
 * Private to :feature:mobile for now: a shared helper in :core:ui is planned; when it lands, these calls can be
 * swapped for it one to one.
 */

/** [pattern] (a resource string with `%1$d`, `%1$s` …) formatted with Latin digits. */
fun latinFormat(pattern: String, vararg args: Any?): String = String.format(Locale.ROOT, pattern, *args)

/** `getString(id, args)` with Latin digits in every language. */
fun Resources.latinString(@StringRes id: Int, vararg args: Any?): String = latinFormat(getString(id), *args)

/** `getQuantityString(id, count, args)` with Latin digits; the plural form still follows the UI language. */
fun Resources.latinQuantityString(@PluralsRes id: Int, count: Int, vararg args: Any?): String =
    latinFormat(getQuantityString(id, count), *args)

/** [stringResource] with Latin digits in every language. */
@Composable
@ReadOnlyComposable
fun latinStringResource(@StringRes id: Int, vararg args: Any?): String = latinFormat(stringResource(id), *args)

/** [pluralStringResource] with Latin digits; the plural form still follows the UI language. */
@Composable
@ReadOnlyComposable
fun latinPluralStringResource(@PluralsRes id: Int, count: Int, vararg args: Any?): String =
    latinFormat(pluralStringResource(id, count), *args)

/**
 * Text produced by the platform in the UI language (e.g. `DateUtils` "৫ মিনিট আগে") with every decimal digit
 * written as 0–9. Only for text made of numbers and words from the system, never for names or titles.
 */
fun latinDigits(text: CharSequence): String = buildString(text.length) {
    for (ch in text) {
        val digit = if (ch.isDigit()) ch.digitToIntOrNull() else null
        append(if (digit != null) '0' + digit else ch)
    }
}
