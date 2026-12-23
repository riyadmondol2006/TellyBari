package com.riyadm.tellybari.core.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.res.stringResource
import com.riyadm.tellybari.core.model.EpgSource
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.ui.R

/** How channel sources, accounts and guide sources are written on screen. Addresses may contain a login: host only. */
object SourceText {
    /** "http://user:pw@host:8080/get.php?password=x" -> "host:8080". */
    fun host(url: String): String =
        url.trim().substringAfter("://").substringBefore('/').substringBefore('?').substringBefore('#').substringAfterLast('@')

    /** The viewer's name for a source. Lists added without a name used to be named after their whole link. */
    fun name(source: PlaylistSource): String = if ("://" in source.name) host(source.name) else source.name

    /** Guide sources have no name: the host, numbered when several come from one server. */
    fun guideTitles(sources: List<EpgSource>): Map<Long, String> {
        val perHost = sources.groupBy { host(it.url) }
        return sources.associate { s ->
            val host = host(s.url)
            val same = perHost.getValue(host)
            s.id to if (same.size == 1) host else "$host (${same.indexOf(s) + 1})"
        }
    }

    @StringRes
    fun kind(type: SourceType): Int = when (type) {
        SourceType.M3U -> R.string.source_kind_m3u
        SourceType.XTREAM -> R.string.source_kind_xtream
        SourceType.STALKER -> R.string.source_kind_stalker
    }

    /** One line that tells the kinds apart for someone who only has their provider's message at hand. */
    @StringRes
    fun kindExplained(type: SourceType): Int = when (type) {
        SourceType.M3U -> R.string.source_kind_m3u_summary
        SourceType.XTREAM -> R.string.source_kind_xtream_summary
        SourceType.STALKER -> R.string.source_kind_stalker_summary
    }

    /** Why the last update of [source] failed, and what to do; null when it did not. */
    @StringRes
    fun failure(source: PlaylistSource): Int? = when (source.lastError) {
        null -> null
        RefreshFailure.LOGIN_REJECTED ->
            if (source.type == SourceType.STALKER) R.string.source_error_mac_rejected else R.string.source_error_login_rejected
        RefreshFailure.ACCOUNT_EXPIRED -> R.string.source_error_expired
        RefreshFailure.NO_NETWORK -> R.string.source_error_no_network
        RefreshFailure.HTTP_ERROR, RefreshFailure.IO_ERROR -> R.string.source_error_unreachable
        RefreshFailure.TOO_LARGE -> R.string.source_error_too_large
        RefreshFailure.INVALID_CONTENT -> R.string.source_error_no_channels
    }
}

/** "Xtream account · tv.example.net:8080 · viewer7": what kind of source it is, where it comes from and whose it is. */
@Composable
@ReadOnlyComposable
fun sourceOrigin(source: PlaylistSource): String {
    val host = SourceText.host(source.url)
    return listOfNotNull(
        stringResource(SourceText.kind(source.type)),
        // An account without a name of its own is called after its host.
        host.takeIf { it != SourceText.name(source) },
        source.accountLabel,
    ).joinToString(" · ")
}
