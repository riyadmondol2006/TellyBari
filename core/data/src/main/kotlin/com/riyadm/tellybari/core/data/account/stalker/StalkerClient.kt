package com.riyadm.tellybari.core.data.account.stalker

import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.data.account.AccountChannels
import com.riyadm.tellybari.core.data.account.AccountLogin
import com.riyadm.tellybari.core.data.account.AccountSourceClient
import com.riyadm.tellybari.core.data.account.LoginResult
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.model.StreamResolveException
import com.riyadm.tellybari.core.model.StreamSource
import com.riyadm.tellybari.core.parsing.UrlRules
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.HttpUrl
import okhttp3.OkHttpClient

/**
 * Accounts on Stalker (Ministra) portals: the viewer's MAC address is the login, a few portals also ask for a user name and
 * password.
 *
 * A portal keeps one token per device, and a new sign-in ends the old one. So there is one session per account, shared by
 * refresh and playback, made on first use and renewed once when the portal no longer accepts it. Nothing is sent while
 * nothing is refreshed or started.
 */
class StalkerClient(sharedClient: OkHttpClient, io: CoroutineDispatcher, isOnline: () -> Boolean = { true }) : AccountSourceClient {
    override val type: SourceType get() = SourceType.STALKER

    private val api = PortalApi(sharedClient, io, isOnline)

    private class Account {
        val signIn = Mutex()

        @Volatile
        var session: PortalSession? = null

        /** Where this portal's API was found. */
        @Volatile
        var endpoint: HttpUrl? = null
    }

    private val accounts = object : LinkedHashMap<List<String?>, Account>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<List<String?>, Account>) = size > MAX_ACCOUNTS
    }

    private fun accountOf(login: AccountLogin): Account = synchronized(accounts) {
        accounts.getOrPut(listOf(login.address, login.macAddress, login.username, login.password)) { Account() }
    }

    override fun normalize(account: SourceAccount): LoginResult {
        if (account !is SourceAccount.Stalker) return LoginResult.Invalid(AddSourceError.WRONG_SERVER_TYPE)
        val address = StalkerAddress.normalizeBase(account.address) ?: return LoginResult.Invalid(AddSourceError.INVALID_ADDRESS)
        val mac = StalkerAddress.normalizeMac(account.macAddress) ?: return LoginResult.Invalid(AddSourceError.INVALID_MAC)
        val username = account.username?.trim()?.ifEmpty { null }
        val password = account.password?.ifBlank { null }
        if ((username == null) != (password == null)) return LoginResult.Invalid(AddSourceError.MISSING_LOGIN)
        if (maxOf(username.orEmpty().length, password.orEmpty().length) > AccountLogin.MAX_PART) {
            return LoginResult.Invalid(AddSourceError.MISSING_LOGIN)
        }
        return LoginResult.Valid(AccountLogin(type, address, username, password, mac))
    }

    override suspend fun checkLogin(login: AccountLogin): AddSourceError? = try {
        val account = accountOf(login)
        renew(account, login, stale = account.session)
        null
    } catch (e: PortalException) {
        when (e.problem) {
            PortalProblem.REFUSED -> AddSourceError.LOGIN_REJECTED
            PortalProblem.EXPIRED -> AddSourceError.ACCOUNT_EXPIRED
            PortalProblem.LOGIN_NEEDED -> AddSourceError.MISSING_LOGIN
            PortalProblem.BAD_ANSWER -> AddSourceError.WRONG_SERVER_TYPE
            PortalProblem.NO_NETWORK -> AddSourceError.NO_NETWORK
            PortalProblem.HTTP, PortalProblem.TOO_LARGE, PortalProblem.TIMEOUT, PortalProblem.UNREACHABLE ->
                AddSourceError.SERVER_UNREACHABLE
        }
    }

    override suspend fun loadChannels(login: AccountLogin, sourceId: Long, onProgress: (Float) -> Unit): AccountChannels = try {
        withSession(login) { load(it, sourceId, onProgress) }
    } catch (e: PortalException) {
        val reason = when (e.problem) {
            PortalProblem.REFUSED, PortalProblem.LOGIN_NEEDED -> RefreshFailure.LOGIN_REJECTED
            PortalProblem.EXPIRED -> RefreshFailure.ACCOUNT_EXPIRED
            PortalProblem.BAD_ANSWER -> RefreshFailure.INVALID_CONTENT
            PortalProblem.HTTP -> RefreshFailure.HTTP_ERROR
            PortalProblem.TOO_LARGE -> RefreshFailure.TOO_LARGE
            PortalProblem.TIMEOUT, PortalProblem.UNREACHABLE -> RefreshFailure.IO_ERROR
            PortalProblem.NO_NETWORK -> RefreshFailure.NO_NETWORK
        }
        AccountChannels.Failed(reason, e.detail)
    }

    private suspend fun load(session: PortalSession, sourceId: Long, onProgress: (Float) -> Unit): AccountChannels.Loaded {
        // Without the genres the parental lock would lose its categories, so there is no import without them.
        val genres = api.genres(session)
        val all = ChannelImport(sourceId, session.login.address, genres)
        try {
            api.allChannels(session, onProgress, all::add)
            if (all.size > 0) return all.finish()
        } catch (e: PortalException) {
            if (e.problem != PortalProblem.BAD_ANSWER && e.problem != PortalProblem.HTTP) throw e
            // Large portals can run out of memory over the full list.
            DataLog.i("Stalker", "no complete channel list (${e.detail}); reading it page by page")
        }
        val paged = ChannelImport(sourceId, session.login.address, genres)
        var pages = MAX_PAGES
        var page = 1
        while (page <= pages) {
            val before = paged.size
            val counts = api.channelPage(session, page, paged::add)
            // A page without anything new: the end, or a portal that ignores the page number.
            if (paged.size == before) break
            if (counts.totalItems > 0 && counts.pageItems > 0) {
                pages = ((counts.totalItems + counts.pageItems - 1L) / counts.pageItems).coerceAtMost(MAX_PAGES.toLong()).toInt()
                onProgress(page.toFloat() / pages)
            }
            page++
        }
        return paged.finish()
    }

    override fun needsResolving(stream: StreamSource): Boolean = StalkerAddress.isStreamUrl(stream.url)

    override suspend fun resolve(login: AccountLogin, stream: StreamSource): StreamSource {
        val cmd = StalkerAddress.cmdOf(stream.url) ?: throw StreamResolveException(FailureKind.UNSUPPORTED, "portal: unreadable channel")
        val answer = try {
            withSession(login) { api.createLink(it, cmd) }
        } catch (e: PortalException) {
            val kind = when (e.problem) {
                PortalProblem.REFUSED, PortalProblem.EXPIRED, PortalProblem.LOGIN_NEEDED -> FailureKind.FORBIDDEN
                PortalProblem.TIMEOUT -> FailureKind.TIMEOUT
                PortalProblem.NO_NETWORK -> FailureKind.NO_NETWORK
                // The portal, not the channel: never NOT_FOUND, which would mark the channel as gone for hours.
                PortalProblem.BAD_ANSWER, PortalProblem.HTTP, PortalProblem.TOO_LARGE, PortalProblem.UNREACHABLE -> FailureKind.SERVER_ERROR
            }
            throw StreamResolveException(kind, "portal: ${e.detail}")
        }
        when (answer.error) {
            null -> Unit
            "nothing_to_play" -> throw StreamResolveException(FailureKind.NOT_FOUND, "portal: nothing to play")
            "access_denied" -> throw StreamResolveException(FailureKind.FORBIDDEN, "portal: access denied")
            // "limit" (too many devices at once), "link_fault" and whatever else: may work again in a moment.
            else -> throw StreamResolveException(FailureKind.SERVER_ERROR, "portal: no link for this channel")
        }
        val link = StalkerAddress.linkIn(answer.cmd)
        if (link == null || StalkerAddress.isPlaceholder(link)) {
            val other = link == null && "://" in answer.cmd
            throw StreamResolveException(if (other) FailureKind.UNSUPPORTED else FailureKind.SERVER_ERROR, "portal: no usable link")
        }
        return stream.copy(url = link)
    }

    /** Runs [block] signed in. Only a session that was already there can have expired, so only then is [block] run again. */
    private suspend fun <T> withSession(login: AccountLogin, block: suspend (PortalSession) -> T): T {
        val account = accountOf(login)
        val known = account.session ?: return block(renew(account, login, stale = null))
        return try {
            block(known)
        } catch (e: PortalException) {
            if (!e.signedOut) throw e
            block(renew(account, login, stale = known))
        }
    }

    /** Signs in, unless someone else already replaced the [stale] session while this call was waiting. */
    private suspend fun renew(account: Account, login: AccountLogin, stale: PortalSession?): PortalSession = account.signIn.withLock {
        account.session?.takeIf { it !== stale } ?: run {
            account.session = null
            signIn(account, login).also { account.session = it }
        }
    }

    private suspend fun signIn(account: Account, login: AccountLogin): PortalSession {
        val session = handshake(account, login)
        account.endpoint = session.endpoint
        val first = api.profile(session, afterLogin = false)
        if (statusOf(first) == STATUS_LOGIN) {
            if (login.username == null) throw PortalException(PortalProblem.LOGIN_NEEDED, "user name and password needed")
            if (!api.doAuth(session)) throw PortalException(PortalProblem.REFUSED, "login refused")
            requireActive(api.profile(session, afterLogin = true))
        } else {
            requireActive(first)
        }
        DataLog.i("Stalker", "signed in at ${UrlRules.hostForLog(login.address)}")
        return session
    }

    /** Asks each address the API may have until one answers like a portal. */
    private suspend fun handshake(account: Account, login: AccountLogin): PortalSession {
        val remembered = account.endpoint
        var failure: PortalException? = null
        for (endpoint in listOfNotNull(remembered) + (StalkerAddress.endpoints(login.address) - setOfNotNull(remembered))) {
            try {
                return api.handshake(login, endpoint)
            } catch (e: PortalException) {
                when (e.problem) {
                    PortalProblem.BAD_ANSWER, PortalProblem.TOO_LARGE -> Unit
                    // A web server may refuse one address and have the portal at the next.
                    PortalProblem.REFUSED -> if (e.httpStatus != null) failure = e else throw e
                    PortalProblem.HTTP -> if (failure == null && (e.httpStatus ?: 0) >= 500) failure = e
                    else -> throw e
                }
            }
        }
        throw failure ?: PortalException(PortalProblem.BAD_ANSWER, "no portal at this address")
    }

    private fun statusOf(profile: Map<String, String>?): Int? = profile?.get("status")?.toDoubleOrNull()?.toInt()

    private fun requireActive(profile: Map<String, String>?) {
        if (profile.isNullOrEmpty()) throw PortalException(PortalProblem.REFUSED, "no profile")
        val status = statusOf(profile)
        if (status == STATUS_LOGIN) throw PortalException(PortalProblem.REFUSED, "login refused")
        val message = profile["msg"].orEmpty().lowercase()
        val fine = status == STATUS_ON || (status == null && message.isBlank())
        if (fine && !PortalApi.isTrue(profile["blocked"])) return
        // The same status stands for "unknown device" and for "switched off"; only the portal's message tells them apart.
        if (NOT_THIS_DEVICE.any { it in message }) throw PortalException(PortalProblem.REFUSED, "device refused")
        throw PortalException(PortalProblem.EXPIRED, "account blocked or expired")
    }

    private companion object {
        const val MAX_ACCOUNTS = 16

        /** Portals send 10 to 14 channels per page. */
        const val MAX_PAGES = 1_000
        const val STATUS_ON = 0
        const val STATUS_LOGIN = 2
        val NOT_THIS_DEVICE = listOf("mismatch", "denied", "not found", "not registered", "unknown", "invalid")
    }
}
