package com.riyadm.tellybari.core.data.playlist

import androidx.room.withTransaction
import com.riyadm.tellybari.core.data.chunkedUpdate
import com.riyadm.tellybari.core.data.db.ChannelEntity
import com.riyadm.tellybari.core.data.Clock
import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.data.buildSearchText
import com.riyadm.tellybari.core.data.db.ChannelLanguageEntity
import com.riyadm.tellybari.core.data.db.MetaEntity
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.joinList
import com.riyadm.tellybari.core.data.net.DownloadLimits
import com.riyadm.tellybari.core.data.net.DownloadOutcome
import com.riyadm.tellybari.core.data.net.MetadataDownloader
import com.riyadm.tellybari.core.data.splitList
import com.riyadm.tellybari.core.parsing.ChannelKeys
import com.riyadm.tellybari.core.parsing.ChannelNames
import com.riyadm.tellybari.core.parsing.Countries
import com.riyadm.tellybari.core.parsing.Languages
import com.riyadm.tellybari.core.parsing.M3uParser
import java.io.InputStreamReader

/**
 * Optional second pass after the main import: IPTV-org's index.language.m3u lists the same channels grouped by
 * language (group-title = English language name). Matching is by the same channel key as the main import.
 * Any failure leaves everything as it was — languages simply stay unknown.
 */
class LanguageEnricher(
    private val db: TellyBariDatabase,
    private val downloader: MetadataDownloader,
    private val clock: Clock,
    private val url: String = DEFAULT_URL,
    private val minIntervalMillis: Long = 20L * 60 * 60 * 1000,
    private val limits: DownloadLimits = DownloadLimits(maxBytes = 40L * 1024 * 1024, maxDecodedBytes = 80L * 1024 * 1024),
) {
    /** Returns the number of channels whose languages changed, or null when nothing was done. */
    suspend fun enrichIfNeeded(force: Boolean): Int? {
        val meta = db.metaDao()
        val last = meta.get(KEY_LAST_SUCCESS)?.toLongOrNull()
        val now = clock.nowMillis()
        if (!force && last != null && now - last in 0 until minIntervalMillis) return null
        val etag = meta.get(KEY_ETAG).takeUnless { force || last == null }
        val outcome = downloader.download(url, etag, null, limits) { input ->
            val byKey = HashMap<String, MutableSet<String>>()
            M3uParser().parse(InputStreamReader(input, Charsets.UTF_8)) { e ->
                val language = Languages.codeForEnglishName(e.groupTitle) ?: return@parse
                val tvgId = ChannelKeys.cleanTvgId(e.tvgId)
                val name = ChannelNames.clean(e.rawName).name
                if (name.isEmpty() && tvgId == null) return@parse
                val country = Countries.fromTvgId(tvgId) ?: Countries.fromAttribute(e.attributes["tvg-country"])
                val key = ChannelKeys.forChannel(tvgId, name, country)
                byKey.getOrPut(key) { LinkedHashSet(2) } += language
            }
            byKey
        }
        return when (outcome) {
            is DownloadOutcome.NotModified -> {
                meta.put(MetaEntity(KEY_LAST_SUCCESS, now.toString()))
                null
            }
            is DownloadOutcome.Failed -> {
                DataLog.w("Languages", "language playlist unavailable: ${outcome.reason}")
                null
            }
            is DownloadOutcome.Success -> {
                val changed = apply(outcome.value)
                meta.put(MetaEntity(KEY_LAST_SUCCESS, now.toString()))
                outcome.etag?.let { meta.put(MetaEntity(KEY_ETAG, it)) } ?: meta.delete(KEY_ETAG)
                DataLog.i("Languages", "languages known for ${outcome.value.size} keys, $changed channels changed")
                changed
            }
        }
    }

    /** Applies key -> ISO 639-3 languages in one transaction. Channels not listed keep what they have. */
    suspend fun apply(languagesByKey: Map<String, Set<String>>): Int = db.withTransaction {
        // Collected and written in bulk: one DAO call per channel is far too slow on phones/TV boxes.
        val updates = ArrayList<ChannelEntity>()
        val rows = ArrayList<ChannelLanguageEntity>()
        for (c in db.channelDao().allEntities()) {
            val langs = languagesByKey[c.key]?.toList()?.take(Languages.MAX_LANGUAGES) ?: continue
            val joined = langs.joinList()
            if (joined == c.languages) continue
            val search = buildSearchText(c.name, c.tvgId, c.countryCode, c.categories.splitList(), langs)
            updates += c.copy(languages = joined, searchText = search)
            langs.mapTo(rows) { ChannelLanguageEntity(c.id, it) }
        }
        updates.map { it.id }.chunkedUpdate { db.languageDao().deleteForIds(it) }
        rows.chunkedUpdate { db.languageDao().insertAll(it) }
        updates.chunkedUpdate { db.channelDao().updateAll(it) }
        updates.size
    }

    companion object {
        const val DEFAULT_URL = "https://iptv-org.github.io/iptv/index.language.m3u"
        private const val KEY_ETAG = "languages.etag"
        private const val KEY_LAST_SUCCESS = "languages.last_success"
    }
}
