package com.riyadm.tellybari.core.data

import com.riyadm.tellybari.core.data.account.AccountChannels
import com.riyadm.tellybari.core.data.account.AccountLogin
import com.riyadm.tellybari.core.data.account.AccountSourceClient
import com.riyadm.tellybari.core.data.account.LoginResult
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AddSourceResult
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.model.StreamResolveException
import com.riyadm.tellybari.core.model.StreamSource
import com.riyadm.tellybari.core.parsing.M3uEntry
import com.riyadm.tellybari.core.parsing.PlaylistAssembler
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The part every account type shares: adding, importing, failing, removing and resolving. */
@RunWith(RobolectricTestRunner::class)
class AccountSourceTest {
    private class FakeClient : AccountSourceClient {
        override val type = SourceType.STALKER
        var loginError: AddSourceError? = null
        var channels = listOf("One", "Two")
        var failure: AccountChannels.Failed? = null
        var loads = 0
        var beforeAnswer: suspend () -> Unit = {}

        override fun normalize(account: SourceAccount): LoginResult {
            account as SourceAccount.Stalker
            return LoginResult.Valid(AccountLogin(type, account.address, macAddress = account.macAddress, password = "hunter2"))
        }

        override suspend fun checkLogin(login: AccountLogin): AddSourceError? = loginError

        override suspend fun loadChannels(login: AccountLogin, sourceId: Long, onProgress: (Float) -> Unit): AccountChannels {
            loads++
            beforeAnswer()
            failure?.let { return it }
            val assembler = PlaylistAssembler()
            channels.forEachIndexed { i, name -> assembler.add(M3uEntry(i, "stalker://$sourceId/$name", name, emptyMap())) }
            // Like the real clients: without a hash an account counts as not completely loaded, and is loaded once more.
            return AccountChannels.Loaded(assembler.build(), contentSha256 = channels.toString())
        }

        override fun needsResolving(stream: StreamSource) = stream.url.startsWith("stalker:")

        override suspend fun resolve(login: AccountLogin, stream: StreamSource) =
            stream.copy(url = login.address + "/play/" + stream.url.substringAfterLast('/'))
    }

    private val client = FakeClient()
    private val env = TestEnv(accountClients = { listOf(client) })
    private val account = SourceAccount.Stalker("", "http://portal.example/c", "00:1A:79:00:00:01")

    @After
    fun tearDown() = env.close()

    private suspend fun disableBuiltIn() = env.playlists.setSourceEnabled(PlaylistSource.DEFAULT_ID, false)

    private suspend fun source() = env.playlists.observeSources().first().single { !it.isBuiltIn }

    private suspend fun add(): PlaylistSource {
        disableBuiltIn()
        val added = env.playlists.addAccount(account) as AddSourceResult.Added
        awaitCondition { source().lastAttemptAt != null }
        // That refresh may still be finishing, and the next one would only join it: wait for its end.
        env.playlists.refresh()
        return added.source
    }

    @Test
    fun `an account is added, imported and shown without its password`() = runBlocking<Unit> {
        val added = add()
        assertEquals("portal.example", added.name)
        assertEquals(SourceType.STALKER, added.type)
        assertEquals("00:1A:79:00:00:01", added.accountLabel)
        assertFalse(added.toString().contains("hunter2"))
        assertFalse(env.db.sourceDao().playlists().toString().contains("hunter2"))
        assertEquals(2, source().channelCount)
        assertEquals(2, env.channels.count())
    }

    @Test
    fun `a refused login saves nothing`() = runBlocking<Unit> {
        client.loginError = AddSourceError.LOGIN_REJECTED
        assertEquals(AddSourceResult.Failed(AddSourceError.LOGIN_REJECTED), env.playlists.addAccount(account))
        assertTrue(env.playlists.observeSources().first().all { it.isBuiltIn })
    }

    @Test
    fun `the same account cannot be added twice, another one on the same portal can`() = runBlocking<Unit> {
        add()
        assertEquals(AddSourceResult.Failed(AddSourceError.ALREADY_ADDED), env.playlists.addAccount(account))
        val other = SourceAccount.Stalker("Other", account.address, "00:1A:79:00:00:02")
        assertTrue(env.playlists.addAccount(other) is AddSourceResult.Added)
    }

    @Test
    fun `a failed refresh keeps the channels and says why`() = runBlocking<Unit> {
        add()
        client.failure = AccountChannels.Failed(RefreshFailure.ACCOUNT_EXPIRED)
        env.playlists.refresh(force = true)
        assertEquals(RefreshFailure.ACCOUNT_EXPIRED, source().lastError)
        assertEquals(2, env.channels.count())
        client.failure = null
        env.playlists.refresh(force = true)
        assertNull(source().lastError)
    }

    @Test
    fun `an empty channel list never replaces a good one`() = runBlocking<Unit> {
        add()
        client.channels = emptyList()
        env.playlists.refresh(force = true)
        assertEquals(RefreshFailure.INVALID_CONTENT, source().lastError)
        assertEquals(2, env.channels.count())
    }

    @Test
    fun `an account added during a running refresh is still imported`() = runBlocking<Unit> {
        disableBuiltIn()
        val gate = CompletableDeferred<Unit>()
        // A first account whose import is slow keeps the refresh running.
        val slow = object : AccountSourceClient by client {
            override suspend fun loadChannels(login: AccountLogin, sourceId: Long, onProgress: (Float) -> Unit): AccountChannels {
                gate.await()
                return client.loadChannels(login, sourceId, onProgress)
            }
        }
        TestEnv(accountClients = { listOf(slow) }).use { e ->
            e.playlists.setSourceEnabled(PlaylistSource.DEFAULT_ID, false)
            e.playlists.addAccount(account)
            e.playlists.addAccount(SourceAccount.Stalker("Second", account.address, "00:1A:79:00:00:02"))
            gate.complete(Unit)
            awaitCondition {
                e.playlists.observeSources().first().filter { !it.isBuiltIn }.let { s -> s.size == 2 && s.all { it.channelCount == 2 } }
            }
        }
    }

    @Test
    fun `an account switched off or removed during a refresh does not come back`() = runBlocking<Unit> {
        val added = add()
        client.channels = listOf("One", "Two", "Three")
        client.beforeAnswer = { env.playlists.setSourceEnabled(added.id, false) }
        env.playlists.refresh(force = true)
        client.beforeAnswer = {}
        assertFalse("still off", source().enabled)
        assertEquals(0, env.db.channelDao().countInPlaylist())

        env.playlists.setSourceEnabled(added.id, true)
        awaitCondition { env.db.channelDao().countInPlaylist() == 3 }
        client.beforeAnswer = { env.playlists.removeSource(added.id) }
        // More than once: the refresh of switching it on may still be finishing, and a call then only waits for that one.
        awaitCondition {
            env.playlists.refresh(force = true)
            env.playlists.observeSources().first().all { it.isBuiltIn }
        }
        assertEquals(0, env.db.channelDao().countInPlaylist())
        assertEquals(0, env.db.streamDao().allEntities().size)
    }

    @Test
    fun `a favorite of an account that is switched off is not played`() = runBlocking<Unit> {
        val added = add()
        val channel = env.channels.getChannelByKey(env.db.channelDao().keyOf(1)!!)!!
        val stream = env.channels.getStreams(channel.id).single()
        assertTrue(stream.fromAccount)
        env.playlists.setSourceEnabled(added.id, false)
        assertEquals(emptyList<StreamSource>(), env.channels.getStreams(channel.id))
        try {
            env.streamResolver.resolve(stream)
            fail("the retry of a channel that was on must not ask the portal either")
        } catch (e: StreamResolveException) {
            assertEquals(FailureKind.NOT_FOUND, e.kind)
        }
    }

    @Test
    fun `a retry does not reach a stream that a refresh has moved or removed`() = runBlocking<Unit> {
        add()
        val channel = env.channels.getChannelByKey("name:one|")!!
        val chosen = env.channels.getStreams(channel.id).single()
        assertTrue(env.streamResolver.resolve(chosen).url.endsWith("/play/One"))
        client.channels = listOf("Two", "Three")
        env.playlists.refresh(force = true)
        assertEquals(FailureKind.NOT_FOUND, (runCatching { env.streamResolver.resolve(chosen) }.exceptionOrNull() as StreamResolveException).kind)
        assertEquals("nor is it a stream of its favorite", emptyList<StreamSource>(), env.channels.getStreams(channel.id))
    }

    @Test
    fun `an account switched on while a refresh passes over it is still loaded`() = runBlocking<Unit> {
        val added = add()
        val other = env.playlists.addAccount(SourceAccount.Stalker("Other", account.address, "00:1A:79:00:00:02")) as AddSourceResult.Added
        awaitCondition { env.db.sourceDao().playlist(other.source.id)?.lastAttemptAt != null }
        env.playlists.setSourceEnabled(added.id, false)
        val passedOver = CompletableDeferred<Unit>()
        val goOn = CompletableDeferred<Unit>()
        client.beforeAnswer = {
            passedOver.complete(Unit)
            goOn.await()
        }
        val running = env.scope.launch { env.playlists.refresh(force = true) }
        passedOver.await()
        env.playlists.setSourceEnabled(added.id, true)
        kotlinx.coroutines.delay(200)
        goOn.complete(Unit)
        running.join()
        awaitCondition { env.db.sourceDao().playlist(added.id)?.contentSha256 != null || env.db.streamDao().allEntities().any { it.sourceId == added.id && it.inPlaylist } }
    }

    @Test
    fun `the login of an account typed with https is marked for encrypted requests only`() = runBlocking<Unit> {
        add()
        assertEquals(null, env.channels.getStreams(1).single().encryptedOnly)
        env.playlists.addAccount(SourceAccount.Stalker("Safe", "https://portal.example/c", "00:1A:79:00:00:03"))
        awaitCondition { env.channels.getStreams(1).any { it.encryptedOnly != null } }
        val safe = env.channels.getStreams(1).first { it.encryptedOnly != null }
        assertEquals(setOf("00:1A:79:00:00:03", "hunter2"), safe.encryptedOnly!!.parts)
        assertFalse(safe.toString(), "hunter2" in safe.toString() || "00:03" in safe.toString())
    }

    @Test
    fun `streams are resolved with their own account and fail cleanly once it is gone`() = runBlocking<Unit> {
        val added = add()
        val channel = env.channels.getChannelByKey(env.db.channelDao().keyOf(1)!!)!!
        val stream = env.channels.getStreams(channel.id).single()
        assertEquals(added.id, stream.sourceId)
        assertTrue(env.streamResolver.needsResolving(stream))
        val playable = env.streamResolver.resolve(stream)
        assertEquals(stream.id, playable.id)
        assertTrue(playable.url.startsWith("http://portal.example/c/play/"))
        // Also a playable one is looked at again before a retry: the account may be switched off by then.
        assertTrue(env.streamResolver.needsResolving(playable))

        env.playlists.removeSource(added.id)
        try {
            env.streamResolver.resolve(stream)
            fail("expected a StreamResolveException")
        } catch (e: StreamResolveException) {
            assertEquals(FailureKind.NOT_FOUND, e.kind)
        }
    }
}
