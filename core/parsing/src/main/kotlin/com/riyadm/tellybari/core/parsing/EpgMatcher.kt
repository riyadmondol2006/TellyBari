package com.riyadm.tellybari.core.parsing

/** One of our channels as seen by the EPG matcher. */
data class EpgTarget(val channelId: Long, val tvgId: String?, val name: String, val countryCode: String?)

/** How an XMLTV channel was matched to one of ours; lower ordinal = stronger. */
enum class EpgMatchKind {
    /** Same tvg-id, ignoring case. */
    EXACT_ID,
    /** Same id after removing a quality-only feed (`X.kr@SD` vs `X.kr@HD`). */
    QUALITY_VARIANT,
    /** The guide id has no feed and equals our id without its feed (`BBCNews.uk` vs `BBCNews.uk@Africa`). */
    BASE_ID,
    /** Same normalised display name and the same (known) country on both sides. */
    NAME_AND_COUNTRY,
}

/**
 * Maps XMLTV channel ids to our channel ids. Deliberately strict — a wrong match would show a fabricated schedule:
 * exact id -> id without feed -> normalised display name + same country. No fuzzy/partial matching.
 *
 * Each of our channels receives guide data from at most one XMLTV channel (its strongest match; ties go to the
 * channel declared first). Usage: [declare] every `<channel>`, then [resolve] programme channel ids.
 * Programmes whose channel was never declared are resolved by the id rules only.
 */
class EpgMatcher(targets: Collection<EpgTarget>) {
    private val byExact = HashMap<String, MutableList<Long>>()
    private val byCanonical = HashMap<String, MutableList<Long>>()
    private val byBase = HashMap<String, MutableList<Long>>()
    private val byNameCountry = HashMap<String, MutableList<Long>>()

    private val declared = LinkedHashMap<String, XmltvChannel>()
    private var mapping: HashMap<String, LongArray>? = null
    private val assignedTargets = HashSet<Long>()
    private val lateCache = HashMap<String, LongArray>()

    /** Number of our channels that received a mapping, per match kind (filled by [finish]/[resolve]). */
    val matchCounts: MutableMap<EpgMatchKind, Int> = java.util.EnumMap(EpgMatchKind::class.java)

    init {
        for (t in targets) {
            val tvg = ChannelKeys.cleanTvgId(t.tvgId)
            if (tvg != null) {
                byExact.getOrPut(tvg.lowercase()) { ArrayList(1) } += t.channelId
                ChannelKeys.canonicalTvgId(tvg)?.let { byCanonical.getOrPut(it) { ArrayList(1) } += t.channelId }
                byBase.getOrPut(ChannelKeys.baseTvgId(tvg)) { ArrayList(1) } += t.channelId
            }
            val country = t.countryCode
            if (country != null) {
                val n = normalizedName(t.name)
                if (n.isNotEmpty()) byNameCountry.getOrPut("$n|$country") { ArrayList(1) } += t.channelId
            }
        }
    }

    fun declare(channel: XmltvChannel) {
        check(mapping == null) { "declare() after the mapping was built" }
        declared.putIfAbsent(channel.id, channel)
    }

    /** Builds the mapping for all declared channels. Called automatically by the first [resolve]. */
    fun finish() {
        if (mapping != null) return
        data class Candidate(val xmltvId: String, val kind: EpgMatchKind, val order: Int)

        val best = HashMap<Long, Candidate>()
        fun offer(target: Long, candidate: Candidate) {
            val current = best[target]
            if (current == null || candidate.kind < current.kind ||
                (candidate.kind == current.kind && candidate.order < current.order)
            ) {
                best[target] = candidate
            }
        }

        // Name+country keys claimed by more than one guide channel are ambiguous and never used.
        val nameKeyOwners = HashMap<String, Int>()
        val nameKeysOf = HashMap<String, Set<String>>()
        for (ch in declared.values) {
            val country = Countries.fromTvgId(ch.id) ?: continue
            val keys = ch.displayNames.map { normalizedName(it) }.filter { it.isNotEmpty() }.map { "$it|$country" }.toSet()
            nameKeysOf[ch.id] = keys
            keys.forEach { nameKeyOwners[it] = (nameKeyOwners[it] ?: 0) + 1 }
        }

        declared.values.forEachIndexed { order, ch ->
            idMatches(ch.id).forEach { (kind, ids) -> ids.forEach { offer(it, Candidate(ch.id, kind, order)) } }
            nameKeysOf[ch.id]?.forEach { key ->
                if (nameKeyOwners[key] == 1) {
                    byNameCountry[key]?.forEach { offer(it, Candidate(ch.id, EpgMatchKind.NAME_AND_COUNTRY, order)) }
                }
            }
        }

        val result = HashMap<String, MutableList<Long>>()
        for ((target, c) in best) {
            result.getOrPut(c.xmltvId) { ArrayList(1) } += target
            assignedTargets += target
            matchCounts[c.kind] = (matchCounts[c.kind] ?: 0) + 1
        }
        mapping = HashMap<String, LongArray>(result.size).apply { result.forEach { (k, v) -> put(k, v.toLongArray()) } }
    }

    /** Our channel ids that should receive programmes of XMLTV channel [xmltvId] (empty when none). */
    fun resolve(xmltvId: String): LongArray {
        finish()
        mapping!![xmltvId]?.let { return it }
        if (xmltvId in declared) return EMPTY
        lateCache[xmltvId]?.let { return it }
        // Undeclared guide channel: id rules only, and only for channels that have no guide channel yet.
        val matches = idMatches(xmltvId)
        val chosen = matches.firstOrNull { (_, ids) -> ids.any { it !in assignedTargets } }
        val ids = chosen?.second?.filter { it !in assignedTargets }?.toLongArray() ?: EMPTY
        ids.forEach { assignedTargets += it }
        if (chosen != null && ids.isNotEmpty()) matchCounts[chosen.first] = (matchCounts[chosen.first] ?: 0) + ids.size
        lateCache[xmltvId] = ids
        return ids
    }

    /** Ids matched by the id rules, strongest first. */
    private fun idMatches(xmltvId: String): List<Pair<EpgMatchKind, List<Long>>> {
        val clean = ChannelKeys.cleanTvgId(xmltvId) ?: return emptyList()
        val out = ArrayList<Pair<EpgMatchKind, List<Long>>>(3)
        byExact[clean.lowercase()]?.let { out += EpgMatchKind.EXACT_ID to it }
        ChannelKeys.canonicalTvgId(clean)?.let { canonical -> byCanonical[canonical]?.let { out += EpgMatchKind.QUALITY_VARIANT to it } }
        if (ChannelKeys.feedOf(clean) == null) byBase[clean.lowercase()]?.let { out += EpgMatchKind.BASE_ID to it }
        return out
    }

    private fun normalizedName(name: String): String = SearchText.fold(ChannelNames.clean(name).name)

    private companion object {
        val EMPTY = LongArray(0)
    }
}
