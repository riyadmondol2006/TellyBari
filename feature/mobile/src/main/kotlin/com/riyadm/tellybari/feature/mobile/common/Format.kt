package com.riyadm.tellybari.feature.mobile.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.ui.text.currentLocale
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** The guide/banner time zone: the user's choice, otherwise the device zone. */
fun AppSettings.guideZone(): ZoneId =
    guideTimeZoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()

/** Formats epoch millis as a short local time ("21:30" / "9:30 PM") in the UI locale. */
class TimeFormatter(locale: Locale, private val zone: ZoneId) {
    private val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
    private val dayAndTime = DateTimeFormatter.ofPattern("EEE d MMM", locale)
    private val weekday = DateTimeFormatter.ofPattern("EEEE", locale)

    fun time(millis: Long): String = time.format(Instant.ofEpochMilli(millis).atZone(zone))

    fun day(millis: Long): String = dayAndTime.format(Instant.ofEpochMilli(millis).atZone(zone))

    fun weekday(millis: Long): String = weekday.format(Instant.ofEpochMilli(millis).atZone(zone))
}

@Composable
fun rememberTimeFormatter(zone: ZoneId): TimeFormatter {
    val locale = currentLocale()
    return remember(locale, zone) { TimeFormatter(locale, zone) }
}

/** Minutes left until [endMillis], rounded up, never negative. */
fun minutesLeft(endMillis: Long, nowMillis: Long): Int = ((endMillis - nowMillis + 59_999L) / 60_000L).toInt().coerceAtLeast(0)

/**
 * Removes credentials and the query/fragment from a URL before it is shown on screen
 * ("https://user:pw@host/path?token=x" -> "https://host/path").
 */
fun redactUrl(url: String?): String? {
    if (url.isNullOrBlank()) return null
    val scheme = url.substringBefore("://", missingDelimiterValue = "")
    val rest = if (scheme.isEmpty()) url else url.substringAfter("://")
    val authorityAndPath = rest.substringBefore('?').substringBefore('#')
    val authority = authorityAndPath.substringBefore('/')
    val path = authorityAndPath.removePrefix(authority)
    val host = authority.substringAfterLast('@')
    return if (scheme.isEmpty()) host + path else "$scheme://$host$path"
}
