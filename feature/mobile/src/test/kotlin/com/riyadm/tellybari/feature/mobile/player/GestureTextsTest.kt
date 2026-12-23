package com.riyadm.tellybari.feature.mobile.player

import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.SwipeAction
import com.riyadm.tellybari.core.ui.R as UiR
import com.riyadm.tellybari.feature.mobile.R
import org.junit.Assert.assertEquals
import org.junit.Test

class GestureTextsTest {
    private fun settings(upDown: SwipeAction?, leftRight: SwipeAction) = AppSettings(swipeUpDown = upDown, swipeLeftRight = leftRight)

    @Test
    fun hint_saysWhatTheSwipesDo() {
        assertEquals(UiR.string.hint_touch, GestureTexts.hint(AppSettings()))
        assertEquals(
            R.string.mobile_hint_swipe_any,
            GestureTexts.hint(settings(SwipeAction.CHANGE_CHANNEL, SwipeAction.CHANGE_CHANNEL)),
        )
        assertEquals(R.string.mobile_hint_swipe_left_right, GestureTexts.hint(settings(SwipeAction.OFF, SwipeAction.CHANGE_CHANNEL)))
        assertEquals(R.string.mobile_hint_swipe_list_guide, GestureTexts.hint(settings(SwipeAction.LIST_AND_GUIDE, SwipeAction.OFF)))
        assertEquals(
            R.string.mobile_hint_swipe_all,
            GestureTexts.hint(settings(SwipeAction.LIST_AND_GUIDE, SwipeAction.CHANGE_CHANNEL)),
        )
        assertEquals(R.string.mobile_hint_tap, GestureTexts.hint(settings(SwipeAction.OFF, SwipeAction.OFF)))
    }

    @Test
    fun hint_withGesturesOffOrTheOlderSwitchOff_promisesNoSwipe() {
        assertEquals(
            R.string.mobile_hint_tap,
            GestureTexts.hint(settings(SwipeAction.CHANGE_CHANNEL, SwipeAction.CHANGE_CHANNEL).copy(gesturesEnabled = false)),
        )
        assertEquals(R.string.mobile_hint_tap, GestureTexts.hint(AppSettings(swipeToZap = false)))
    }

    @Test
    fun skipFailedSummary_mentionsSwipesOnlyWhenTheyChangeTheChannel() {
        assertEquals(R.string.mobile_skip_failed_summary, GestureTexts.skipFailedSummary(AppSettings()))
        assertEquals(
            R.string.mobile_skip_failed_summary,
            GestureTexts.skipFailedSummary(settings(SwipeAction.LIST_AND_GUIDE, SwipeAction.CHANGE_CHANNEL)),
        )
        for (s in listOf(
            settings(SwipeAction.LIST_AND_GUIDE, SwipeAction.OFF),
            settings(SwipeAction.OFF, SwipeAction.OFF),
            AppSettings(swipeToZap = false),
            AppSettings(gesturesEnabled = false),
        )) {
            assertEquals(R.string.mobile_skip_failed_summary_buttons, GestureTexts.skipFailedSummary(s))
        }
    }
}
