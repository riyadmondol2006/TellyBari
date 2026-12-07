package com.riyadm.tellybari.core.ui.text

import android.content.Context
import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources
import androidx.core.os.ConfigurationCompat
import java.text.DecimalFormatSymbols
import java.util.Locale

/**
 * Numbers in TellyBari use Latin digits (0–9) in every language, so they match the remote's buttons and the keypad.
 * Android formats `%d` with the language's own digits (Bengali: "আর ৩৬ মিনিট"), so every resource string or plural that
 * takes a number is formatted through these helpers instead of `stringResource(id, n)` / `getString(id, n)`:
 *
 * - Compose: [latinStringResource], [latinPluralResource]
 * - Elsewhere: [Resources.latinString], [Resources.latinQuantityString] (and the [Context] shortcuts)
 *
 * Only the digits change: the text, the plural form ("one" / "other") and separators stay those of the language.
 */
object LatinDigits {
    @Volatile
    private var cache: Pair<Locale, Locale>? = null

    /** [locale] with Latin digits (`-u-nu-latn`); [Locale.ROOT] if the platform ignores that keyword. */
    fun locale(locale: Locale): Locale {
        cache?.let { (from, to) -> if (from == locale) return to }
        val result = when {
            usesLatinDigits(locale) -> locale
            else -> {
                val latn = runCatching { Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("nu", "latn").build() }.getOrNull()
                if (latn != null && usesLatinDigits(latn)) latn else Locale.ROOT
            }
        }
        cache = locale to result
        return result
    }

    /** `String.format` with Latin digits, keeping the rest of [locale]'s conventions. */
    fun format(locale: Locale, format: String, vararg args: Any?): String = String.format(locale(locale), format, *args)

    private fun usesLatinDigits(locale: Locale): Boolean = DecimalFormatSymbols.getInstance(locale).zeroDigit == '0'
}

private val Resources.firstLocale: Locale
    get() = ConfigurationCompat.getLocales(configuration)[0] ?: Locale.getDefault()

/** Like [Resources.getString] with arguments, but numbers always use Latin digits. */
fun Resources.latinString(@StringRes id: Int, vararg args: Any?): String =
    if (args.isEmpty()) getString(id) else LatinDigits.format(firstLocale, getString(id), *args)

/** Like [Resources.getQuantityString] with arguments, but numbers always use Latin digits. */
fun Resources.latinQuantityString(@PluralsRes id: Int, quantity: Int, vararg args: Any?): String =
    if (args.isEmpty()) getQuantityString(id, quantity) else LatinDigits.format(firstLocale, getQuantityString(id, quantity), *args)

fun Context.latinString(@StringRes id: Int, vararg args: Any?): String = resources.latinString(id, *args)

fun Context.latinQuantityString(@PluralsRes id: Int, quantity: Int, vararg args: Any?): String =
    resources.latinQuantityString(id, quantity, *args)

/** `stringResource(id, args)` with Latin digits. */
@Composable
@ReadOnlyComposable
fun latinStringResource(@StringRes id: Int, vararg args: Any?): String = LocalResources.current.latinString(id, *args)

/** `pluralStringResource(id, count, args)` with Latin digits. */
@Composable
@ReadOnlyComposable
fun latinPluralResource(@PluralsRes id: Int, count: Int, vararg args: Any?): String =
    LocalResources.current.latinQuantityString(id, count, *args)
