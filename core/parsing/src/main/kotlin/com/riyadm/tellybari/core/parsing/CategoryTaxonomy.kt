package com.riyadm.tellybari.core.parsing

import com.riyadm.tellybari.core.model.KnownCategories

/**
 * TellyBari's curated channel categories (DECISIONS D42): 16 plain ids, and the rule that turns IPTV-org's own playlist
 * categories into them.
 *
 * [fold] must stay identical to `fold` in `tools/categories/merge.py`: the curated asset
 * (`core/data/src/main/assets/channel_categories.tsv`) lists only the channels whose curated categories differ from
 * `fold(playlist categories)`, so every other channel's categories come from [fold] here.
 */
object CategoryTaxonomy {
    /** The 16 ids in display order, "general" last. */
    val ids: List<String> = KnownCategories.displayOrder

    const val GENERAL = KnownCategories.GENERAL

    /** A channel carries at most this many curated categories. */
    const val MAX_PER_CHANNEL = 2

    /** Bounds for the override file: it is treated as data even though it ships in the APK. */
    const val MAX_OVERRIDE_BYTES = 256 * 1024
    const val MAX_OVERRIDE_ROWS = 20_000
    const val MAX_KEY_LENGTH = 256

    private val idSet: Set<String> = ids.toHashSet()

    /** IPTV-org categories that are not curated ids themselves. Same table as FOLD in merge.py. */
    private val FOLD: Map<String, String> = mapOf(
        "animation" to "kids",
        "comedy" to "entertainment",
        "cooking" to "lifestyle",
        "travel" to "lifestyle",
        "outdoor" to "lifestyle",
        "auto" to "lifestyle",
        "relax" to "lifestyle",
        "science" to "documentary",
        "classic" to "movies",
        "culture" to "entertainment",
        "family" to "entertainment",
        "public" to "general",
        "interactive" to "entertainment",
    )

    fun isCurated(id: String): Boolean = id in idSet

    /** The curated id an IPTV-org category becomes, or null when it is dropped (an id outside both lists). */
    fun foldOne(id: String): String? = (FOLD[id] ?: id).takeIf { it in idSet }

    /**
     * Playlist categories (lowercase ids, as `Categories.fromGroupTitle` gives them) -> curated ids: each one mapped
     * through the fold table, unknown ids dropped, duplicates dropped, "general" only when nothing specific remains,
     * at most [MAX_PER_CHANNEL]. Never empty.
     */
    fun fold(hints: List<String>): List<String> {
        val out = ArrayList<String>(hints.size)
        for (h in hints) {
            val id = foldOne(h) ?: continue
            if (id !in out) out += id
        }
        val specific = out.filter { it != GENERAL }
        return (specific.ifEmpty { listOf(GENERAL) }).take(MAX_PER_CHANNEL)
    }

    /**
     * Parses the override file: `key<TAB>id[;id]` per line, `#` comments and blank lines ignored. A line with an
     * unknown id, more than [MAX_PER_CHANNEL] ids, a repeated id, an empty or over-long key, or a key already seen is
     * skipped (counted in [CategoryOverrides.skipped]); reading stops after [MAX_OVERRIDE_ROWS] rows.
     */
    fun parseOverrides(text: String): CategoryOverrides {
        val out = HashMap<String, List<String>>()
        var skipped = 0
        for (raw in text.lineSequence()) {
            val line = raw.trimEnd('\r')
            if (line.isBlank() || line.startsWith("#")) continue
            if (out.size >= MAX_OVERRIDE_ROWS) {
                skipped++
                continue
            }
            val tab = line.indexOf('\t')
            val key = if (tab > 0) line.substring(0, tab) else ""
            val cats = if (tab > 0) line.substring(tab + 1).split(';') else emptyList()
            val valid = key.isNotEmpty() && key.length <= MAX_KEY_LENGTH && key.none { it.isWhitespace() } &&
                cats.size in 1..MAX_PER_CHANNEL && cats.all { it in idSet } && cats.distinct().size == cats.size &&
                key !in out
            if (valid) out[key] = cats else skipped++
        }
        return CategoryOverrides(out, skipped)
    }
}

/** Curated categories for channels whose categories differ from [CategoryTaxonomy.fold], keyed by channel key. */
data class CategoryOverrides(val byKey: Map<String, List<String>>, val skipped: Int = 0) {
    /** The curated categories of a built-in channel: its override, else its folded playlist categories. */
    fun categoriesFor(key: String, playlistCategories: List<String>): List<String> =
        byKey[key] ?: CategoryTaxonomy.fold(playlistCategories)

    companion object {
        val EMPTY = CategoryOverrides(emptyMap())
    }
}
