package com.riyadm.tellybari.core.data

import com.riyadm.tellybari.core.data.settings.SettingsJson
import com.riyadm.tellybari.core.data.settings.SettingsSanitizer
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.SwipeAction
import com.riyadm.tellybari.core.model.upDownSwipe
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The phone's swipe choices as they are read back from the settings file and from backups, older ones included. */
class SwipeSettingsTest {
    private fun read(json: String): AppSettings =
        SettingsSanitizer.sanitize(SettingsJson.decodeFromString(AppSettings.serializer(), json))

    @Test
    fun leftRight_neverOpensListAndGuide() {
        assertEquals(SwipeAction.OFF, read("""{"swipeLeftRight":"LIST_AND_GUIDE"}""").swipeLeftRight)
        assertEquals(SwipeAction.CHANGE_CHANNEL, read("""{"swipeLeftRight":"CHANGE_CHANNEL"}""").swipeLeftRight)
        assertEquals(SwipeAction.OFF, read("{}").swipeLeftRight)
        // Up/down keeps it.
        assertEquals(SwipeAction.LIST_AND_GUIDE, read("""{"swipeUpDown":"LIST_AND_GUIDE"}""").swipeUpDown)
    }

    @Test
    fun olderSettings_keepTheirMeaning_untilTheViewerChooses() {
        assertEquals(SwipeAction.CHANGE_CHANNEL, read("{}").upDownSwipe())
        assertEquals(SwipeAction.OFF, read("""{"swipeToZap":false}""").upDownSwipe())
        assertEquals(SwipeAction.CHANGE_CHANNEL, read("""{"swipeToZap":true}""").upDownSwipe())
        assertEquals(
            SwipeAction.LIST_AND_GUIDE,
            read("""{"swipeToZap":false,"swipeUpDown":"LIST_AND_GUIDE"}""").upDownSwipe(),
        )
    }

    @Test
    fun unknownChoice_fallsBackToTheDefault() {
        val s = read("""{"swipeUpDown":"DANCE","swipeLeftRight":"DANCE"}""")
        assertNull(s.swipeUpDown)
        assertEquals(SwipeAction.CHANGE_CHANNEL, s.upDownSwipe())
        assertEquals(SwipeAction.OFF, s.swipeLeftRight)
    }

    @Test
    fun choices_surviveARoundTrip() {
        val s = AppSettings(swipeUpDown = SwipeAction.OFF, swipeLeftRight = SwipeAction.CHANGE_CHANNEL)
        assertEquals(s, read(SettingsJson.encodeToString(AppSettings.serializer(), s)))
    }
}
