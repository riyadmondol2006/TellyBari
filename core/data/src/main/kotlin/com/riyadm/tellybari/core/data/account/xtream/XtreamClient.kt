package com.riyadm.tellybari.core.data.account.xtream

import android.util.JsonReader
import android.util.JsonToken
import com.riyadm.tellybari.core.data.Clock
import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.data.account.AccountChannels
import com.riyadm.tellybari.core.data.account.AccountLogin
import com.riyadm.tellybari.core.data.account.AccountSourceClient
import com.riyadm.tellybari.core.data.account.LoginResult
import com.riyadm.tellybari.core.data.account.forEachField
import com.riyadm.tellybari.core.data.account.forEachValue
import com.riyadm.tellybari.core.data.account.nextScalar
import com.riyadm.tellybari.core.data.account.nextScalars
import com.riyadm.tellybari.core.data.account.readJson
import com.riyadm.tellybari.core.data.net.DownloadLimits
import com.riyadm.tellybari.core.data.net.DownloadOutcome
import com.riyadm.tellybari.core.data.net.MetadataDownloader
import com.riyadm.tellybari.core.data.net.toHex
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.parsing.AssembledPlaylist
import com.riyadm.tellybari.core.parsing.Categories
import com.riyadm.tellybari.core.parsing.M3uEntry
import com.riyadm.tellybari.core.parsing.M3uLimits
import com.riyadm.tellybari.core.parsing.PlaylistAssembler
import com.riyadm.tellybari.core.parsing.UrlRules
import java.security.MessageDigest

data class XtreamConfig(
    /** The account and its categories: a few KB on every server. */
    val small: DownloadLimits = DownloadLimits(maxBytes = 2L * 1024 * 1024, callTimeoutSeconds = 45),
    /** One channel takes about twice the space it has in a playlist; memory use depends on [entries], not on this. */
    val streams: DownloadLimits = DownloadLimits(maxBytes = 80L * 1024 * 1024, maxDecodedBytes = 160L * 1024 * 1024),
    val entries: M3uLimits = M3uLimits(),
    val maxCategories: Int = 5_000,
)

/**
 * Accounts on servers with the Xtream Codes API. There is no specification and every panel differs, so any field may be
 * missing or have another type; only what an answer clearly says is acted on.
 */
class XtreamClient(
    private val downloader: MetadataDownloader,
    private val clock: Clock,
    private val config: XtreamConfig = XtreamConfig(),
) : AccountSourceClient {
    override val type: SourceType = SourceType.XTREAM

    override fun normalize(account: SourceAccount): LoginResult = when (account) {
        is SourceAccount.Xtream -> XtreamUrls.normalize(account)
        is SourceAccount.Stalker -> LoginResult.Invalid(AddSourceError.WRONG_SERVER_TYPE)
    }

    override suspend fun checkLogin(login: AccountLogin): AddSourceError? = when (val answer = signIn(login)) {
        is SignIn.Accepted -> null
        is SignIn.Refused -> answer.error
        is SignIn.NoAnswer -> when (answer.reason) {
            RefreshFailure.LOGIN_REJECTED -> AddSourceError.LOGIN_REJECTED
            RefreshFailure.NO_NETWORK -> AddSourceError.NO_NETWORK
            // An account takes a few hundred bytes: this address serves something else.
            RefreshFailure.TOO_LARGE -> AddSourceError.WRONG_SERVER_TYPE
            else -> AddSourceError.SERVER_UNREACHABLE
        }
    }

    override suspend fun loadChannels(login: AccountLogin, sourceId: Long, onProgress: (Float) -> Unit): AccountChannels {
        val extension = when (val answer = signIn(login)) {
            is SignIn.Accepted -> answer.extension
            is SignIn.NoAnswer -> return AccountChannels.Failed(answer.reason, answer.detail)
            is SignIn.Refused -> return when (answer.error) {
                AddSourceError.LOGIN_REJECTED -> AccountChannels.Failed(RefreshFailure.LOGIN_REJECTED)
                AddSourceError.ACCOUNT_EXPIRED -> AccountChannels.Failed(RefreshFailure.ACCOUNT_EXPIRED)
                else -> AccountChannels.Failed(RefreshFailure.INVALID_CONTENT, "not an Xtream server")
            }
        }
        onProgress(0.05f)
        // Without the categories every channel would lose its own, and with it a parental lock on that category:
        // rather keep the previous import.
        val categories = when (val r = get(login, "get_live_categories", config.small, read = ::readCategories)) {
            is Answer.Failed -> return AccountChannels.Failed(r.reason, r.detail)
            is Answer.Read -> r.value
        }
        onProgress(0.1f)
        val lineup = Lineup(XtreamUrls.livePrefix(login), extension, categories)
        val loaded = get(
            login,
            "get_live_streams",
            config.streams,
            onProgress = { read, total -> if (total > 0) onProgress(0.1f + 0.9f * read / total) },
        ) { json -> readStreams(json, lineup) }
        if (loaded is Answer.Failed) return AccountChannels.Failed(loaded.reason, loaded.detail)
        val playlist = lineup.build()
        DataLog.i(
            "Xtream",
            "${UrlRules.hostForLog(login.address)}: rows=${lineup.rows} channels=${playlist.channels.size} " +
                "skipped=${lineup.skipped} duplicates=${playlist.duplicateUrls} categories=${categories.size} format=$extension",
        )
        return AccountChannels.Loaded(playlist, listOf(XtreamUrls.guide(login)), lineup.hash())
    }

    // --- Requests ----------------------------------------------------------------------------------------------------

    private sealed interface Answer<out T> {
        class Read<T>(val value: T) : Answer<T>

        class Failed(val reason: RefreshFailure, val detail: String?) : Answer<Nothing>
    }

    /**
     * Redirects are followed to other hosts too, on purpose: providers move and spread their servers that way, and the
     * player has to follow the same kind of redirect for every channel. The login is never added to the new address by
     * us: only the link the account's own server wrote is requested, and that server knows the login already. A redirect
     * from https to http is refused, so a login typed for https never travels unencrypted.
     */
    private suspend fun <T : Any> get(
        login: AccountLogin,
        action: String?,
        limits: DownloadLimits,
        onProgress: (Long, Long) -> Unit = { _, _ -> },
        read: (JsonReader) -> T,
    ): Answer<T> {
        val outcome = downloader.download(XtreamUrls.api(login, action), null, null, limits, onProgress) { readJson(it, read) }
        return when (outcome) {
            is DownloadOutcome.Success ->
                outcome.value?.let { Answer.Read(it) } ?: Answer.Failed(RefreshFailure.INVALID_CONTENT, "unreadable answer")
            is DownloadOutcome.Failed -> Answer.Failed(
                if (outcome.httpStatus == 401 || outcome.httpStatus == 403) RefreshFailure.LOGIN_REJECTED else outcome.reason,
                outcome.detail,
            )
            // Never asked for: no validators were sent.
            is DownloadOutcome.NotModified -> Answer.Failed(RefreshFailure.HTTP_ERROR, "HTTP 304")
        }
    }

    // --- Signing in --------------------------------------------------------------------------------------------------

    private sealed interface SignIn {
        class Accepted(val extension: String) : SignIn

        class Refused(val error: AddSourceError) : SignIn

        class NoAnswer(val reason: RefreshFailure, val detail: String?) : SignIn
    }

    private class Account {
        var known = false
        var username: String? = null
        var auth: String? = null
        var status: String? = null
        var expires: Long? = null
        var serverTime: Long? = null
        var formats: List<String> = emptyList()
    }

    private suspend fun signIn(login: AccountLogin): SignIn {
        val account = when (val answer = get(login, null, config.small, read = ::readAccount)) {
            is Answer.Read -> answer.value
            is Answer.Failed -> return if (answer.reason == RefreshFailure.INVALID_CONTENT) {
                SignIn.Refused(AddSourceError.WRONG_SERVER_TYPE)
            } else {
                SignIn.NoAnswer(answer.reason, answer.detail)
            }
        }
        // The server's clock when it tells: TV boxes without a battery start with a wrong date.
        val now = account.serverTime ?: (clock.nowMillis() / 1000)
        val expires = account.expires
        return when {
            !account.known -> SignIn.Refused(AddSourceError.WRONG_SERVER_TYPE)
            // Before "auth": some panels answer auth 0 for these, although the login itself is right.
            account.status?.lowercase() in SWITCHED_OFF -> SignIn.Refused(AddSourceError.ACCOUNT_EXPIRED)
            account.auth in NO -> SignIn.Refused(AddSourceError.LOGIN_REJECTED)
            // "user_info": [] or {} is how some panels say "nobody".
            account.auth == null && account.username == null && account.status == null ->
                SignIn.Refused(AddSourceError.LOGIN_REJECTED)
            expires != null && expires <= now -> SignIn.Refused(AddSourceError.ACCOUNT_EXPIRED)
            else -> SignIn.Accepted(streamExtension(account.formats))
        }
    }

    private fun readAccount(json: JsonReader): Account {
        val account = Account()
        json.forEachField { section ->
            when (section) {
                "user_info" -> {
                    account.known = true
                    json.forEachField { field ->
                        when (field) {
                            "username" -> account.username = json.nextText()
                            "auth" -> account.auth = json.nextText()?.lowercase()
                            "status" -> account.status = json.nextText()
                            "exp_date" -> account.expires = json.nextSeconds()
                            "allowed_output_formats" -> account.formats = json.nextScalars(MAX_FORMATS)
                            else -> json.skipValue()
                        }
                    }
                }
                "server_info" -> json.forEachField { field ->
                    if (field == "timestamp_now") account.serverTime = json.nextSeconds() else json.skipValue()
                }
                else -> json.skipValue()
            }
        }
        return account
    }

    /**
     * MPEG-TS whenever the account allows it or does not say: it is what every panel produces, one connection carries
     * the picture without a playlist and first segments to fetch, and that connection ends with the channel. An HLS
     * session is known to the server for a while longer, which hurts accounts limited to one connection when zapping.
     * The player (StreamTypes) tells both apart by the extension, so there always is one; and should a server answer a
     * .ts link with a playlist, the player notices and opens it as HLS.
     */
    private fun streamExtension(formats: List<String>): String {
        // Usually ["m3u8","ts","rtmp"], sometimes "m3u8,ts".
        val allowed = formats.flatMap { it.split(',') }.map { it.trim().lowercase() }
        return if ("ts" !in allowed && "m3u8" in allowed) "m3u8" else "ts"
    }

    // --- Channels ----------------------------------------------------------------------------------------------------

    private fun readCategories(json: JsonReader): Map<String, String> {
        val names = HashMap<String, String>()
        val isList = json.peek() == JsonToken.BEGIN_ARRAY
        var rows = 0
        json.forEachValue {
            rows++
            var id: String? = null
            var name: String? = null
            json.forEachField { field ->
                when (field) {
                    "category_id" -> id = json.nextText()
                    "category_name" -> name = json.nextText()
                    else -> json.skipValue()
                }
            }
            val key = id
            val value = name
            if (key != null && value != null && names.size < config.maxCategories) names[key] = value
        }
        // Panels also answer "200 OK" with an error object. Taken for "no categories" it would strip every channel of its
        // category, and with it of a parental lock; only an empty list means that there are none.
        check(names.isNotEmpty() || (isList && rows == 0)) { "no category list" }
        return names
    }

    private class Row {
        var id: String? = null
        var name: String? = null
        var logo: String? = null
        var guideId: String? = null
        var kind: String? = null
        var categoryName: String? = null
        val categoryIds = LinkedHashSet<String>(2)
    }

    /** Hands every row to [lineup] as it is read; the list itself (tens of thousands of rows) is never kept. */
    private fun readStreams(json: JsonReader, lineup: Lineup) {
        json.forEachValue {
            if (lineup.isFull || json.peek() != JsonToken.BEGIN_OBJECT) {
                json.skipValue()
                return@forEachValue
            }
            val row = Row()
            json.forEachField { field ->
                when (field) {
                    "stream_id" -> row.id = json.nextText()
                    "name" -> row.name = json.nextText()
                    "stream_icon" -> row.logo = json.nextText()
                    "epg_channel_id" -> row.guideId = json.nextText()
                    "stream_type" -> row.kind = json.nextText()
                    "category_name" -> row.categoryName = json.nextText()
                    "category_id" -> json.nextText()?.let { row.categoryIds += it }
                    "category_ids" -> row.categoryIds += json.nextScalars(Categories.MAX_CATEGORIES)
                    else -> json.skipValue()
                }
            }
            lineup.add(row)
        }
    }

    /** Turns rows into playlist entries, so that everything after this treats them like a playlist's. */
    private inner class Lineup(private val prefix: String, private val extension: String, private val categories: Map<String, String>) {
        private val assembler = PlaylistAssembler()
        private val digest = MessageDigest.getInstance("SHA-256").apply { update("$MAPPING_VERSION $extension".toByteArray()) }
        private var accepted = 0
        var rows = 0
            private set
        var skipped = 0
            private set

        /** Every address repeats the server and the login: with a very long one fewer channels fit into the memory of a TV. */
        private val maxEntries = config.entries.maxEntries.coerceAtMost(MAX_ADDRESS_TEXT / prefix.length)
        val isFull: Boolean get() = accepted >= maxEntries

        fun add(row: Row) {
            rows++
            val id = row.id?.takeIf(STREAM_ID::matches)
            val name = row.name.orEmpty()
            if (id == null || row.kind?.lowercase() in NOT_LIVE || isSeparator(name)) {
                skipped++
                return
            }
            val attributes = HashMap<String, String>(4)
            fun put(key: String, value: String?) {
                if (value != null) attributes[key] = value.take(config.entries.maxAttributeValueLength)
            }
            put("tvg-id", row.guideId?.takeIf { it.lowercase() !in NO_GUIDE_ID })
            put("tvg-logo", row.logo)
            val groups = row.categoryIds.mapNotNull { categories[it] }.ifEmpty { listOfNotNull(row.categoryName) }
            put("group-title", groups.joinToString(";").ifEmpty { null })
            val entry = M3uEntry(
                index = accepted++,
                url = "$prefix$id.$extension",
                rawName = name.take(config.entries.maxNameLength),
                attributes = attributes,
            )
            assembler.add(entry)
            // Only what is imported counts: the raw answer also has fields that change with every request.
            val imported = listOf(id, entry.rawName, entry.tvgId, entry.tvgLogo, entry.groupTitle)
            digest.update(imported.joinToString("\u0000", postfix = "\u0001").toByteArray())
        }

        fun build(): AssembledPlaylist = assembler.build()

        fun hash(): String = digest.digest().toHex()
    }

    internal companion object {
        /** Raise it when the same answer has to be imported differently; unchanged accounts are then imported again. */
        private const val MAPPING_VERSION = 1
        private const val MAX_FORMATS = 16
        private const val MAX_ADDRESS_TEXT = 24_000_000
        private const val MILLIS_FROM = 100_000_000_000L
        private val SWITCHED_OFF = setOf("expired", "banned", "disabled")
        private val NO = setOf("0", "false")
        private val NOT_LIVE = setOf("movie", "series")
        private val STREAM_ID = Regex("[A-Za-z0-9_-]{1,64}")

        /** Written by panels for "none"; as an id it would merge all these channels into one. */
        private val NO_GUIDE_ID = setOf("0", "null", "none", "n/a", "-")

        /** Text without control characters or surrounding blanks; null when there is none, also for the word "null". */
        private fun JsonReader.nextText(): String? = nextScalar()
            ?.let { text -> if (text.any { it.isISOControl() }) text.map { if (it.isISOControl()) ' ' else it }.joinToString("") else text }
            ?.trim()?.takeIf { it.isNotEmpty() && it != "null" }

        /** A Unix time; null when missing, 0 ("never expires") or not a number. */
        private fun JsonReader.nextSeconds(): Long? {
            val value = nextText()?.substringBefore('.')?.toLongOrNull()?.takeIf { it > 0 } ?: return null
            return if (value >= MILLIS_FROM) value / 1000 else value
        }

        /**
         * Headlines that panels put between their channels, such as "#### UK ####" or "★★ SPORTS ★★": ornaments on both
         * sides, or nothing but ornaments. One ornament is not enough ("|UK| News", "*Live*"), nor are flags or brackets.
         */
        fun isSeparator(name: String): Boolean {
            val signs = name.codePoints().filter { !Character.isWhitespace(it) && !isMark(it) }.toArray()
            if (signs.none { Character.isLetterOrDigit(it) }) return signs.isNotEmpty()
            return signs.take(2).count(::isOrnament) == 2 && signs.takeLast(2).count(::isOrnament) == 2
        }

        private fun isOrnament(codePoint: Int): Boolean = !Character.isLetterOrDigit(codePoint) &&
            codePoint !in FLAG_LETTERS && Character.getType(codePoint) !in BRACKETS

        /** Parts of the sign before them, such as accents and the "show this as an emoji" code. */
        private fun isMark(codePoint: Int): Boolean = Character.getType(codePoint) in MARKS

        private val BRACKETS = setOf(Character.START_PUNCTUATION.toInt(), Character.END_PUNCTUATION.toInt())
        private val MARKS = setOf(
            Character.NON_SPACING_MARK.toInt(),
            Character.COMBINING_SPACING_MARK.toInt(),
            Character.ENCLOSING_MARK.toInt(),
        )

        /** Two of these make one country flag. */
        private val FLAG_LETTERS = 0x1F1E6..0x1F1FF
    }
}
