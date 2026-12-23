package com.riyadm.tellybari.core.ui.settings

import androidx.compose.runtime.saveable.SaverScope
import com.riyadm.tellybari.core.model.EpgSource
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.ui.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** Screens name the server of a source, never a login, token or password that may be in its address. */
class SourceTextTest {
    @Test
    fun hostOnly() {
        assertEquals("tv.example.net:8080", SourceText.host("http://tv.example.net:8080/get.php?username=u&password=p"))
        assertEquals("tv.example.net", SourceText.host("https://user:pw@tv.example.net/xmltv.php"))
        assertEquals("tv.example.net", SourceText.host("https://tv.example.net?token=abc@x"))
        assertEquals("tv.example.net", SourceText.host("http://tv.example.net/live/user/pass/1.ts"))
        assertEquals("tv.example.net", SourceText.host("tv.example.net/a"))
    }

    @Test
    fun aListNamedAfterItsLinkByAnOlderVersion_showsTheHost() {
        val link = "http://tv.example.net/get.php?username=u&password=p"
        assertEquals("tv.example.net", SourceText.name(PlaylistSource(2, link, link)))
        assertEquals("Family", SourceText.name(PlaylistSource(2, "Family", link)))
    }

    @Test
    fun guidesOfOneServerAreNumbered() {
        val titles = SourceText.guideTitles(
            listOf(
                EpgSource(1, "http://a.example/xmltv.php?username=u&password=p"),
                EpgSource(2, "https://b.example/one.xml"),
                EpgSource(3, "http://a.example/USER/PASS/guide.xml"),
            ),
        )
        assertEquals(mapOf(1L to "a.example (1)", 2L to "b.example", 3L to "a.example (2)"), titles)
    }

    @Test
    fun everyFailureHasAReason() {
        val ok = PlaylistSource(2, "Mine", "http://a.example", type = SourceType.XTREAM)
        assertNull(SourceText.failure(ok))
        for (f in RefreshFailure.entries) assertNotNull(SourceText.failure(ok.copy(lastError = f)))
        assertEquals(
            R.string.source_error_mac_rejected,
            SourceText.failure(ok.copy(type = SourceType.STALKER, lastError = RefreshFailure.LOGIN_REJECTED)),
        )
    }

    @Test
    fun theSavedForm_hasEverythingButThePassword() {
        val form = AccountFormState().apply {
            address = "tv.example.net"
            username = "viewer7"
            password = "hunter2"
            macAddress = "00:1A:79:00:00:01"
            name = "Living room"
            portalLogin = true
        }
        val saved = with(AccountFormState.Saver) { SaverScope { true }.save(form) }!!
        assertFalse(saved.toString().contains("hunter2"))
        val restored = AccountFormState.Saver.restore(saved)!!
        assertEquals(
            listOf("tv.example.net", "viewer7", "", "00:1A:79:00:00:01", "Living room", true),
            listOf(restored.address, restored.username, restored.password, restored.macAddress, restored.name, restored.portalLogin),
        )
    }
}
