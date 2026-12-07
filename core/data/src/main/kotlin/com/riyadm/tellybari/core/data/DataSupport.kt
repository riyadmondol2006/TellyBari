package com.riyadm.tellybari.core.data

import android.os.Process
import android.util.Log
import com.riyadm.tellybari.core.data.db.ChannelEntity
import com.riyadm.tellybari.core.data.db.ChannelRow
import com.riyadm.tellybari.core.data.db.SQL_CHUNK
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.parsing.Countries
import com.riyadm.tellybari.core.parsing.SearchText
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import java.util.Locale

/** Wall clock, injectable for tests. */
fun interface Clock {
    fun nowMillis(): Long

    companion object {
        val SYSTEM = Clock { System.currentTimeMillis() }
    }
}

/** Dispatchers used by the data layer; tests may substitute their own. */
data class DataDispatchers(
    val io: CoroutineDispatcher = Dispatchers.IO,
    /** CPU-bound parsing. */
    val default: CoroutineDispatcher = Dispatchers.Default,
)

internal const val LIST_SEPARATOR = ";"

internal fun String.splitList(): List<String> = if (isEmpty()) emptyList() else split(LIST_SEPARATOR)

internal fun List<String>.joinList(): String = joinToString(LIST_SEPARATOR)

internal fun ChannelRow.toModel(nowMillis: Long): Channel = channel.toModel(isFavorite, nowMillis)

internal fun ChannelEntity.toModel(isFavorite: Boolean, nowMillis: Long): Channel = Channel(
    id = id,
    key = key,
    number = number,
    name = name,
    logoUrl = logoUrl,
    tvgId = tvgId,
    countryCode = countryCode,
    categories = categories.splitList(),
    languages = languages.splitList(),
    qualityLabel = qualityLabel,
    isGeoBlocked = geoBlocked,
    isNot24x7 = not24x7,
    isFavorite = isFavorite,
    isHidden = hidden,
    isBlocked = blocked,
    isInPlaylist = inPlaylist,
    streamCount = streamCount,
    isTemporarilyUnavailable = unavailableUntil != null && unavailableUntil > nowMillis,
    sourceId = sourceId,
)

private val BENGALI = Locale.forLanguageTag("bn")

/**
 * Text searched by token-prefix matching: folded name, tvg-id, country code, English and Bengali country names,
 * categories and languages. Folding is the same as for queries ([SearchText.fold]).
 */
internal fun buildSearchText(
    name: String,
    tvgId: String?,
    countryCode: String?,
    categories: List<String>,
    languages: List<String>,
): String {
    val parts = ArrayList<String>(8)
    parts += name
    if (tvgId != null) parts += tvgId
    if (countryCode != null) {
        parts += countryCode
        Countries.displayName(countryCode, Locale.ENGLISH)?.let { parts += it }
        Countries.displayName(countryCode, BENGALI)?.let { parts += it }
    }
    parts += categories
    parts += languages
    return SearchText.fold(parts.joinToString(" "))
}

/** Emits the current time immediately and then every [periodMillis]. */
internal fun tickerFlow(periodMillis: Long, clock: Clock): Flow<Long> = flow {
    while (true) {
        emit(clock.nowMillis())
        delay(periodMillis)
    }
}

internal suspend fun <T, R> List<T>.chunkedQuery(block: suspend (List<T>) -> List<R>): List<R> {
    if (isEmpty()) return emptyList()
    if (size <= SQL_CHUNK) return block(this)
    val out = ArrayList<R>(size)
    for (chunk in chunked(SQL_CHUNK)) out += block(chunk)
    return out
}

internal suspend fun <T> List<T>.chunkedUpdate(block: suspend (List<T>) -> Unit) {
    for (chunk in chunked(SQL_CHUNK)) block(chunk)
}

/**
 * Runs CPU-heavy, non-suspending work (playlist and guide parsing, bulk inserts) at background thread priority, so on
 * 2-core TV boxes the UI thread and the player win the CPU while a 40 MB guide is parsed. The thread's previous
 * priority is restored afterwards (dispatcher threads are shared). No-op where the platform call is unavailable.
 */
internal inline fun <T> withBackgroundPriority(block: () -> T): T {
    val previous = try {
        Process.getThreadPriority(Process.myTid()).also { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
    } catch (_: RuntimeException) {
        null
    }
    try {
        return block()
    } finally {
        if (previous != null) {
            try {
                Process.setThreadPriority(previous)
            } catch (_: RuntimeException) {
                // Nothing to restore on platforms without thread priorities.
            }
        }
    }
}

/** Logging that never throws (android.util.Log is a stub on the plain JVM). */
internal object DataLog {
    fun i(area: String, message: String) {
        runCatching { Log.i("TellyBari/$area", message) }
    }

    fun w(area: String, message: String, t: Throwable? = null) {
        runCatching { if (t == null) Log.w("TellyBari/$area", message) else Log.w("TellyBari/$area", message, t) }
    }
}
