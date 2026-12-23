package com.riyadm.tellybari.core.data.account.stalker

import com.riyadm.tellybari.core.data.account.AccountChannels
import com.riyadm.tellybari.core.parsing.M3uEntry
import com.riyadm.tellybari.core.parsing.M3uLimits
import com.riyadm.tellybari.core.parsing.PlaylistAssembler
import com.riyadm.tellybari.core.parsing.UrlRules
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.security.MessageDigest

/** Turns the channels of a portal into playlist entries, so that they are named, grouped and numbered like any playlist. */
internal class ChannelImport(private val sourceId: Long, address: String, private val genres: Map<String, PortalGenre>) {
    private val base: HttpUrl = "$address/".toHttpUrl()
    private val limits = M3uLimits()
    private val assembler = PlaylistAssembler()
    private val urls = HashSet<String>()

    // Over what is stored, not over the download: that also carries what is on right now and changes every minute.
    private val digest = MessageDigest.getInstance("SHA-256")

    val size: Int get() = urls.size

    fun add(row: Map<String, String>) {
        val name = row["name"]?.trim()?.take(limits.maxNameLength).orEmpty()
        val url = addressOf(row) ?: return
        if (name.isEmpty() || size >= limits.maxEntries || !urls.add(url)) return
        val genre = genres[row["tv_genre_id"]]
        val adult = genre?.censored == true || PortalApi.isTrue(row["censored"])
        val attributes = buildMap {
            // Channels of two sources are the same one when their guide id is, or, without one, their name. A censored channel
            // must never become a stream of an ordinary one: it would lose its category, and with it the parental lock. So it
            // gets an id that nothing else has.
            val guideId = if (adult) censoredId(row["id"]?.ifEmpty { null } ?: name) else row["xmltv_id"]
            guideId?.let { put("tvg-id", it.take(limits.maxAttributeValueLength)) }
            row["logo"]?.let(::logo)?.let { put("tvg-logo", it) }
            // First, so that no limit on the number of categories can cut it off.
            listOfNotNull(ADULT.takeIf { adult }, genre?.title?.ifEmpty { null }).joinToString(";").ifEmpty { null }?.let { put("group-title", it) }
        }
        assembler.add(M3uEntry(index = size - 1, url = url, rawName = name, attributes = attributes))
        for (part in listOf(url, name) + attributes.flatMap { listOf(it.key, it.value) }) {
            digest.update(part.toByteArray())
            digest.update(0)
        }
        digest.update(1)
    }

    fun finish(): AccountChannels.Loaded =
        AccountChannels.Loaded(assembler.build(), contentSha256 = digest.digest().joinToString("") { "%02x".format(it) })

    /**
     * Portals mark the channels whose link they have to make for every start. The others come with their final link, which
     * is then played like that of any playlist. Null when the player could not open the channel.
     */
    private fun addressOf(row: Map<String, String>): String? {
        val cmd = row["cmd"]?.trim()?.takeIf { it.isNotEmpty() && it.length <= MAX_CMD_LENGTH } ?: return null
        val made = PortalApi.isTrue(row["use_http_tmp_link"]) || PortalApi.isTrue(row["use_load_balancing"])
        if (!made) {
            val link = StalkerAddress.linkIn(cmd)
            if (link != null && !StalkerAddress.isPlaceholder(link)) return link
            // udp, rtp, rtsp …
            if (link == null && "://" in cmd) return null
        }
        return StalkerAddress.streamUrl(sourceId, row["id"].orEmpty().take(MAX_ID_LENGTH), cmd)
    }

    /** The same for one channel of one portal at every refresh, and short: too long an id would not count as one. */
    private fun censoredId(channel: String): String {
        val hash = MessageDigest.getInstance("SHA-256").digest("${base.host}\u0000$channel".toByteArray())
        return "$ADULT:" + hash.take(16).joinToString("") { "%02x".format(it) }
    }

    /** Bare file names are in the portal's logo folder. */
    private fun logo(value: String): String? = when {
        value.isBlank() || value.length > limits.maxAttributeValueLength -> null
        // A full address; anything but http(s) is dropped with the playlist rules.
        UrlRules.schemeOf(value) != null -> value
        value.startsWith("/") -> base.resolve(value)?.toString()
        else -> base.resolve("misc/logos/320/$value")?.toString()
    }

    companion object {
        /** Category of everything the portal marks as censored, so that one parental lock covers it all. */
        const val ADULT = "adult"
        private const val MAX_CMD_LENGTH = 2_048
        private const val MAX_ID_LENGTH = 64
    }
}
