package com.riyadm.tellybari.core.data.account.stalker

import com.riyadm.tellybari.core.data.TestEnv
import com.riyadm.tellybari.core.data.account.AccountChannels
import com.riyadm.tellybari.core.data.account.AccountLogin
import com.riyadm.tellybari.core.data.account.LoginResult
import com.riyadm.tellybari.core.data.account.stalker.FakePortal.Companion.channel
import com.riyadm.tellybari.core.data.account.stalker.FakePortal.Companion.js
import com.riyadm.tellybari.core.data.awaitCondition
import com.riyadm.tellybari.core.data.net.HttpClients
import com.riyadm.tellybari.core.data.ok
import com.riyadm.tellybari.core.data.status
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AddSourceResult
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.StreamResolveException
import com.riyadm.tellybari.core.model.StreamSource
import com.riyadm.tellybari.core.parsing.ParsedChannel
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The client against [FakePortal] on a local web server. */
@RunWith(RobolectricTestRunner::class)
class StalkerClientTest {
    private val portal = FakePortal()
    private val server = MockWebServer()
    private var online = true
    private val client = StalkerClient(HttpClients.create(), Dispatchers.IO) { online }

    @Before
    fun setUp() {
        server.dispatcher = portal
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun account(address: String = "/c/", mac: String = "00-1a-79-12-34-56", user: String? = null, password: String? = null) =
        SourceAccount.Stalker("", server.url(address).toString(), mac, user, password)

    private fun login(account: SourceAccount = account()): AccountLogin = (client.normalize(account) as LoginResult.Valid).login

    private fun check(account: SourceAccount = account()): AddSourceError? = runBlocking { client.checkLogin(login(account)) }

    private fun load(): AccountChannels = runBlocking { client.loadChannels(login(), 9) {} }

    private fun channels(): Map<String, ParsedChannel> = (load() as AccountChannels.Loaded).playlist.channels.associateBy { it.name }

    private fun stream(cmd: String = "ffmpeg http://localhost/ch/1") =
        StreamSource(id = 3, channelId = 4, url = StalkerAddress.streamUrl(9, "1", cmd), sourceId = 9)

    private fun resolve(stream: StreamSource = stream()): String = runBlocking { client.resolve(login(), stream).url }

    private fun resolveFailure(stream: StreamSource = stream()): StreamResolveException = try {
        throw AssertionError("resolved to " + resolve(stream))
    } catch (e: StreamResolveException) {
        e
    }

    // --- What was typed ------------------------------------------------------------------------------------------

    @Test
    fun `what cannot work is refused without asking the portal`() {
        fun error(a: SourceAccount) = (client.normalize(a) as LoginResult.Invalid).error
        assertEquals(AddSourceError.INVALID_ADDRESS, error(SourceAccount.Stalker("", "ftp://portal.example", "001A79123456")))
        assertEquals(AddSourceError.INVALID_MAC, error(account(mac = "00:1A:79")))
        assertEquals(AddSourceError.MISSING_LOGIN, error(account(user = "anna")))
        assertEquals(AddSourceError.MISSING_LOGIN, error(account(password = "secret")))
        val login = login(account(user = "", password = " "))
        assertNull(login.username)
        assertNull(login.password)
        assertEquals("STALKER:00:1A:79:12:34:56", login.key)
        assertEquals(0, server.requestCount)
    }

    // --- Signing in ----------------------------------------------------------------------------------------------

    @Test
    fun `the API is found at every usual place and then remembered`() {
        for (path in listOf("/portal.php", "/server/load.php", "/stalker_portal/server/load.php", "/c/portal.php")) {
            portal.path = path
            val fresh = StalkerClient(HttpClients.create(), Dispatchers.IO)
            runBlocking {
                assertNull(path, fresh.checkLogin(login()))
                portal.requests.clear()
                assertNull(path, fresh.checkLogin(login()))
            }
            assertTrue(path, portal.requests.all { it.url.encodedPath == path })
        }
    }

    @Test
    fun `requests carry the viewer's own MAC and invent no other device identity`() {
        assertNull(check())
        load()
        resolve()
        assertTrue(portal.requests.size >= 5)
        for (r in portal.requests) {
            assertTrue(r.headers["Cookie"]!!.startsWith("mac=00:1A:79:12:34:56;"))
            for (name in listOf("sn", "device_id", "device_id2", "signature", "hw_version")) assertNull(name, r.url.queryParameter(name))
        }
        assertNull(portal.requests.first().headers["Authorization"])
        assertEquals("Bearer TOKEN1", portal.requests.last().headers["Authorization"])
    }

    @Test
    fun `refused devices and accounts are told apart`() {
        val answers = mapOf(
            """{"status":1,"msg":"device conflict - mac address mismatch"}""" to AddSourceError.LOGIN_REJECTED,
            """{"status":"1","msg":"Device not found"}""" to AddSourceError.LOGIN_REJECTED,
            """{"status":1,"msg":"Your account has expired"}""" to AddSourceError.ACCOUNT_EXPIRED,
            """{"id":5,"status":1,"msg":"","block_msg":"Call the provider"}""" to AddSourceError.ACCOUNT_EXPIRED,
            """{"id":5,"status":0,"blocked":"1"}""" to AddSourceError.ACCOUNT_EXPIRED,
            "false" to AddSourceError.LOGIN_REJECTED,
            "[]" to AddSourceError.LOGIN_REJECTED,
            "{}" to AddSourceError.LOGIN_REJECTED,
            """{"id":5,"status":"0","blocked":null}""" to null,
            """{"id":5}""" to null,
        )
        for ((profile, expected) in answers) {
            portal.profile = profile
            assertEquals(profile, expected, check())
        }
    }

    @Test
    fun `an unknown MAC address is a refused login`() {
        portal.mac = "00:1A:79:00:00:00"
        assertEquals(AddSourceError.LOGIN_REJECTED, check())
        portal.refusal = status(403)
        assertEquals(AddSourceError.LOGIN_REJECTED, check())
    }

    @Test
    fun `a portal that asks for a user name and password gets them`() {
        portal.login = "anna" to "s3cret+&"
        assertEquals(AddSourceError.MISSING_LOGIN, check())
        assertEquals(AddSourceError.LOGIN_REJECTED, check(account(user = "anna", password = "wrong")))
        assertNull(check(account(user = " anna ", password = "s3cret+&")))
    }

    @Test
    fun `an ordinary web server is not a portal`() {
        portal.path = "/nowhere"
        assertEquals(AddSourceError.WRONG_SERVER_TYPE, check())
        assertTrue("bounded number of tries", server.requestCount <= 4)
        portal.path = "/portal.php"
        for (body in listOf("<html><body>Welcome</body></html>", "", "{}", "{\"error\":\"no\"}", "[1,2]", "{\"js\":")) {
            portal.before = { ok(body) }
            assertEquals(body, AddSourceError.WRONG_SERVER_TYPE, check())
        }
    }

    @Test
    fun `a server that is down or out of reach is reported as such`() {
        portal.before = { status(502) }
        assertEquals(AddSourceError.SERVER_UNREACHABLE, check())
        server.close()
        assertEquals(AddSourceError.SERVER_UNREACHABLE, check())
        online = false
        assertEquals(AddSourceError.NO_NETWORK, check())
    }

    @Test
    fun `the MAC address does not follow a redirect to another host`() {
        val other = MockWebServer().apply { start() }
        other.use {
            val elsewhere = other.url("/portal.php").newBuilder().host("127.0.0.1").build()
            portal.before = { redirect(elsewhere.toString()) }
            val typed = SourceAccount.Stalker("", "http://localhost:${server.port}/c/", "001A79123456")
            assertEquals(AddSourceError.WRONG_SERVER_TYPE, check(typed))
            assertEquals(0, other.requestCount)
        }
    }

    @Test
    fun `a redirect on the same host is followed once and remembered`() {
        portal.path = "/new/portal.php"
        server.dispatcher = object : mockwebserver3.Dispatcher() {
            override fun dispatch(request: mockwebserver3.RecordedRequest): MockResponse =
                if (request.url.encodedPath == "/portal.php") {
                    portal.requests += request
                    redirect("/new/portal.php?" + request.url.encodedQuery)
                } else {
                    portal.dispatch(request)
                }
        }
        assertNull(check())
        assertEquals(1, portal.requests.count { it.url.encodedPath == "/portal.php" })
        assertEquals(1, portal.actions("get_profile"))
    }

    private fun redirect(to: String): MockResponse = MockResponse.Builder().code(302).addHeader("Location", to).build()

    // --- Channels ------------------------------------------------------------------------------------------------

    /** Which channels are censored may only be said by their genre. */
    @Test
    fun `an error in place of the genres is no list of channels without genres`() {
        for (answer in listOf("""{"error":"busy"}""", "{}", "false", "null")) {
            portal.genres = answer
            assertTrue(answer, load() is AccountChannels.Failed)
        }
        portal.genres = "[]"
        assertTrue(load() is AccountChannels.Loaded)
    }

    @Test
    fun `a censored genre without a name still censors its channels`() {
        portal.genres = """[{"id":"9","title":"","censored":1}]"""
        portal.allChannels = { js("""{"data":[${channel(3, "Gamma", ""","tv_genre_id":"9"""")}]}""") }
        assertEquals(listOf(ChannelImport.ADULT), (load() as AccountChannels.Loaded).playlist.channels.single().categories)
    }

    @Test
    fun `the id of a censored channel stays the same and always counts as an id`() {
        portal.allChannels = { js("""{"data":[${channel(3, "Gamma", ""","censored":"1"""")}]}""") }
        fun key() = (load() as AccountChannels.Loaded).playlist.channels.single().key
        val key = key()
        assertEquals(key, key())
        assertTrue(key, key.startsWith("adult:") && key.length < 60)
    }

    @Test
    fun `channels are mapped like playlist entries`() {
        portal.allChannels = {
            js(
                """{"data":[
                ${channel(1, "Alpha HD", ""","logo":"1.png","xmltv_id":"Alpha.uk"""")},
                ${channel(2, "Beta", ""","logo":"http://logos.example/b.png","tv_genre_id":2""")},
                ${channel(3, "Gamma", ""","logo":"/img/c.png","tv_genre_id":"77","censored":"1","xmltv_id":"Alpha.uk"""")},
                {"id":4,"name":"Delta","cmd":"ffmpeg http://localhost/ch/4","logo":"javascript:alert(1)",
                    "xmltv_id":null,"tv_genre_id":null},
                {"id":5,"name":"","cmd":"ffmpeg http://localhost/ch/5"},{"id":6,"name":"No link"},"junk",null,[1]]}""",
            )
        }
        val result = load() as AccountChannels.Loaded
        val byName = result.playlist.channels.associateBy { it.name }
        assertEquals(setOf("Alpha HD", "Beta", "Gamma", "Delta"), byName.keys)
        val base = server.url("/").toString()
        val alpha = byName.getValue("Alpha HD")
        assertEquals("Alpha.uk", alpha.tvgId)
        assertEquals("${base}misc/logos/320/1.png", alpha.logoUrl)
        assertEquals(listOf("news"), alpha.categories)
        assertEquals("stalker://9/1?cmd=ffmpeg+http%3A%2F%2Flocalhost%2Fch%2F1", alpha.streams.single().url)
        assertEquals("http://logos.example/b.png", byName.getValue("Beta").logoUrl)
        assertEquals("censored genre", listOf(ChannelImport.ADULT, "night"), byName.getValue("Beta").categories)
        assertEquals("${base}img/c.png", byName.getValue("Gamma").logoUrl)
        assertEquals("censored channel without a known genre", listOf(ChannelImport.ADULT), byName.getValue("Gamma").categories)
        val gamma = byName.getValue("Gamma").key
        assertFalse("a censored channel joins no ordinary one, by guide id or by name: $gamma", "alpha" in gamma || gamma.startsWith("name:"))
        assertFalse(byName.getValue("Beta").key.startsWith("name:"))
        assertNull(byName.getValue("Delta").logoUrl)
        assertEquals(emptyList<String>(), byName.getValue("Delta").categories)
        assertEquals(emptyList<String>(), result.epgUrls)
    }

    @Test
    fun `final links are played as they are and unplayable ones are left out`() {
        fun row(id: Int, name: String, cmd: String, flags: String) = """"$id":{"id":$id,"name":"$name","cmd":"$cmd"$flags}"""
        val off = ""","use_http_tmp_link":0,"use_load_balancing":"0""""
        // A list with gaps arrives as an object.
        portal.allChannels = {
            js(
                """{"data":{${row(1, "Final", "ffrt http://cdn.example/1.m3u8", off)},${row(2, "Unmarked", "http://cdn.example/2.ts", "")},
                ${row(3, "Placeholder", "ffmpeg http://localhost/ch/3", off)},${row(4, "Multicast", "rtp udp://239.0.0.1:1234", off)},
                ${row(5, "Balanced", "ffmpeg http://cdn.example/5.ts", ""","use_load_balancing":true""")}}}""",
            )
        }
        val urls = channels().mapValues { it.value.streams.single().url }
        assertEquals("http://cdn.example/1.m3u8", urls["Final"])
        assertEquals("http://cdn.example/2.ts", urls["Unmarked"])
        assertEquals(setOf("Final", "Unmarked", "Placeholder", "Balanced"), urls.keys)
        assertTrue(StalkerAddress.isStreamUrl(urls.getValue("Placeholder")))
        assertTrue(StalkerAddress.isStreamUrl(urls.getValue("Balanced")))
        assertFalse(client.needsResolving(stream().copy(url = urls.getValue("Final"))))
        assertTrue(client.needsResolving(stream().copy(url = urls.getValue("Balanced"))))
    }

    @Test
    fun `the hash follows the channels, not what is on right now`() {
        fun hash(extra: String, name: String = "One"): String? {
            portal.allChannels = { js("""{"data":[${channel(1, name, extra)}]}""") }
            return (load() as AccountChannels.Loaded).contentSha256
        }
        val first = hash(""","cur_playing":"News at six"""")
        assertEquals(first, hash(""","cur_playing":"Weather","xyz":[{"a":{}}]"""))
        assertNotEquals(first, hash("", name = "Uno"))
        assertNotEquals(first, hash(""","logo":"1.png""""))
    }

    @Test
    fun `a portal that cannot send the full list is read page by page`() {
        portal.page = { p ->
            val ids = ((p - 1) * 3 + 1)..minOf(p * 3, 8)
            js("""{"total_items":"8","max_page_items":3,"data":[${ids.joinToString(",") { channel(it, "Channel $it") }}]}""")
        }
        val cutOff = ok("""{"js":{"data":[${channel(1, "One")},{"id":"2","na""")
        val broken = listOf(status(500), ok(""), js("""{"data":[]}"""), js("false"), cutOff)
        for (answer in broken) {
            portal.allChannels = { answer }
            portal.requests.clear()
            assertEquals(8, channels().size)
            assertEquals(3, portal.actions("get_ordered_list"))
        }
    }

    @Test
    fun `paging ends when the portal repeats itself and fails as a whole when a page is missing`() {
        portal.allChannels = { status(500) }
        portal.page = { js("""{"data":[${channel(1, "One")},${channel(2, "Two")}]}""") }
        assertEquals(2, channels().size)
        assertEquals(2, portal.actions("get_ordered_list"))

        portal.page = { p -> if (p == 1) js("""{"total_items":4,"max_page_items":2,"data":[${channel(1, "One")}]}""") else status(500) }
        assertEquals(RefreshFailure.HTTP_ERROR, (load() as AccountChannels.Failed).reason)
    }

    @Test
    fun `failures of a refresh say what is wrong and nothing secret`() {
        val details = mutableListOf<String?>()
        fun reason(): RefreshFailure = (load() as AccountChannels.Failed).let {
            details += it.detail
            it.reason
        }
        portal.profile = """{"status":1,"msg":"expired 00:1A:79:12:34:56"}"""
        assertEquals(RefreshFailure.ACCOUNT_EXPIRED, reason())
        portal.profile = """{"status":1,"msg":"access denied 00:1A:79:12:34:56"}"""
        assertEquals(RefreshFailure.LOGIN_REJECTED, reason())
        portal.profile = """{"id":1,"status":0}"""
        portal.genres = "x"
        assertEquals(RefreshFailure.INVALID_CONTENT, reason())
        server.close()
        assertEquals(RefreshFailure.IO_ERROR, reason())
        online = false
        assertEquals(RefreshFailure.NO_NETWORK, reason())
        assertTrue(details.toString(), details.none { it!!.contains("00:1A") || it.contains("TOKEN") || it.contains("http:") })
    }

    @Test
    fun `hostile JSON is refused before it fills the memory`() {
        portal.page = { status(500) }
        val nested = "[".repeat(100_000)
        val longText = """{"data":[{"name":"${"x".repeat(2_000_000)}"}]}"""
        val longNumber = """{"data":[${"1".repeat(2_000_000)}]}"""
        for (list in listOf("""{"data":$nested""", longText, longNumber)) {
            portal.allChannels = { js(list) }
            assertEquals(RefreshFailure.HTTP_ERROR, (load() as AccountChannels.Failed).reason) // of the page asked for next
        }
        portal.genres = """[{"id":"1","title":"${"x".repeat(5_000_000)}"}]"""
        assertEquals(RefreshFailure.TOO_LARGE, (load() as AccountChannels.Failed).reason)
    }

    // --- Links ---------------------------------------------------------------------------------------------------

    @Test
    fun `every start gets a new link over the same session`() {
        assertEquals("http://cdn.example/live/1?play=1", resolve())
        assertEquals("http://cdn.example/live/1?play=2", resolve())
        assertEquals(1, portal.actions("handshake"))
        val resolved = runBlocking { client.resolve(login(), stream()) }
        assertEquals(stream().copy(url = resolved.url), resolved)
    }

    @Test
    fun `an expired token is renewed once and only once`() {
        for (refusal in listOf(ok("Authorization failed."), status(401), status(403), ok(""), js("false"))) {
            portal.refusal = refusal
            resolve()
            portal.expireToken()
            portal.requests.clear()
            assertTrue(resolve().startsWith("http://cdn.example/"))
            assertEquals(1, portal.actions("handshake"))
            assertEquals(2, portal.actions("create_link"))
        }
        portal.link = { status(403) }
        portal.requests.clear()
        assertEquals(FailureKind.FORBIDDEN, resolveFailure().kind)
        assertEquals(1, portal.actions("handshake"))
        assertEquals(2, portal.actions("create_link"))
    }

    @Test
    fun `an account blocked in the meantime is refused, not retried`() {
        resolve()
        portal.expireToken()
        portal.profile = """{"id":5,"status":1,"msg":""}"""
        portal.requests.clear()
        assertEquals(FailureKind.FORBIDDEN, resolveFailure().kind)
        assertEquals(1, portal.actions("handshake"))
    }

    @Test
    fun `refresh and playback at the same moment share one new sign-in`() = runBlocking<Unit> {
        client.checkLogin(login())
        portal.expireToken()
        portal.requests.clear()
        val links = (1..6).map { async(Dispatchers.IO) { client.resolve(login(), stream()).url } }
        val list = async(Dispatchers.IO) { client.loadChannels(login(), 9) {} }
        assertTrue(links.awaitAll().all { it.startsWith("http://cdn.example/") })
        assertTrue(list.await() is AccountChannels.Loaded)
        assertEquals(1, portal.actions("handshake"))
    }

    @Test
    fun `answers without a playable link become the matching failure`() {
        val answers = mapOf(
            js("""{"cmd":"","error":"nothing_to_play"}""") to FailureKind.NOT_FOUND,
            js("""{"cmd":"","error":"access_denied"}""") to FailureKind.FORBIDDEN,
            js("""{"cmd":"","error":"limit"}""") to FailureKind.SERVER_ERROR,
            js("""{"cmd":"ffmpeg http://localhost/ch/1"}""") to FailureKind.SERVER_ERROR,
            js("""{"cmd":null}""") to FailureKind.SERVER_ERROR,
            js("""{"cmd":"rtmp://cdn.example/1"}""") to FailureKind.UNSUPPORTED,
            js("[]") to FailureKind.SERVER_ERROR,
            status(404) to FailureKind.SERVER_ERROR,
            status(500) to FailureKind.SERVER_ERROR,
        )
        for ((answer, kind) in answers) {
            portal.link = { answer }
            val failure = resolveFailure()
            assertEquals(failure.detail, kind, failure.kind)
            assertFalse(failure.detail, failure.detail.contains("example") || failure.detail.contains("TOKEN"))
        }
        assertEquals(FailureKind.UNSUPPORTED, resolveFailure(stream().copy(url = "stalker://9/1")).kind)
        server.close()
        online = false
        assertEquals(FailureKind.NO_NETWORK, resolveFailure().kind)
    }

    @Test
    fun `a cancelled start lets go of its request at once`() = runBlocking<Unit> {
        client.checkLogin(login())
        val asked = CountDownLatch(1)
        val release = CountDownLatch(1)
        portal.link = {
            asked.countDown()
            release.await(20, TimeUnit.SECONDS)
            status(500)
        }
        val job = launch(Dispatchers.IO) { client.resolve(login(), stream()) }
        assertTrue(asked.await(20, TimeUnit.SECONDS))
        val started = System.nanoTime()
        job.cancelAndJoin()
        val tookMs = (System.nanoTime() - started) / 1_000_000
        release.countDown()
        assertTrue("$tookMs ms", tookMs < 5_000)
    }

    // --- Through the repository ----------------------------------------------------------------------------------

    @Test
    fun `an account is added, imported and played end to end`() = runBlocking<Unit> {
        TestEnv(accountClients = { listOf(client) }).use { env ->
            env.playlists.setSourceEnabled(PlaylistSource.DEFAULT_ID, false)
            val added = env.playlists.addAccount(account()) as AddSourceResult.Added
            awaitCondition { env.channels.count() == 2 }
            val again = account("/portal.php", "001A79123456")
            assertEquals(AddSourceResult.Failed(AddSourceError.ALREADY_ADDED), env.playlists.addAccount(again))

            val source = env.playlists.observeSources().first().single { it.id == added.source.id }
            assertEquals("00:1A:79:12:34:56", source.accountLabel)
            val row = env.db.channelDao().allEntities().first { it.name == "One" }
            val stream = env.channels.getStreams(row.id).single()
            assertTrue(env.streamResolver.needsResolving(stream))
            val playable = env.streamResolver.resolve(stream)
            assertEquals(stream.id, playable.id)
            assertTrue(playable.url, playable.url.startsWith("http://cdn.example/live/1"))
            // Adding, importing and playing take one sign-in.
            assertEquals(1, portal.actions("handshake"))
        }
    }
}
