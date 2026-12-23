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
        val client = clients.firstOrNull { it.needsResolving(stream) }
        val source = db.sourceDao().playlist(stream.sourceId)
            ?.takeIf { it.enabled && it.sourceType() != SourceType.M3U && (client == null || it.sourceType() == client.type) }
            ?: throw StreamResolveException(FailureKind.NOT_FOUND, "the account of this stream was removed or switched off")
        return client?.resolve(source.toLogin(), stream) ?: stream
    }
}
