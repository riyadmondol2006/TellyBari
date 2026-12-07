package com.riyadm.tellybari.feature.mobile.app

import androidx.compose.runtime.Stable
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.feature.mobile.layout.MobileTab

/** Navigation actions handed to the tab screens. */
@Stable
class MobileNav(
    private val app: MobileAppState,
    /** Tune [Channel] (Up/Down then follows [ChannelFilter] when given) and show Live TV. */
    val watch: (Channel, ChannelFilter?) -> Unit,
) {
    /** The open More sub-page, or null for the More root. */
    val moreRoute: MoreRoute? get() = app.moreStack.lastOrNull()

    fun openChannelActions(channel: Channel) {
        app.channelActions = channel
    }

    fun openSheet(sheet: QuickSheet) {
        app.sheet = sheet
    }

    fun selectTab(tab: MobileTab) = app.selectTab(tab)

    fun push(route: MoreRoute) = app.push(route)

    fun openMore(route: MoreRoute) = app.openMore(route)

    fun pop() = app.pop()
}
