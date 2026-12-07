package com.riyadm.tellybari.feature.tv.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.ui.text.currentLocale
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Wall-clock millis, refreshed every [periodMs] (aligned to the period so a clock flips on the minute). */
@Composable
fun rememberNowMillis(periodMs: Long = 15_000L): State<Long> = produceState(System.currentTimeMillis(), periodMs) {
    while (true) {
        val now = System.currentTimeMillis()
        value = now
        delay(periodMs - now % periodMs + 50)
    }
}

/** The time zone the guide/banner use: the user's choice or the device zone. */
fun AppSettings.displayZone(): ZoneId =
    guideTimeZoneId?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()

/** Formats times ("21:30" / "9:30 PM") in the viewer's locale and chosen zone. */
class TvTimeFormat(locale: Locale, private val zone: ZoneId) {
    private val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale).withZone(zone)
    private val dayFmt = DateTimeFormatter.ofPattern("EEEE", locale).withZone(zone)
    private val dateFmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).withZone(zone)

    fun time(millis: Long): String = time.format(Instant.ofEpochMilli(millis))
    fun weekday(millis: Long): String = dayFmt.format(Instant.ofEpochMilli(millis))
    fun date(millis: Long): String = dateFmt.format(Instant.ofEpochMilli(millis))

    /** Whole days between the local dates of [a] and [b] (b - a). */
    fun dayDelta(a: Long, b: Long): Long {
        val da = Instant.ofEpochMilli(a).atZone(zone).toLocalDate()
        val db = Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
        return db.toEpochDay() - da.toEpochDay()
    }
}

@Composable
fun rememberTimeFormat(zone: ZoneId): TvTimeFormat {
    val locale = currentLocale()
    return remember(locale, zone) { TvTimeFormat(locale, zone) }
}
