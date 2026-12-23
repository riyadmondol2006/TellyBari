package com.riyadm.tellybari.feature.mobile.screenshot

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.espresso.Espresso
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AddSourceResult
import com.riyadm.tellybari.core.model.EpgSource
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.feature.mobile.MobileApp
import com.riyadm.tellybari.feature.mobile.player.LocalVideoEnabled
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Adding an account on a phone, and the lists of sources, at the normal and the largest system font size. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = TestApp::class, qualifiers = ScreenshotHarness.PHONE)
class AddAccountPhoneTest : ScreenshotHarness() {
    private val sources = listOf(
        PlaylistSource(
            PlaylistSource.DEFAULT_ID, PlaylistSource.DEFAULT_NAME, PlaylistSource.DEFAULT_URL, isBuiltIn = true,
            lastSuccessAt = 2_000, lastAttemptAt = 1_000, channelCount = 11_423,
        ),
        PlaylistSource(
            2, "tv.example.net:8080", "http://tv.example.net:8080", type = SourceType.XTREAM, accountLabel = "viewer7",
            lastSuccessAt = 1_000, lastAttemptAt = 2_000, channelCount = 1_204, lastError = RefreshFailure.LOGIN_REJECTED,
        ),
        PlaylistSource(
            3, "Living room", "http://portal.example.org/c", type = SourceType.STALKER, accountLabel = "00:1A:79:00:00:01",
            lastSuccessAt = 2_000, lastAttemptAt = 1_000, channelCount = 860,
        ),
        // Saved by an older version, which used the whole link as the name.
        PlaylistSource(
            4, "http://lists.example.org/get.php?username=u&password=hunter2", "http://lists.example.org/get.php?username=u&password=hunter2",
            lastSuccessAt = 2_000, lastAttemptAt = 1_000, channelCount = 31,
        ),
    )
    private val guides = listOf(
        EpgSource(1, "http://tv.example.net:8080/xmltv.php?username=viewer7&password=hunter2", fromPlaylist = true),
        EpgSource(2, "https://user:hunter2@guide.example.org/USER/hunter2/a.xml"),
        EpgSource(3, "https://guide.example.org/b.xml"),
    )

    private fun graph() = FakeGraph(settings = Deterministic, historyIds = listOf(1, 2), playlistSources = sources, epgSources = guides)

    private fun openLists() {
        openTab("More")
        clickRow("Advanced")
        clickRow("Extra channel lists")
    }

    private fun openForm(kind: String) {
        openLists()
        clickRow("Add channel list or account")
        click(kind)
    }

    private fun type(label: String, text: String) {
        compose.onNode(hasText(label) and hasSetTextAction()).performScrollTo().performTextInput(text)
        settle()
    }

    private fun fillXtream() {
        type("Server address", "tv.example.net:8080")
        type("User name", "viewer7")
        type("Password", "secret")
    }

    private fun field(label: String): String =
        compose.onNode(hasText(label) and hasSetTextAction()).fetchSemanticsNode().config.getOrNull(SemanticsProperties.EditableText)?.text.orEmpty()

    /** No text or spoken text on any screen may contain a password that is part of an address. */
    private fun assertNoPasswordShown() {
        val leak = SemanticsMatcher("shows a password") { node ->
            val texts = node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
            texts.any { "hunter2" in it }
        }
        compose.onAllNodes(leak, useUnmergedTree = true).assertCountEquals(0)
    }

    @Test
    fun lists_phone() {
        launch(graph())
        openLists()
        assertNoPasswordShown()
        capture("account_lists_phone")
    }

    @Test
    fun lists_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openLists()
        capture("account_lists_phone_font20")
    }

    @Test
    fun guideSources_nameTheServerOnly() {
        launch(graph())
        openTab("More")
        clickRow("Advanced")
        clickRow("Guide sources")
        assertNoPasswordShown()
        for (title in listOf("tv.example.net:8080", "guide.example.org (1)", "guide.example.org (2)")) compose.onNode(hasText(title)).assertExists()
        capture("guide_sources_phone")
    }

    @Test
    fun deletingAnAccount_asksFirst() {
        launch(graph())
        openLists()
        clickDescribed("Delete: Living room")
        captureScreen("account_delete_phone")
        compose.onNode(hasText("Delete this account from TellyBari?", substring = true)).assertExists()
    }

    @Test
    fun kinds_phone() {
        launch(graph())
        openLists()
        clickRow("Add channel list or account")
        captureScreen("add_source_kinds_phone")
    }

    @Test
    fun kinds_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openLists()
        clickRow("Add channel list or account")
        captureScreen("add_source_kinds_phone_font20")
    }

    @Test
    fun thePlaylistLinkFormIsStillThere() {
        launch(graph())
        // By its explanation: a list behind the sheet says "Playlist link (M3U)", too.
        openForm("You have one web address for the whole channel list.")
        compose.onNode(hasText("Web address (http or https)") and hasSetTextAction()).assertExists()
        compose.onNode(hasText("Name (optional)") and hasSetTextAction()).assertExists()
    }

    @Test
    fun aRefusedLogin_keepsWhatWasTyped() {
        val graph = graph()
        graph.onAddAccount = { AddSourceResult.Failed(AddSourceError.LOGIN_REJECTED) }
        launch(graph)
        openForm("Xtream account")
        fillXtream()
        clickRow("Add")
        compose.onNode(hasText("The server refused this login", substring = true), useUnmergedTree = true).assertIsDisplayed()
        assertEquals("tv.example.net:8080", field("Server address"))
        assertEquals("viewer7", field("User name"))
        assertEquals("secret".length, field("Password").length)
        capture("add_account_refused_phone")
    }

    /** The fields to correct are behind a switch the viewer left off: it is turned on. */
    @Test
    fun aPortalThatNeedsALogin_opensItsFields_andSaysSo() {
        val graph = graph()
        graph.onAddAccount = { AddSourceResult.Failed(AddSourceError.MISSING_LOGIN) }
        launch(graph)
        openForm("Stalker portal")
        type("Portal address", "portal.example.org")
        type("MAC address", "001A79000001")
        clickRow("Add")
        compose.onNode(hasText("This portal also needs a user name and a password", substring = true), useUnmergedTree = true).assertIsDisplayed()
        compose.onNode(hasText("Password") and hasSetTextAction()).assertExists()
        assertEquals("001A79000001", field("MAC address"))
    }

    @Test
    fun aRefusedLogin_phone_font20() {
        val graph = graph()
        graph.onAddAccount = { AddSourceResult.Failed(AddSourceError.LOGIN_REJECTED) }
        launch(graph, fontScale = 2.0f)
        openForm("Xtream account")
        fillXtream()
        clickRow("Add")
        compose.onNode(hasText("The server refused this login", substring = true), useUnmergedTree = true).assertIsDisplayed()
        capture("add_account_refused_phone_font20")
    }

    @Test
    fun stalker_phone_font20() {
        launch(graph(), fontScale = 2.0f)
        openForm("Stalker portal")
        capture("add_account_stalker_phone_font20")
    }

    @Test
    fun stalker_withALogin_phone() {
        val graph = graph()
        var sent: SourceAccount? = null
        graph.onAddAccount = {
            sent = it
            AddSourceResult.Failed(AddSourceError.SERVER_UNREACHABLE)
        }
        launch(graph)
        openForm("Stalker portal")
        compose.onAllNodes(hasText("User name")).assertCountEquals(0)
        type("Portal address", "portal.example.org/c")
        type("MAC address", "001A79000001")
        clickRow("My portal also asks for a user name and password")
        type("User name", "viewer7")
        type("Password", "secret")
        clickRow("Add")
        val portal = sent as SourceAccount.Stalker
        assertEquals(listOf("001A79000001", "viewer7", "secret"), listOf(portal.macAddress, portal.username, portal.password))
        compose.onNode(hasText("The server does not answer", substring = true), useUnmergedTree = true).assertIsDisplayed()
        capture("add_account_stalker_phone")
    }

    @Test
    fun checking_canBeCancelled_andBackLeavesTheFormOnlyWhenNothingIsRunning() {
        val graph = graph()
        val server = CompletableDeferred<AddSourceResult>()
        graph.onAddAccount = { server.await() }
        launch(graph)
        openForm("Xtream account")
        fillXtream()
        clickRow("Add")
        compose.onNode(hasContentDescription("Checking…"), useUnmergedTree = true).assertIsDisplayed()
        compose.onAllNodes(hasText("Add")).assertCountEquals(0)
        capture("add_account_checking_phone")

        clickRow("Cancel")
        compose.onNode(hasText("Add")).assertExists()
        assertEquals("viewer7", field("User name"))

        clickRow("Add")
        Espresso.pressBack()
        settle()
        compose.onNode(hasText("Add")).assertExists()
        assertEquals("viewer7", field("User name"))
        Espresso.pressBack()
        settle()
        compose.onNode(hasText("Extra channel lists")).assertExists()
    }

    @Test
    fun anAddedAccount_returnsToTheList() {
        val graph = graph()
        graph.onAddAccount = { AddSourceResult.Added(sources[1]) }
        launch(graph)
        openForm("Xtream account")
        fillXtream()
        clickRow("Add")
        compose.onNode(hasText("Extra channel lists")).assertExists()
        compose.onNode(hasText("Account added. Its channels are being loaded now.")).assertExists()
        // The next account starts with an empty form.
        clickRow("Add channel list or account")
        click("Xtream account")
        assertEquals("", field("Server address"))
        assertEquals("", field("Password"))
    }

    /** Android closed the app in the background: everything but the password is still there. */
    @Test
    fun aRestoredForm_hasEverythingButThePassword() {
        TestApp.current = graph()
        val restoration = StateRestorationTester(compose)
        restoration.setContent {
            CompositionLocalProvider(LocalVideoEnabled provides false) {
                TellyBariTheme(settings = Deterministic, isTv = false) { MobileApp() }
            }
        }
        settle()
        openForm("Xtream account")
        fillXtream()
        restoration.emulateSavedInstanceStateRestore()
        settle()
        assertEquals("tv.example.net:8080", field("Server address"))
        assertEquals("viewer7", field("User name"))
        assertEquals("", field("Password"))
    }
}
