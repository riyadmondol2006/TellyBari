package com.riyadm.tellybari.core.data.account

import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.model.StreamResolveException
import com.riyadm.tellybari.core.model.StreamResolver
import com.riyadm.tellybari.core.model.StreamSource

/**
 * Before every start and every retry of an account's stream: is the account still there and switched on? If its client says
 * so, it is then asked for a playable link; all other streams are returned as they are.
 */
class AccountStreamResolver(
    private val db: TellyBariDatabase,
    private val clients: List<AccountSourceClient>,
) : StreamResolver {
    override fun needsResolving(stream: StreamSource): Boolean = stream.fromAccount || clients.any { it.needsResolving(stream) }

    override suspend fun resolve(stream: StreamSource): StreamSource {
        checkListed(stream)
        val client = clients.firstOrNull { it.needsResolving(stream) }
        val source = db.sourceDao().playlist(stream.sourceId)
            ?.takeIf { it.enabled && it.sourceType() != SourceType.M3U && (client == null || it.sourceType() == client.type) }
            ?: throw StreamResolveException(FailureKind.NOT_FOUND, "the account of this stream was removed or switched off")
        if (client == null) return stream
        // The portal may take seconds to answer, and a refresh may have run meanwhile.
        return client.resolve(source.toLogin(), stream).also { checkListed(stream) }
    }

    /**
     * A retry comes with the stream as it was when the channel was chosen. Since then a refresh may have moved it to another
     * channel, for example behind the parental lock.
     */
    private suspend fun checkListed(stream: StreamSource) {
        db.streamDao().get(stream.id)?.takeIf { it.inPlaylist && it.channelId == stream.channelId }
            ?: throw StreamResolveException(FailureKind.NOT_FOUND, "the account no longer lists this stream for this channel")
    }
}
