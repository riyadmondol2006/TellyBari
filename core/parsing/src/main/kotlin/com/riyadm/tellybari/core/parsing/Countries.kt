package com.riyadm.tellybari.core.parsing

import java.util.Locale

/** ISO 3166-1 alpha-2 country handling. Codes are validated; anything unknown becomes null (never guessed). */
object Countries {
    /** ISO list from the platform plus XK (Kosovo, user-assigned but used by IPTV-org and CLDR). */
    private val iso: Set<String> = HashSet<String>().apply {
        addAll(Locale.getISOCountries())
        add("XK")
    }

    /** Non-ISO codes used by IPTV-org, mapped to ISO. */
    private val aliases = mapOf("UK" to "GB")

    /** Uppercase ISO code for [code] ("uk" -> "GB", "bd" -> "BD"), or null when it is not a real country code. */
    fun normalize(code: String?): String? {
        if (code == null) return null
        val c = code.trim().uppercase(Locale.ROOT)
        if (c.length != 2) return null
        val mapped = aliases[c] ?: c
        return mapped.takeIf { it in iso }
    }

    /**
     * Country of an IPTV-org style tvg-id: the part after the last '.' before '@'.
     * `BBCNews.uk@Africa` -> "GB", `Zvezda.ru@HD` -> "RU", `CNN` -> null.
     */
    fun fromTvgId(tvgId: String?): String? {
        if (tvgId.isNullOrBlank()) return null
        val base = tvgId.substringBefore('@')
        val dot = base.lastIndexOf('.')
        if (dot < 0 || dot == base.length - 1) return null
        return normalize(base.substring(dot + 1))
    }

    /** First valid code of a `tvg-country` attribute, which may be a list ("US;CA", "US,CA", "US CA"). */
    fun fromAttribute(value: String?): String? {
        if (value.isNullOrBlank()) return null
        return value.split(';', ',', ' ', '|').firstNotNullOfOrNull { normalize(it) }
    }

    /** Localised display name (e.g. "Bangladesh" / "বাংলাদেশ"); null for an invalid code. */
    fun displayName(code: String, inLocale: Locale = Locale.ENGLISH): String? {
        val c = normalize(code) ?: return null
        return Locale.Builder().setRegion(c).build().getDisplayCountry(inLocale).takeIf { it.isNotBlank() && it != c }
    }
}
