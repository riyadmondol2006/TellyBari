package com.riyadm.tellybari.core.ui.settings

import androidx.compose.runtime.saveable.SaverScope
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AddSourceResult
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.ui.R
import com.riyadm.tellybari.core.ui.fakes.FakeBackup
import com.riyadm.tellybari.core.ui.fakes.FakeChannels
import com.riyadm.tellybari.core.ui.fakes.FakeEpg
import com.riyadm.tellybari.core.ui.fakes.FakeFavorites
import com.riyadm.tellybari.core.ui.fakes.FakePlaylists
import com.riyadm.tellybari.core.ui.fakes.FakeSettings
import com.riyadm.tellybari.core.ui.fakes.FakeStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** Adding an account: one check at a time, stopping it safely, and what the form is told. */
class AddAccountTest {
    private val dispatcher = StandardTestDispatcher()
    private val store = FakeStore()
    private val playlists = FakePlaylists(store)
    private val account = SourceAccount.Xtream("", "tv.example.net", "viewer7", "secret")
    private val added = AddSourceResult.Added(PlaylistSource(2, "tv.example.net", "http://tv.example.net"))

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    private fun vm() = SettingsViewModel(
        FakeSettings(), FakeChannels(store), playlists, FakeEpg(), FakeFavorites(store), FakeBackup(),
    )

    @Test
    fun checking_thenAdded_andASecondPressDoesNothing() = runTest(dispatcher) {
        val answer = CompletableDeferred<AddSourceResult>()
        playlists.onAddAccount = { answer.await() }
        val vm = vm()
        assertEquals(AddAccountState.Editing, vm.addAccountState.value)
        vm.addAccount(account)
        // Before the server is even asked, so that a quick second press cannot start another check.
        assertEquals(AddAccountState.Checking, vm.addAccountState.value)
        vm.addAccount(account)
        runCurrent()
        vm.addAccount(account)
        runCurrent()
        assertEquals(1, playlists.accounts.size)
        answer.complete(added)
        runCurrent()
        assertEquals(AddAccountState.Added, vm.addAccountState.value)
    }

    @Test
    fun everyErrorReachesTheForm_andAddCanBePressedAgain() = runTest(dispatcher) {
        val vm = vm()
        for (error in AddSourceError.entries) {
            playlists.onAddAccount = { AddSourceResult.Failed(error) }
            vm.addAccount(account)
            runCurrent()
            assertEquals(AddAccountState.Failed(error), vm.addAccountState.value)
        }
        assertEquals(AddSourceError.entries.size, playlists.accounts.size)
    }

    @Test
    fun stoppingTheCheck_leavesTheForm_andALateAnswerChangesNothing() = runTest(dispatcher) {
        val late = CompletableDeferred<AddSourceResult>()
        // The worst case: a server call that does not notice it was cancelled.
        playlists.onAddAccount = { withContext(NonCancellable) { late.await() } }
        val vm = vm()
        vm.addAccount(account)
        runCurrent()
        vm.resetAddAccount()
        assertEquals(AddAccountState.Editing, vm.addAccountState.value)

        // A newer check is running when the old answer arrives.
        val second = CompletableDeferred<AddSourceResult>()
        playlists.onAddAccount = { second.await() }
        vm.addAccount(account)
        runCurrent()
        late.complete(added)
        runCurrent()
        assertEquals(AddAccountState.Checking, vm.addAccountState.value)
        second.complete(AddSourceResult.Failed(AddSourceError.LOGIN_REJECTED))
        runCurrent()
        assertEquals(AddAccountState.Failed(AddSourceError.LOGIN_REJECTED), vm.addAccountState.value)
    }

    @Test
    fun aPlaylistWithoutAName_isNotNamedAfterItsLink() = runTest(dispatcher) {
        vm().addPlaylist(" ", "http://tv.example.net/get.php?username=u&password=p") {}
        runCurrent()
        assertEquals(listOf(""), playlists.addedNames)
    }

    @Test
    fun fieldsBecomeAnAccount() {
        val form = AccountFormState().apply {
            address = " tv.example.net:8080 "
            username = " viewer7 "
            password = " p w "
            macAddress = " 00-1a-79-00-00-01 "
        }
        val xtream = form.toAccount(SourceType.XTREAM) as SourceAccount.Xtream
        assertEquals(listOf("", "tv.example.net:8080", "viewer7", " p w "), listOf(xtream.name, xtream.address, xtream.username, xtream.password))
        // A login the viewer did not say the portal needs is not sent to it.
        val portal = form.toAccount(SourceType.STALKER) as SourceAccount.Stalker
        assertEquals(listOf("00-1a-79-00-00-01", null, null), listOf(portal.macAddress, portal.username, portal.password))
        form.portalLogin = true
        val withLogin = form.toAccount(SourceType.STALKER) as SourceAccount.Stalker
        assertEquals(listOf("viewer7", " p w "), listOf(withLogin.username, withLogin.password))
        assertEquals(null, form.toAccount(SourceType.M3U))
    }

    @Test
    fun aMissingPasswordLeadsToThePassword_notToTheUserName() {
        val form = AccountFormState()
        assertEquals(AccountField.USERNAME, form.fieldOf(AddSourceError.MISSING_LOGIN, SourceType.XTREAM))
        form.username = "viewer7"
        assertEquals(AccountField.PASSWORD, form.fieldOf(AddSourceError.MISSING_LOGIN, SourceType.XTREAM))
    }

    @Test
    fun aPortalThatNeedsALogin_showsTheFieldsForIt() {
        val form = AccountFormState()
        form.openFieldsFor(AddSourceError.SERVER_UNREACHABLE, SourceType.STALKER)
        form.openFieldsFor(AddSourceError.MISSING_LOGIN, SourceType.XTREAM)
        assertEquals(false, form.portalLogin)
        form.openFieldsFor(AddSourceError.MISSING_LOGIN, SourceType.STALKER)
        assertEquals(true, form.portalLogin)
        assertEquals(R.string.add_account_error_portal_needs_login, form.messageOf(AddSourceError.MISSING_LOGIN, SourceType.STALKER))
        form.username = "viewer7"
        assertEquals(R.string.add_account_error_missing_login, form.messageOf(AddSourceError.MISSING_LOGIN, SourceType.STALKER))
    }

    @Test
    fun aLoginInAPastedLinkIsNotSaved() {
        val scope = SaverScope { true }
        for (link in listOf("http://tv.example/get.php?username=u&password=hunter2", "http://u:hunter2@tv.example", "http://tv.example/live/u/hunter2/1.ts")) {
            val form = AccountFormState().apply { address = link; password = "hunter2"; username = "u" }
            assertEquals(false, "hunter2" in with(AccountFormState.Saver) { scope.save(form) }.toString())
        }
        val plain = AccountFormState().apply { address = "tv.example:8080" }
        assertEquals(true, "tv.example:8080" in with(AccountFormState.Saver) { scope.save(plain) }.toString())
        plain.address = "http://portal.example/stalker_portal/c/"
        assertEquals(true, "stalker_portal" in with(AccountFormState.Saver) { scope.save(plain) }.toString())
    }

    @Test
    fun everyErrorHasItsOwnSentence() {
        for (type in listOf(SourceType.XTREAM, SourceType.STALKER)) {
            val sentences = AddSourceError.entries.map { AccountFormState().messageOf(it, type) }
            assertEquals(sentences.size, sentences.toSet().size)
        }
    }
}
