package com.riyadm.tellybari.feature.mobile.player

import androidx.annotation.StringRes
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.SwipeAction
import com.riyadm.tellybari.core.model.upDownSwipe
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.R

/** Texts that explain the swipes to the viewer: they always say what the swipes do with the choices made in Settings. */
object GestureTexts {
    /** True when at least one swipe changes the channel. */
    fun swipesChangeChannel(settings: AppSettings): Boolean = settings.gesturesEnabled &&
        (settings.upDownSwipe() == SwipeAction.CHANGE_CHANNEL || settings.swipeLeftRight == SwipeAction.CHANGE_CHANNEL)

    /** The first-run hint on the picture. */
    @StringRes
    fun hint(settings: AppSettings): Int {
        val leftRight = settings.gesturesEnabled && settings.swipeLeftRight == SwipeAction.CHANGE_CHANNEL
        val upDown = if (settings.gesturesEnabled) settings.upDownSwipe() else SwipeAction.OFF
        return when (upDown) {
            SwipeAction.CHANGE_CHANNEL -> if (leftRight) R.string.mobile_hint_swipe_any else UiR.string.hint_touch
            SwipeAction.LIST_AND_GUIDE ->
                if (leftRight) R.string.mobile_hint_swipe_all else R.string.mobile_hint_swipe_list_guide
            SwipeAction.OFF -> if (leftRight) R.string.mobile_hint_swipe_left_right else R.string.mobile_hint_tap
        }
    }

    /** Settings › Playback › "Skip channels that don't work when changing channels". */
    @StringRes
    fun skipFailedSummary(settings: AppSettings): Int =
        if (swipesChangeChannel(settings)) R.string.mobile_skip_failed_summary else R.string.mobile_skip_failed_summary_buttons
}
