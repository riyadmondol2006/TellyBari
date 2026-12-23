package com.riyadm.tellybari.core.data.account

import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.StreamResolveException
import com.riyadm.tellybari.core.model.StreamResolver
import com.riyadm.tellybari.core.model.StreamSource

/** Asks the client of the stream's account for a playable link. */
class AccountStreamResolver(
    private val db: TellyBariDatabase,
    private val clients: List<AccountSourceClient>,
) : StreamResolver {
    override fun needsResolving(stream: StreamSource): Boolean = clients.any { it.needsResolving(stream) }

    override suspend fun resolve(stream: StreamSource): StreamSource {
        val client = clients.firstOrNull { it.needsResolving(stream) } ?: return stream
        val source = db.sourceDao().playlist(stream.sourceId)?.takeIf { it.sourceType() == client.type && it.enabled }
            ?: throw StreamResolveException(FailureKind.NOT_FOUND, "the account of this stream was removed or switched off")
        return client.resolve(source.toLogin(), stream)
    }
}
