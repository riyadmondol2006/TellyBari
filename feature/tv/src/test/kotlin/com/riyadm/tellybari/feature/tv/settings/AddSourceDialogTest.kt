package com.riyadm.tellybari.feature.tv.settings

import android.view.KeyEvent
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AddSourceResult
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.BackupRepository
import com.riyadm.tellybari.core.model.ChannelRepository
import com.riyadm.tellybari.core.model.EpgRepository
import com.riyadm.tellybari.core.model.FavoritesRepository
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.PlaylistRepository
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SettingsRepository
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.TextSize
import com.riyadm.tellybari.core.ui.settings.SettingsViewModel
import com.riyadm.tellybari.feature.tv.components.TvKeyboard
import com.riyadm.tellybari.feature.tv.components.TvToastState
import java.lang.reflect.Proxy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Adding an account with a remote only: every field is reached with Down, errors lead to the field, Back never loses text. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h540dp-television-xhdpi")
class AddSourceDialogTest {
    @get:Rule
    val compose = createComposeRule()

    private class FakePlaylists : PlaylistRepository by stub() {
        val accounts = mutableListOf<SourceAccount>()
        var answer: suspend () -> AddSourceResult = { AddSourceResult.Failed(AddSourceError.SERVER_UNREACHABLE) }

        override suspend fun addAccount(account: SourceAccount): AddSourceResult {
            accounts += account
            return answer()
        }
    }

    private val playlists = FakePlaylists()
    private val toast = TvToastState()
    private var closed = false
    private var back: OnBackPressedDispatcher? = null

    private fun open(settings: AppSettings = AppSettings(motion = MotionPreference.REDUCED)) {
        val vm = SettingsViewModel(
            stub<SettingsRepository>(), stub<ChannelRepository>(), playlists, stub<EpgRepository>(), stub<FavoritesRepository>(),
            stub<BackupRepository>(),
        )
        compose.setContent {
            back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TellyBariTheme(settings, isTv = true) { AddSourceDialog(vm, toast, onDismiss = { closed = true }) }
        }
        compose.waitForIdle()
    }

    private fun press(key: Key) {
        compose.onNode(isFocused()).performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun down(times: Int = 1) = repeat(times) { press(Key.DirectionDown) }

    private fun up() = press(Key.DirectionUp)

    private fun ok() = press(Key.DirectionCenter)

    private fun pressBack() {
        compose.runOnUiThread { back!!.onBackPressed() }
        compose.waitForIdle()
    }

    private fun focused(label: String) = compose.onNode((hasText(label) or hasContentDescription("$label:", substring = true)) and isFocused())

    private fun assertFocused(label: String) {
        focused(label).assertExists("\"$label\" is not focused")
    }

    /** OK on the focused field, type, and the keyboard's Next key. */
    private fun type(text: String) {
        ok()
        compose.onNode(hasSetTextAction()).performTextInput(text)
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).performImeAction()
        compose.waitForIdle()
    }

    private fun openXtream() {
        open()
        down()
        ok()
        assertFocused("Server address")
    }

    private fun fillXtream() {
        type("tv.example.net:8080")
        assertFocused("User name")
        type("viewer7")
        assertFocused("Password")
        type("secret")
        assertFocused("Name (optional)")
    }

    @Test
    fun kinds_openOnThePlaylistLink_andBackReturnsToTheKindChosen() {
        open()
        assertFocused("Playlist link (M3U)")
        down()
        assertFocused("Xtream account")
        down()
        assertFocused("Stalker portal")
        ok()
        assertFocused("Portal address")
        pressBack()
        assertFocused("Stalker portal")
        assertFalse(closed)
        pressBack()
        assertTrue(closed)
    }

    @Test
    fun thePlaylistLinkFormIsTheOneItAlwaysWas() {
        open()
        ok()
        assertFocused("Name (optional)")
        down()
        assertFocused("Web address (http or https)")
        down()
        assertFocused("Save")
        pressBack()
        assertFocused("Playlist link (M3U)")
    }

    @Test
    fun xtream_everyFieldIsReachedWithDown_andUpGoesBack() {
        openXtream()
        val order = listOf("Server address", "User name", "Password", "Show password", "Name (optional)", "Add")
        for (label in order.drop(1)) {
            down()
            assertFocused(label)
        }
        press(Key.DirectionRight)
        assertFocused("Cancel")
        press(Key.DirectionLeft)
        assertFocused("Add")
        for (label in order.reversed().drop(1)) {
            up()
            assertFocused(label)
        }
    }

    @Test
    fun stalker_theLoginFieldsAppearOnRequest() {
        open()
        down(2)
        ok()
        down()
        assertFocused("MAC address")
        down()
        assertFocused("My portal also asks for a user name and password")
        down()
        assertFocused("Name (optional)")
        up()
        ok()
        assertFocused("My portal also asks for a user name and password")
        for (label in listOf("User name", "Password", "Show password", "Name (optional)", "Add")) {
            down()
            assertFocused(label)
        }
    }

    @Test
    fun thePasswordIsHiddenUntilAskedFor_andNeverSpoken() {
        openXtream()
        down(2)
        type("secret")
        compose.onNode(hasContentDescription("Password: Typed, not shown")).assertExists()
        assertEquals(0, compose.onAllNodes(hasText("secret", substring = true), useUnmergedTree = true).fetchSemanticsNodes().size)
        up()
        ok()
        assertFocused("Show password")
        compose.onNode(hasText("secret"), useUnmergedTree = true).assertExists()
    }

    @Test
    fun aRefusedLogin_leadsToThePassword_andNothingTypedIsLost() {
        openXtream()
        fillXtream()
        playlists.answer = { AddSourceResult.Failed(AddSourceError.LOGIN_REJECTED) }
        down()
        ok()
        assertFocused("Password")
        compose.onNode(hasText("The server refused this login", substring = true)).assertIsDisplayed()
        compose.onNode(hasContentDescription("Server address: tv.example.net:8080")).assertExists()
        compose.onNode(hasContentDescription("User name: viewer7")).assertExists()

        // The same mistake again leads back to it again.
        down(3)
        ok()
        assertFocused("Password")
        assertEquals(2, playlists.accounts.size)

        // Typing makes the old error go away.
        type("x")
        assertEquals(0, compose.onAllNodes(hasText("The server refused this login", substring = true)).fetchSemanticsNodes().size)
        down()
        ok()
        assertEquals("secretx", (playlists.accounts.last() as SourceAccount.Xtream).password)
    }

    @Test
    fun anUnreachableServer_leavesTheFocusOnAdd_withTheReasonAboveIt() {
        openXtream()
        fillXtream()
        down()
        ok()
        assertFocused("Add")
        compose.onNode(hasText("The server does not answer", substring = true)).assertIsDisplayed()
    }

    @Test
    fun whileChecking_onlyCancelIsThere_andItOrBackReturnsToTheForm() {
        openXtream()
        fillXtream()
        val server = CompletableDeferred<AddSourceResult>()
        playlists.answer = { server.await() }
        down()
        ok()
        compose.onNode(hasContentDescription("Checking…")).assertExists()
        assertFocused("Cancel")
        down()
        up()
        assertFocused("Cancel")
        ok()
        // Back where the viewer was, not at the top of the form.
        assertFocused("Add")
        compose.onNode(hasContentDescription("Server address: tv.example.net:8080")).assertExists()

        ok()
        assertFocused("Cancel")
        pressBack()
        assertFocused("Add")
        assertFalse(closed)
        assertEquals(2, playlists.accounts.size)
    }

    /** The fields to correct are behind a switch the viewer left off: it is turned on, or there would be no way to go on. */
    @Test
    fun aPortalThatNeedsALogin_opensItsFields_andSaysSo() {
        open()
        down(2)
        ok()
        type("portal.example.org")
        type("001A79000001")
        assertFocused("Name (optional)")
        playlists.answer = { AddSourceResult.Failed(AddSourceError.MISSING_LOGIN) }
        down()
        ok()
        assertFocused("User name")
        compose.onNode(hasText("This portal also needs a user name and a password", substring = true)).assertIsDisplayed()
        down()
        assertFocused("Password")
    }

    @Test
    fun aSecondOkRightAfterAdd_doesNotCancel() {
        val opened = 10_000L
        assertTrue(CheckingKeyGuard.ignores(KeyEvent.KEYCODE_DPAD_CENTER, opened + 200, opened))
        assertTrue(CheckingKeyGuard.ignores(KeyEvent.KEYCODE_ENTER, opened + 699, opened))
        assertFalse(CheckingKeyGuard.ignores(KeyEvent.KEYCODE_DPAD_CENTER, opened + 700, opened))
        assertFalse("Back always works", CheckingKeyGuard.ignores(KeyEvent.KEYCODE_BACK, opened + 200, opened))
    }

    @Test
    fun aFloatingKeyboard_stillGetsItsRoom() {
        assertEquals(0, TvKeyboard.heightPx(visible = false, insetPx = 0, windowPx = 1080))
        assertEquals("says 0 although it is on screen", 496, TvKeyboard.heightPx(visible = true, insetPx = 0, windowPx = 1080))
        assertEquals("taller than usual", 700, TvKeyboard.heightPx(visible = true, insetPx = 700, windowPx = 1080))
    }

    @Test
    fun anAddedAccount_closesTheDialog_andSaysSo() {
        openXtream()
        fillXtream()
        playlists.answer = { AddSourceResult.Added(PlaylistSource(2, "tv.example.net", "http://tv.example.net:8080")) }
        down()
        ok()
        assertTrue(closed)
        assertEquals("Account added. Its channels are being loaded now.", toast.text)
    }

    /** At the largest text the form is taller than the screen: the focused field and its error are always in view. */
    @Test
    fun largestText_focusedFieldAndErrorAreInView() {
        open(AppSettings(motion = MotionPreference.REDUCED, textSize = TextSize.EXTRA_LARGE, simpleMode = true))
        down()
        ok()
        for (label in listOf("User name", "Password", "Show password", "Name (optional)", "Add")) {
            down()
            focused(label).assertIsDisplayed()
        }
        playlists.answer = { AddSourceResult.Failed(AddSourceError.INVALID_ADDRESS) }
        ok()
        assertFocused("Server address")
        compose.onNode(hasText("This address cannot be right", substring = true)).assertIsDisplayed()
    }

    private companion object {
        /** A repository without content: flows are empty, everything else does nothing. */
        inline fun <reified T : Any> stub(): T = Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            when {
                method.name == "getSettings" -> MutableStateFlow(AppSettings())
                method.name == "getRefreshState" -> MutableStateFlow<RefreshState>(RefreshState.Idle)
                Flow::class.java.isAssignableFrom(method.returnType) -> flowOf(emptyList<Any>())
                else -> Unit
            }
        } as T
    }
}
