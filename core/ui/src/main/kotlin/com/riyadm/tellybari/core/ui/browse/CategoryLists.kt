package com.riyadm.tellybari.core.ui.browse

import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.model.KnownCategories

/**
 * Category lists (DECISIONS D42). They exist only while Settings › Channels › "Channel categories"
 * (`AppSettings.showCategories`, off by default) is on; the shared ViewModels apply these rules so TV and phones agree.
 */
object CategoryLists {
    private val position: Map<String, Int> = KnownCategories.displayOrder.withIndex().associate { (i, id) -> id to i }

    /** The curated categories in display order ("General" last), then any other id (user-added lists) by size. */
    fun order(all: List<Facet>): List<Facet> {
        val curated = all.filter { it.id in position }.sortedBy { position.getValue(it.id) }
        val others = all.filter { it.id !in position }.sortedByDescending { it.count }
        return curated + others
    }

    /** [filter] itself, or All channels when it is a category list while categories are off. */
    fun usable(filter: ChannelFilter, showCategories: Boolean): ChannelFilter =
        if (!showCategories && filter is ChannelFilter.Category) ChannelFilter.All else filter
}
