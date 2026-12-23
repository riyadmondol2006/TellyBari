package com.riyadm.tellybari.core.data.account

import com.riyadm.tellybari.core.data.db.PlaylistSourceEntity
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.EncryptedOnly
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.model.StreamSource
import com.riyadm.tellybari.core.parsing.AssembledPlaylist
import com.riyadm.tellybari.core.parsing.UrlRules

/** A checked, normalised login. `toString` hides everything secret. */
class AccountLogin(
    val type: SourceType,
    /** http(s) address without login, query or trailing slash. */
    val address: String,
    val username: String? = null,
    val password: String? = null,
    /** Uppercase, colon separated. */
    val macAddress: String? = null,
) {
    /** Tells two accounts on one server apart; see [PlaylistSourceEntity.accountKey]. */
    val key: String get() = "${type.name}:${macAddress ?: username.orEmpty()}"

    override fun toString(): String = "AccountLogin($type, ${UrlRules.hostForLog(address)})"

    companion object {
        /** Longest user name or password: for typed and pasted ones and for those in a backup, so that every export can be restored. */
        const val MAX_PART = 512
    }
}

sealed interface LoginResult {
    data class Valid(val login: AccountLogin) : LoginResult

    data class Invalid(val error: AddSourceError) : LoginResult
}

sealed interface AccountChannels {
    data class Loaded(
        val playlist: AssembledPlaylist,
        /** XMLTV guides of this account. They may contain the login: log and show the host only. */
        val epgUrls: List<String> = emptyList(),
        /** Hash of what was downloaded; an equal one next time skips the import. Null = always import. */
        val contentSha256: String? = null,
    ) : AccountChannels

    data class Failed(val reason: RefreshFailure, val detail: String? = null) : AccountChannels
}

/**
 * Speaks one kind of provider API. Everything a server sends is untrusted: bounded sizes and counts, http(s) only, no
 * trust in types or in fields being present. Never logs a login, a token or a full address.
 */
interface AccountSourceClient {
    val type: SourceType

    /** Checks what was typed without using the network and brings it into its stored form. */
    fun normalize(account: SourceAccount): LoginResult

    /** Signs in to prove that the login works. Null = it does. */
    suspend fun checkLogin(login: AccountLogin): AddSourceError?

    /** Live channels only. [sourceId] is the stored source, for streams that need [resolve]. */
    suspend fun loadChannels(login: AccountLogin, sourceId: Long, onProgress: (Float) -> Unit): AccountChannels

    fun needsResolving(stream: StreamSource): Boolean = false

    /** See [com.riyadm.tellybari.core.model.StreamResolver.resolve]. */
    suspend fun resolve(login: AccountLogin, stream: StreamSource): StreamSource = stream
}

internal fun PlaylistSourceEntity.sourceType(): SourceType =
    SourceType.entries.firstOrNull { it.name == type } ?: SourceType.M3U

/** How an account is stored, whether typed in or restored from a backup. */
internal fun AccountLogin.toEntity(name: String, enabled: Boolean = true) = PlaylistSourceEntity(
    name = name,
    url = address,
    enabled = enabled,
    type = type.name,
    accountKey = key,
    username = username,
    password = password,
    macAddress = macAddress,
)

/** See [StreamSource.encryptedOnly]. */
internal fun PlaylistSourceEntity.encryptedOnly(): EncryptedOnly? =
    if (url.startsWith("https:")) EncryptedOnly(listOfNotNull(username, password, macAddress).filter { it.isNotEmpty() }.toSet()) else null

internal fun PlaylistSourceEntity.toLogin() = AccountLogin(sourceType(), url, username, password, macAddress)
