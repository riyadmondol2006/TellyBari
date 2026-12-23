package com.riyadm.tellybari.core.data.channels

import androidx.room.withTransaction
import com.riyadm.tellybari.core.data.Clock
import com.riyadm.tellybari.core.data.account.encryptedOnly
import com.riyadm.tellybari.core.data.db.PlaylistSourceEntity
import com.riyadm.tellybari.core.data.db.StreamEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.StreamHealthReporter
import com.riyadm.tellybari.core.model.StreamSource

/**
 * How long a failure keeps a stream "recently failed". A channel is temporarily unavailable only while *all* its
 * streams are in that state. Nothing is ever deleted because of a failure.
 */
object StreamHealthPolicy {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE

    /** A success within this period ranks a stream first. */
    const val RECENT_SUCCESS_MILLIS = 7 * 24 * HOUR

    fun failureWindowMillis(kind: FailureKind): Long = when (kind) {
        FailureKind.FORBIDDEN, FailureKind.NOT_FOUND -> 6 * HOUR
        FailureKind.UNSUPPORTED -> 24 * HOUR
        FailureKind.DECODER -> 1 * HOUR
        FailureKind.TIMEOUT, FailureKind.SERVER_ERROR, FailureKind.UNKNOWN -> 30 * MINUTE
        FailureKind.NO_NETWORK -> 0
    }

    fun kindOf(stored: String?): FailureKind? = stored?.let { runCatching { FailureKind.valueOf(it) }.getOrNull() }

    /** End of the failure window when the stream's latest outcome is a failure inside its window, else null. */
    fun failingUntil(s: StreamEntity, now: Long): Long? {
        val failedAt = s.lastFailureAt ?: return null
        val success = s.lastSuccessAt
        if (success != null && success >= failedAt) return null
        val kind = kindOf(s.lastFailureKind) ?: FailureKind.UNKNOWN
        val until = failedAt + failureWindowMillis(kind)
        return if (now < until) until else null
    }

    /**
     * Unavailable-until for a channel: only when every relevant stream is failing. Streams still listed in the
     * playlist are what count; stale streams count only when nothing else exists.
     */
    fun channelUnavailableUntil(streams: List<StreamEntity>, now: Long): Long? {
        val relevant = streams.filter { it.inPlaylist }.ifEmpty { streams }
        if (relevant.isEmpty()) return null
        var earliest = Long.MAX_VALUE
        for (s in relevant) {
            val until = failingUntil(s, now) ?: return null
            if (until < earliest) earliest = until
        }
        return earliest
    }

    /** Best first: listed, not failing, recent success, fewest consecutive recent failures, playlist order. */
    fun order(streams: List<StreamEntity>, now: Long): List<StreamEntity> = streams.sortedWith(
        compareBy<StreamEntity>(
            { if (it.inPlaylist) 0 else 1 },
            { if (failingUntil(it, now) != null) 1 else 0 },
            { if (it.lastSuccessAt != null && now - it.lastSuccessAt < RECENT_SUCCESS_MILLIS) 0 else 1 },
            { recentFailures(it, now) },
            { -(it.lastSuccessAt ?: 0L) },
            { it.sourceId },
            { it.playlistOrder },
        ),
    )

    private fun recentFailures(s: StreamEntity, now: Long): Int {
        val failedAt = s.lastFailureAt ?: return 0
        return if (now - failedAt < 24 * HOUR) s.consecutiveFailures else 0
    }
}

internal fun StreamEntity.toModel(account: PlaylistSourceEntity? = null) = StreamSource(
    id = id,
    channelId = channelId,
    url = url,
    userAgent = userAgent,
    referrer = referrer,
    qualityLabel = qualityLabel,
    lastSuccessAt = lastSuccessAt,
    lastFailureAt = lastFailureAt,
    lastFailureKind = StreamHealthPolicy.kindOf(lastFailureKind),
    consecutiveFailures = consecutiveFailures,
    sourceId = sourceId,
    fromAccount = account != null,
    encryptedOnly = account?.encryptedOnly(),
)

/** Records real playback outcomes and keeps channels.unavailable_until in sync. */
class DefaultStreamHealthReporter(
    private val db: TellyBariDatabase,
    private val clock: Clock,
) : StreamHealthReporter {

    override suspend fun reportSuccess(streamId: Long) {
        val now = clock.nowMillis()
        db.withTransaction {
            val stream = db.streamDao().get(streamId) ?: return@withTransaction
            db.streamDao().recordSuccess(streamId, now)
            updateChannel(stream.channelId, now)
        }
    }

    override suspend fun reportFailure(streamId: Long, kind: FailureKind) {
        // A device without network says nothing about the stream.
        if (kind == FailureKind.NO_NETWORK) return
        val now = clock.nowMillis()
        db.withTransaction {
            val stream = db.streamDao().get(streamId) ?: return@withTransaction
            db.streamDao().recordFailure(streamId, now, kind.name)
            updateChannel(stream.channelId, now)
        }
    }

    private suspend fun updateChannel(channelId: Long, now: Long) {
        val channel = db.channelDao().getEntity(channelId) ?: return
        val until = StreamHealthPolicy.channelUnavailableUntil(db.streamDao().forChannel(channelId), now)
        // Only write when it changes: every write re-emits every lineup Flow.
        if (until != channel.unavailableUntil) db.channelDao().setUnavailableUntil(channelId, until)
    }
}
