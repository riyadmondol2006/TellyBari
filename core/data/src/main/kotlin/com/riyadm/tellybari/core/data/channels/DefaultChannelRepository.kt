package com.riyadm.tellybari.core.data.channels

import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import com.riyadm.tellybari.core.data.Clock
import com.riyadm.tellybari.core.data.account.sourceType
import com.riyadm.tellybari.core.data.db.ChannelPrefEntity
import com.riyadm.tellybari.core.data.db.FacetRow
import com.riyadm.tellybari.core.data.db.TellyBariDatabase
import com.riyadm.tellybari.core.data.toModel
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.model.SortMode
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.model.StreamSource
import com.riyadm.tellybari.core.parsing.Countries
import com.riyadm.tellybari.core.parsing.SearchQuery
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class DefaultChannelRepository(
    private val db: TellyBariDatabase,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val deviceCountry: () -> String? = { Locale.getDefault().country },
) : ChannelRepository {

    private val dao get() = db.channelDao()

    private val hideUnavailable: Flow<Boolean>
        get() = settings.settings.map { it.hideUnavailableChannels || it.simpleMode }.distinctUntilChanged()

    override fun observeLineup(filter: ChannelFilter, sort: SortMode): Flow<List<Channel>> {
        return combine(hideUnavailable, unavailabilityExpiries()) { hide, now -> hide to now }
            .flatMapLatest { (hide, now) ->
                val query = ChannelQueries.lineup(filter, sort, hideUnavailableAt = if (hide) now else null)
                dao.observeRows(query).map { rows -> rows.map { it.toModel(now) } }
            }
            .distinctUntilChanged()
    }

    /**
     * The only time-dependent part of a lineup is temporary unavailability (channels.unavailable_until). Emits the
     * current time once, then again just after each stored end time passes (re-checked at least every
     * [MAX_EXPIRY_WAIT_MILLIS] while any is pending, in case the wall clock was changed).
     *
     * This replaces a fixed 5-minute re-query of the whole lineup (11k rows with the default playlist), which also
     * ran while the app sat in the background. Changes of the stored values themselves need no tick: the lineup
     * query observes the channels table.
     */
    private fun unavailabilityExpiries(): Flow<Long> = channelFlow {
        var evaluatedAt = clock.nowMillis()
        send(evaluatedAt)
        dao.observeUnavailableUntil().distinctUntilChanged().collectLatest { untils ->
            while (true) {
                val now = clock.nowMillis()
                // An unavailability that ended after the lineup was last evaluated (for example while this list was
                // on its way, or while the device was busy) must bring the channel back now, not never.
                if (untils.any { it in (evaluatedAt + 1)..now }) {
                    evaluatedAt = now
                    send(now)
                }
                val next = untils.filter { it > now }.minOrNull() ?: break
                delay((next - now + EXPIRY_SLACK_MILLIS).coerceAtMost(MAX_EXPIRY_WAIT_MILLIS))
                evaluatedAt = clock.nowMillis()
                send(evaluatedAt)
            }
        }
    }

    override fun search(query: String, filter: ChannelFilter, limit: Int): Flow<List<Channel>> {
        val q = SearchQuery(query)
        if (q.isEmpty) return flowOf(emptyList())
        val sql = ChannelQueries.search(q, filter, limit.coerceIn(1, 1000))
        return dao.observeRows(sql).map { rows ->
            val now = clock.nowMillis()
            rows.map { it.toModel(now) }
        }
    }

    override fun observeChannel(id: Long): Flow<Channel?> = dao.observeRow(id).map { it?.toModel(clock.nowMillis()) }

    override suspend fun getChannel(id: Long): Channel? = dao.getRow(id)?.toModel(clock.nowMillis())

    override suspend fun getChannelByKey(key: String): Channel? = dao.getRowByKey(key)?.toModel(clock.nowMillis())

    override suspend fun getChannelByNumber(number: Int): Channel? = dao.getRowByNumber(number)?.toModel(clock.nowMillis())

    override suspend fun getStreams(channelId: Long): List<StreamSource> {
        val now = clock.nowMillis()
        // Streams of an account that is switched off stay stored (the channel may be a favorite) but are not played: nothing
        // is sent to its provider then. Streams of switched-off playlists have always stayed usable for favorites.
        val accounts = db.sourceDao().playlists().filter { it.sourceType() != SourceType.M3U }.associateBy { it.id }
        // Nor are those its provider no longer lists: it may have moved the channel, for example behind the parental lock.
        val usable = db.streamDao().forChannel(channelId).filter { s -> accounts[s.sourceId]?.let { it.enabled && s.inPlaylist } ?: true }
        return StreamHealthPolicy.order(usable, now).map { it.toModel(fromAccount = it.sourceId in accounts) }
    }

    override fun observeCategories(): Flow<List<Facet>> = facets(dao::observeCategoryFacets)

    override fun observeCountries(): Flow<List<Facet>> = facets(dao::observeCountryFacets)

    override fun observeLanguages(): Flow<List<Facet>> = facets(dao::observeLanguageFacets)

    /** Facet counts with the same visibility as [observeLineup] (channels that do not work left out when it hides them). */
    private fun facets(query: (Long?) -> Flow<List<FacetRow>>): Flow<List<Facet>> =
        hideUnavailable
            .flatMapLatest { hide -> if (hide) unavailabilityExpiries().map<Long, Long?> { it } else flowOf(null) }
            .distinctUntilChanged()
            .flatMapLatest { hideAt -> query(hideAt) }
            .map { it.toFacets() }
            .distinctUntilChanged()

    override fun observeHiddenChannels(): Flow<List<Channel>> =
        dao.observeHidden().map { rows -> rows.map { it.toModel(clock.nowMillis()) } }

    override fun observeBlockedChannels(): Flow<List<Channel>> =
        dao.observeBlocked().map { rows -> rows.map { it.toModel(clock.nowMillis()) } }

    override suspend fun setHidden(channelId: Long, hidden: Boolean) {
        updatePref(channelId) { it.copy(hidden = hidden) }
    }

    override suspend fun setBlocked(channelId: Long, blocked: Boolean) {
        updatePref(channelId) { it.copy(blocked = blocked) }
    }

    override suspend fun setCustomNumber(channelId: Long, number: Int?): Boolean {
        if (number != null && number !in 1..MAX_CUSTOM_NUMBER) return false
        return db.withTransaction {
            val key = dao.keyOf(channelId) ?: return@withTransaction false
            if (number != null && (dao.isNumberUsedByOther(number, key) || db.prefsDao().isCustomNumberUsedByOther(number, key))) {
                return@withTransaction false
            }
            writePref(key) { it.copy(customNumber = number) }
            true
        }
    }

    private suspend fun updatePref(channelId: Long, change: (ChannelPrefEntity) -> ChannelPrefEntity) {
        db.withTransaction {
            val key = dao.keyOf(channelId) ?: return@withTransaction
            writePref(key, change)
        }
    }

    /** Writes channel_prefs (source of truth, keyed by channel key) and the denormalised channel columns. */
    private suspend fun writePref(key: String, change: (ChannelPrefEntity) -> ChannelPrefEntity) {
        val prefs = db.prefsDao()
        val current = prefs.get(key) ?: ChannelPrefEntity(channelKey = key, updatedAt = clock.nowMillis())
        prefs.upsert(change(current).copy(updatedAt = clock.nowMillis()))
        prefs.deleteIfEmpty(key)
        dao.applyPrefsFor(key)
        dao.recomputeEffectiveNumberFor(key)
    }

    override suspend fun count(): Int = dao.count()

    override suspend fun firstLaunchCandidates(limit: Int): List<Channel> {
        val now = clock.nowMillis()
        val preferred = Countries.normalize(settings.settings.value.preferredCountry)
            ?: Countries.normalize(runCatching { deviceCountry() }.getOrNull())
        val pool = LinkedHashMap<Long, com.riyadm.tellybari.core.data.db.ChannelRow>()
        dao.getRowsByKeys(FirstLaunch.CURATED_KEYS).forEach { pool[it.channel.id] = it }
        if (preferred != null) {
            dao.queryRows(ChannelQueries.countryCandidates(preferred, FirstLaunch.COUNTRY_CATEGORIES, COUNTRY_POOL))
                .forEach { pool[it.channel.id] = it }
        }
        val recent = db.streamDao().channelsWithSuccessSince(now - StreamHealthPolicy.RECENT_SUCCESS_MILLIS).take(RECENT_POOL)
        if (recent.isNotEmpty()) {
            dao.queryRows(ChannelQueries.byIds(recent)).forEach { pool[it.channel.id] = it }
        }
        if (pool.isEmpty()) return emptyList()
        val streams = db.streamDao().forChannels(pool.keys.toList()).groupBy { it.channelId }
        return pool.values
            .mapNotNull { row ->
                val score = FirstLaunch.score(row.channel, streams[row.channel.id].orEmpty(), preferred, now) ?: return@mapNotNull null
                row to score
            }
            .sortedWith(compareByDescending<Pair<com.riyadm.tellybari.core.data.db.ChannelRow, Int>> { it.second }.thenBy { it.first.channel.number })
            .take(limit.coerceAtLeast(0))
            .map { it.first.toModel(now) }
    }

    private fun List<FacetRow>.toFacets() = map { Facet(it.id, it.count) }

    companion object {
        const val MAX_CUSTOM_NUMBER = 99_999
        private const val EXPIRY_SLACK_MILLIS = 1_000L
        private const val MAX_EXPIRY_WAIT_MILLIS = 30 * 60_000L
        private const val COUNTRY_POOL = 200
        private const val RECENT_POOL = 100
    }
}

/** SQL for lineup and search. All filters use indexed columns or indexed join tables. */
internal object ChannelQueries {
    private const val SELECT =
        "SELECT c.*, EXISTS(SELECT 1 FROM favorite_items fi WHERE fi.channel_key = c.`key`) AS is_favorite FROM channels c"

    private class Parts(val join: String, val where: String, val args: List<Any>, val naturalOrder: String)

    private fun filterParts(filter: ChannelFilter): Parts = when (filter) {
        ChannelFilter.All -> Parts("", "c.in_playlist = 1", emptyList(), "c.playlist_order")
        is ChannelFilter.Favorites -> Parts(
            "JOIN favorite_items f ON f.channel_key = c.`key` AND f.group_id = ?",
            "1",
            listOf(filter.groupId),
            "f.position, f.added_at",
        )
        ChannelFilter.Recent -> Parts("JOIN history h ON h.channel_key = c.`key`", "1", emptyList(), "h.last_watched_at DESC")
        is ChannelFilter.Category -> Parts(
            "",
            "c.in_playlist = 1 AND c.id IN (SELECT channel_id FROM channel_categories WHERE category = ?)",
            listOf(filter.id),
            "c.playlist_order",
        )
        is ChannelFilter.Country -> Parts("", "c.in_playlist = 1 AND c.country_code = ?", listOf(filter.code.uppercase(Locale.ROOT)), "c.playlist_order")
        is ChannelFilter.Language -> Parts(
            "",
            "c.in_playlist = 1 AND c.id IN (SELECT channel_id FROM channel_languages WHERE language = ?)",
            listOf(filter.code.lowercase(Locale.ROOT)),
            "c.playlist_order",
        )
    }

    /**
     * Lineup: hidden and blocked excluded. Sorting: NUMBER and NAME as named; PLAYLIST uses the natural order of the
     * filter (playlist order, the user's favorites order, or most recent first).
     */
    fun lineup(filter: ChannelFilter, sort: SortMode, hideUnavailableAt: Long?): SimpleSQLiteQuery {
        val p = filterParts(filter)
        val args = ArrayList<Any>(p.args)
        val sb = StringBuilder(SELECT).append(' ').append(p.join)
            .append(" WHERE c.hidden = 0 AND c.blocked = 0 AND ").append(p.where)
        if (hideUnavailableAt != null) {
            sb.append(" AND (c.unavailable_until IS NULL OR c.unavailable_until <= ?)")
            args += hideUnavailableAt
        }
        sb.append(" ORDER BY ").append(
            when (sort) {
                SortMode.NUMBER -> "c.number, c.id"
                SortMode.NAME -> "c.name_sort, c.number"
                SortMode.PLAYLIST -> "${p.naturalOrder}, c.number"
            },
        )
        return SimpleSQLiteQuery(sb.toString(), args.toTypedArray())
    }

    /**
     * Search: every query token must prefix a word of search_text, or the folded query must occur inside the name,
     * or the query is the channel number. Ranked: number, exact name, the query beginning the name or a word of it,
     * word prefix, contains; equal ranks by channel number.
     */
    fun search(q: SearchQuery, filter: ChannelFilter, limit: Int): SimpleSQLiteQuery {
        val p = filterParts(filter)
        val args = ArrayList<Any>(p.args)
        val sb = StringBuilder(SELECT).append(' ').append(p.join)
            .append(" WHERE c.hidden = 0 AND c.blocked = 0 AND ").append(p.where).append(" AND (")
        val conditions = ArrayList<String>(3)
        if (q.number != null) {
            conditions += "c.number = ?"
            args += q.number!!
        }
        conditions += q.tokens.joinToString(" AND ", prefix = "(", postfix = ")") {
            args += "% " + escapeLike(it) + "%"
            "(' ' || c.search_text) LIKE ? ESCAPE '\\'"
        }
        conditions += "c.name_sort LIKE ? ESCAPE '\\'"
        args += "%" + escapeLike(q.folded) + "%"
        sb.append(conditions.joinToString(" OR ")).append(") ORDER BY CASE")
        if (q.number != null) {
            sb.append(" WHEN c.number = ? THEN 0")
            args += q.number!!
        }
        sb.append(" WHEN c.name_sort = ? THEN 1")
        args += q.folded
        // The query begins the name or any word of it: "News 12+" and "ABC News" rank alike, then by number.
        sb.append(" WHEN (' ' || c.name_sort) LIKE ? ESCAPE '\\' THEN 2")
        args += "% " + escapeLike(q.folded) + "%"
        sb.append(" WHEN ").append(
            q.tokens.joinToString(" AND ") {
                args += "% " + escapeLike(it) + "%"
                "(' ' || c.search_text) LIKE ? ESCAPE '\\'"
            },
        ).append(" THEN 3 ELSE 4 END, c.number LIMIT ?")
        args += limit
        return SimpleSQLiteQuery(sb.toString(), args.toTypedArray())
    }

    fun countryCandidates(country: String, categories: List<String>, limit: Int): SimpleSQLiteQuery {
        val placeholders = categories.joinToString(",") { "?" }
        val args = ArrayList<Any>()
        args += country
        args.addAll(categories)
        args += limit
        return SimpleSQLiteQuery(
            "$SELECT WHERE c.hidden = 0 AND c.blocked = 0 AND c.in_playlist = 1 AND c.country_code = ? AND " +
                "c.id IN (SELECT channel_id FROM channel_categories WHERE category IN ($placeholders)) " +
                "ORDER BY c.number LIMIT ?",
            args.toTypedArray(),
        )
    }

    fun byIds(ids: List<Long>): SimpleSQLiteQuery {
        val limited = ids.take(500)
        return SimpleSQLiteQuery("$SELECT WHERE c.id IN (${limited.joinToString(",") { "?" }})", limited.toTypedArray<Any>())
    }

    private fun escapeLike(s: String): String = s.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_")
}
