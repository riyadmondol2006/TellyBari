package com.riyadm.tellybari.core.ui.text

import android.content.res.Resources
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.core.os.ConfigurationCompat
import com.riyadm.tellybari.core.model.AspectMode
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.ui.R
import java.util.Locale

/** Human-readable names for metadata ids. Never invents names: unknown ids are shown as provided. */
object Labels {

    @StringRes
    fun categoryRes(id: String): Int? = when (id.lowercase(Locale.ROOT)) {
        "general" -> R.string.category_general
        "news" -> R.string.category_news
        "sports" -> R.string.category_sports
        "movies" -> R.string.category_movies
        "entertainment" -> R.string.category_entertainment
        "music" -> R.string.category_music
        "kids" -> R.string.category_kids
        "documentary" -> R.string.category_documentary
        "education" -> R.string.category_education
        "religious" -> R.string.category_religious
        "series" -> R.string.category_series
        "culture" -> R.string.category_culture
        "comedy" -> R.string.category_comedy
        "lifestyle" -> R.string.category_lifestyle
        "animation" -> R.string.category_animation
        "business" -> R.string.category_business
        "travel" -> R.string.category_travel
        "family" -> R.string.category_family
        "cooking" -> R.string.category_cooking
        "weather" -> R.string.category_weather
        "science" -> R.string.category_science
        "legislative" -> R.string.category_legislative
        "shop" -> R.string.category_shop
        "outdoor" -> R.string.category_outdoor
        "classic" -> R.string.category_classic
        "auto" -> R.string.category_auto
        "public" -> R.string.category_public
        "relax" -> R.string.category_relax
        "", "undefined", "other" -> R.string.category_other
        else -> null
    }

    /** Country display name in the current UI locale, from an ISO 3166-1 alpha-2 code. */
    fun countryName(code: String, locale: Locale): String {
        val c = code.uppercase(Locale.ROOT)
        if (c.length != 2) return code
        val name = Locale.Builder().setRegion(c).build().getDisplayCountry(locale)
        return name.ifBlank { c }
    }

    private val iso3ToIso1: Map<String, String> by lazy {
        buildMap {
            for (l in Locale.getISOLanguages()) {
                val iso3 = runCatching { Locale.forLanguageTag(l).isO3Language }.getOrNull()
                if (!iso3.isNullOrEmpty()) put(iso3, l)
            }
        }
    }

    /** Language display name in the current UI locale, from an ISO 639-3 (or 639-1) code. */
    fun languageName(code: String, locale: Locale): String {
        val lc = code.lowercase(Locale.ROOT)
        val tag = if (lc.length == 3) iso3ToIso1[lc] ?: lc else lc
        val name = runCatching { Locale.forLanguageTag(tag).getDisplayLanguage(locale) }.getOrNull()
        return if (name.isNullOrBlank() || name.equals(tag, ignoreCase = true)) code else name.replaceFirstChar { it.titlecase(locale) }
    }

    /** Emoji flag for an ISO country code (regional indicator symbols); decorative only. */
    fun flagEmoji(code: String): String {
        val c = code.uppercase(Locale.ROOT)
        if (c.length != 2 || !c.all { it in 'A'..'Z' }) return ""
        val first = Character.codePointAt(c, 0) - 'A'.code + 0x1F1E6
        val second = Character.codePointAt(c, 1) - 'A'.code + 0x1F1E6
        return String(Character.toChars(first)) + String(Character.toChars(second))
    }

    @StringRes
    fun failureMessage(kind: FailureKind): Int = when (kind) {
        FailureKind.NO_NETWORK -> R.string.playback_error_no_network
        FailureKind.TIMEOUT -> R.string.playback_error_timeout
        FailureKind.FORBIDDEN -> R.string.playback_error_forbidden
        FailureKind.UNSUPPORTED, FailureKind.DECODER -> R.string.playback_error_unsupported
        FailureKind.NOT_FOUND, FailureKind.SERVER_ERROR, FailureKind.UNKNOWN -> R.string.playback_error_generic
    }

    @StringRes
    fun aspectRes(mode: AspectMode): Int = when (mode) {
        AspectMode.FIT -> R.string.aspect_fit
        AspectMode.FILL -> R.string.aspect_fill
        AspectMode.STRETCH -> R.string.aspect_stretch
        AspectMode.ZOOM -> R.string.aspect_zoom
    }
}

/** Current UI locale (follows the per-app language setting). */
@Composable
@ReadOnlyComposable
fun currentLocale(): Locale =
    ConfigurationCompat.getLocales(LocalConfiguration.current).get(0) ?: Locale.ROOT

@Composable
@ReadOnlyComposable
fun categoryLabel(id: String): String {
    val res = Labels.categoryRes(id)
    return if (res != null) stringResource(res) else id.replaceFirstChar { it.titlecase(currentLocale()) }
}

@Composable
@ReadOnlyComposable
fun countryLabel(code: String): String = Labels.countryName(code, currentLocale())

@Composable
@ReadOnlyComposable
fun languageLabel(code: String): String = Labels.languageName(code, currentLocale())

/** Title for a lineup filter, e.g. "News", "Bangladesh", "Favorites". */
@Composable
@ReadOnlyComposable
fun filterLabel(filter: ChannelFilter, favoriteGroupName: String? = null): String = when (filter) {
    ChannelFilter.All -> stringResource(R.string.filter_all_channels)
    // The built-in group's stored name is English ("Favorites"): always show it in the viewer's language.
    is ChannelFilter.Favorites -> favoriteGroupName?.takeIf { filter.groupId != FavoriteGroup.DEFAULT_ID }
        ?: stringResource(R.string.filter_favorites)
    ChannelFilter.Recent -> stringResource(R.string.filter_recent)
    is ChannelFilter.Category -> categoryLabel(filter.id)
    is ChannelFilter.Country -> countryLabel(filter.code)
    is ChannelFilter.Language -> languageLabel(filter.code)
}

/** Title for a lineup filter outside composition (a toast): the same text as the composable [filterLabel]. */
fun filterLabel(resources: Resources, filter: ChannelFilter, favoriteGroupName: String? = null): String {
    val locale = resources.configuration.locales.takeIf { !it.isEmpty }?.get(0) ?: Locale.ROOT
    return when (filter) {
        ChannelFilter.All -> resources.getString(R.string.filter_all_channels)
        is ChannelFilter.Favorites -> favoriteGroupName?.takeIf { filter.groupId != FavoriteGroup.DEFAULT_ID }
            ?: resources.getString(R.string.filter_favorites)
        ChannelFilter.Recent -> resources.getString(R.string.filter_recent)
        is ChannelFilter.Category -> Labels.categoryRes(filter.id)?.let(resources::getString)
            ?: filter.id.replaceFirstChar { it.titlecase(locale) }
        is ChannelFilter.Country -> Labels.countryName(filter.code, locale)
        is ChannelFilter.Language -> Labels.languageName(filter.code, locale)
    }
}
