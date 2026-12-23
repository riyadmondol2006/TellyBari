package com.riyadm.tellybari.core.data

import com.riyadm.tellybari.core.data.account.AccountChannels
import com.riyadm.tellybari.core.data.account.AccountLogin
import com.riyadm.tellybari.core.data.account.LoginResult
import com.riyadm.tellybari.core.data.account.xtream.XtreamClient
import com.riyadm.tellybari.core.data.backup.BackupDocument
import com.riyadm.tellybari.core.data.backup.DefaultBackupRepository
import com.riyadm.tellybari.core.data.settings.SettingsJson
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AddSourceResult
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.RefreshState
import com.riyadm.tellybari.core.model.SortMode
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SourceType
import java.net.InetAddress
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

/** Everything here talks to a local server that imitates the API; no real provider was involved. */
@RunWith(RobolectricTestRunner::class)
class XtreamAccountTest {
    private val env = TestEnv(accountClients = { listOf(XtreamClient(it, clock = { NOW })) })
    private val client = XtreamClient(env.downloader, clock = { NOW })

    /** Characters that have a meaning in addresses. */
    private val user = "maria & co"
    private val secret = "s3cr/t+ü%20?#"

    private val requests = CopyOnWriteArrayList<HttpUrl>()
    private var account = """{"user_info":{"username":"x","auth":1,"status":"Active","exp_date":null,
        "allowed_output_formats":["m3u8","ts","rtmp"]},"server_info":{"timestamp_now":${NOW / 1000}}}"""
    private var categories = """[{"category_id":"1","category_name":"UK News","parent_id":0},{"category_id":2,"category_name":"Sports"}]"""
    private var streams = "[]"
    private var guide = "<tv></tv>"
    private var answerInstead: (HttpUrl) -> MockResponse? = { null }

    @Before
    fun setUp() = runBlocking {
        env.server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val url = request.url
                requests += url
                answerInstead(url)?.let { return it }
                return when (url.encodedPath to url.queryParameter("action")) {
                    "/player_api.php" to null -> ok(account)
                    "/player_api.php" to "get_live_categories" -> ok(categories)
                    "/player_api.php" to "get_live_streams" -> ok(streams)
                    "/xmltv.php" to null -> ok(guide)
                    else -> status(404)
                }
            }
        }
        env.playlists.setSourceEnabled(PlaylistSource.DEFAULT_ID, false)
    }

    @After
    fun tearDown() = env.close()

    private fun login(address: String = env.url("/").trimEnd('/')) = AccountLogin(SourceType.XTREAM, address, user, secret)

    private fun row(id: Int, name: String, extra: String = "") = """{"stream_id":$id,"name":"$name","stream_type":"live"$extra}"""

    private suspend fun load(): AccountChannels = client.loadChannels(login(), 2) {}

    private suspend fun loaded() = load() as AccountChannels.Loaded

    private suspend fun source() = env.playlists.observeSources().first().single { !it.isBuiltIn }

    private suspend fun add(): PlaylistSource {
        val added = env.playlists.addAccount(SourceAccount.Xtream("", env.url("/"), user, secret))
        awaitCondition { source().lastAttemptAt != null }
        // Its refresh must be over: the next one would only join it, with the answers from before.
        awaitCondition { env.playlists.refreshState.value is RefreshState.Done }
        delay(50)
        return (added as AddSourceResult.Added).source
    }

    private suspend fun lineup(): List<Channel> = env.channels.observeLineup(ChannelFilter.All, SortMode.NUMBER).first()

    // --- What the viewer types -----------------------------------------------------------------------------------

    private fun normalize(address: String, username: String = "u", password: String = "p") =
        client.normalize(SourceAccount.Xtream("", address, username, password))

    @Test
    fun `addresses are accepted the way people type and paste them`() {
        val expected = mapOf(
            "tv.example" to "http://tv.example",
            "  tv.example:8080  " to "http://tv.example:8080",
            "HTTP://TV.Example:80/" to "http://tv.example",
            "Http:/tv.example" to "http://tv.example",
            "http//tv.example" to "http://tv.example",
            "//tv.example/" to "http://tv.example",
            "https://tv.example:8443//" to "https://tv.example:8443",
            "http://tv.example/panel/" to "http://tv.example/panel",
            "tv.example/panel/player_api.php" to "http://tv.example/panel",
            "http://tv.example:8080/c/" to "http://tv.example:8080",
            "http://tv.example/get.php?username=a&password=b#x" to "http://tv.example",
            "http://tv.example/xmltv.php?username=a" to "http://tv.example",
            "http://a:b@tv.example:2082" to "http://tv.example:2082",
            "192.168.1.5:25461" to "http://192.168.1.5:25461",
        )
        for ((typed, address) in expected) {
            val result = normalize(typed)
            assertTrue("$typed -> $result", result is LoginResult.Valid)
            assertEquals(typed, address, (result as LoginResult.Valid).login.address)
        }
        for (bad in listOf(
            "", "   ", "http://", "ftp://tv.example", "file:///etc/passwd", "my provider", "http://tv.example:99999", "http://?a=b",
        )) {
            assertEquals(bad, LoginResult.Invalid(AddSourceError.INVALID_ADDRESS), normalize(bad))
        }
    }

    @Test
    fun `a pasted link fills in what was left blank`() {
        val link = "http://tv.example:8080/get.php?username=maria%40x&password=p%26w&type=m3u_plus&output=ts"
        val filled = (normalize(link, " ", "") as LoginResult.Valid).login
        assertEquals("http://tv.example:8080", filled.address)
        assertEquals("maria@x" to "p&w", filled.username to filled.password)
        val typed = (normalize(link, " typed ", "own") as LoginResult.Valid).login
        assertEquals("typed" to "own", typed.username to typed.password)
        assertEquals(LoginResult.Invalid(AddSourceError.MISSING_LOGIN), normalize("tv.example", "u", " "))
        assertEquals(LoginResult.Invalid(AddSourceError.MISSING_LOGIN), normalize("tv.example/get.php?password=p", "", ""))
        assertFalse(filled.toString().contains("maria"))
    }

    // --- Signing in ----------------------------------------------------------------------------------------------

    @Test
    fun `the answer to a login is understood in all its forms`() = runBlocking<Unit> {
        val past = NOW / 1000 - 60
        val future = NOW / 1000 + 86_400
        val answers = mapOf(
            account to null,
            """{"user_info":{"auth":"1","status":"active","exp_date":"$future"}}""" to null,
            """{"user_info":{"auth":true,"exp_date":"0"}}""" to null,
            """{"user_info":{"username":"x","exp_date":"never","allowed_output_formats":"ts"},"server_info":[]}""" to null,
            """{"server_info":{},"user_info":{"status":"Active","exp_date":${future}000}}""" to null,
            """{"user_info":{"auth":0}}""" to AddSourceError.LOGIN_REJECTED,
            """{"user_info":{"auth":"0","status":"Active"}}""" to AddSourceError.LOGIN_REJECTED,
            """{"user_info":{"auth":false}}""" to AddSourceError.LOGIN_REJECTED,
            """{"user_info":[]}""" to AddSourceError.LOGIN_REJECTED,
            """{"user_info":null}""" to AddSourceError.LOGIN_REJECTED,
            """{"user_info":{"auth":1,"status":"Expired"}}""" to AddSourceError.ACCOUNT_EXPIRED,
            """{"user_info":{"auth":1,"status":"BANNED"}}""" to AddSourceError.ACCOUNT_EXPIRED,
            """{"user_info":{"auth":0,"status":"Disabled"}}""" to AddSourceError.ACCOUNT_EXPIRED,
            """{"user_info":{"auth":1,"status":"Active","exp_date":"$past"}}""" to AddSourceError.ACCOUNT_EXPIRED,
            // This device's clock is wrong, the server's is not.
            """{"user_info":{"auth":1,"exp_date":$past},"server_info":{"timestamp_now":"${past - 10}"}}""" to null,
            """{"message":"hello"}""" to AddSourceError.WRONG_SERVER_TYPE,
            "[]" to AddSourceError.WRONG_SERVER_TYPE,
            "" to AddSourceError.WRONG_SERVER_TYPE,
            "<html><body>Welcome</body></html>" to AddSourceError.WRONG_SERVER_TYPE,
            "x".repeat(3 * 1024 * 1024) to AddSourceError.WRONG_SERVER_TYPE,
        )
        for ((answer, error) in answers) {
            account = answer
            assertEquals(answer.take(120), error, client.checkLogin(login()))
        }
        assertTrue(requests.all { it.queryParameter("username") == user && it.queryParameter("password") == secret })
    }

    @Test
    fun `refusals and broken connections are told apart`() = runBlocking<Unit> {
        for ((code, error) in mapOf(
            401 to AddSourceError.LOGIN_REJECTED,
            403 to AddSourceError.LOGIN_REJECTED,
            404 to AddSourceError.SERVER_UNREACHABLE,
            503 to AddSourceError.SERVER_UNREACHABLE,
        )) {
            answerInstead = { status(code) }
            assertEquals("HTTP $code", error, client.checkLogin(login()))
        }
        val closed = MockWebServer().apply { start() }.let { s -> s.url("/").toString().trimEnd('/').also { s.close() } }
        assertEquals(AddSourceError.SERVER_UNREACHABLE, client.checkLogin(login(closed)))
        env.online = false
        assertEquals(AddSourceError.NO_NETWORK, client.checkLogin(login(closed)))
    }

    /** See XtreamClient.get: only what the account's own server wrote into the redirect is sent to another host. */
    @Test
    fun `a redirect to another host never gets the login from us`() = runBlocking<Unit> {
        MockWebServer().use { other ->
            other.start(InetAddress.getByName("127.0.0.1"), 0)
            val seen = CopyOnWriteArrayList<RecordedRequest>()
            other.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = ok(account).also { seen += request }
            }
            val elsewhere = "http://127.0.0.1:${other.port}/player_api.php"
            answerInstead = { MockResponse.Builder().code(302).addHeader("Location", elsewhere).build() }
            assertNull(client.checkLogin(login()))
            assertEquals("/player_api.php", seen.single().target)
            assertNull(seen.single().headers["Referer"])
            assertNull(seen.single().headers["Authorization"])
        }
    }

    // --- Channels ------------------------------------------------------------------------------------------------

    @Test
    fun `an account is added and its channels are imported like a playlist`() = runBlocking<Unit> {
        ShadowLog.clear()
        streams = """[
            ${row(7, "#### UK ####")},
            {"num":1,"name":"BBC News (1080p)","stream_type":"live","stream_id":101,"stream_icon":"https://logo.example/bbc.png",
             "epg_channel_id":"BBCNews.uk","added":"1700000000","custom_sid":null,"tv_archive":0,"direct_source":"",
             "category_id":"1","category_ids":[1,2]},
            {"num":"2","name":"BBC News Backup","stream_id":"102","epg_channel_id":"BBCNews.uk","category_id":1},
            {"name":"Film","stream_type":"movie","stream_id":103},
            {"name":"No id","stream_id":null},
            {"name":"Odd id","stream_id":"../../x"},
            {"stream_id":104,"name":"Match\nDay","stream_icon":{"a":1},"epg_channel_id":null,"category_id":2},
            {"stream_id":105,"name":"Other","epg_channel_id":"0","category_id":99,"category_name":"Regional"},
            {"stream_id":106,"name":"Another","epg_channel_id":"0","category_id":""},
            {"stream_id":106,"name":"Another again"},
            "garbage", 5, null
        ]"""
        val added = add()
        assertEquals(env.server.url("/").let { "${it.host}:${it.port}" }, added.name)
        assertEquals(env.url("/").trimEnd('/'), added.url)
        assertEquals(user, added.accountLabel)
        assertEquals(4, source().channelCount)
        assertNull(source().lastError)

        val channels = lineup()
        assertEquals(listOf("BBC News", "Match Day", "Other", "Another"), channels.map { it.name })
        assertEquals(listOf("uk news", "sports"), channels[0].categories)
        assertEquals(listOf(listOf("sports"), listOf("regional"), emptyList()), channels.drop(1).map { it.categories })
        assertEquals("https://logo.example/bbc.png", channels[0].logoUrl)
        assertEquals("bbcnews.uk", channels[0].key)
        assertEquals("1080p", channels[0].qualityLabel)

        val links = env.channels.getStreams(channels[0].id).map { it.url.toHttpUrl() }
        assertEquals(
            listOf(listOf("live", user, secret, "101.ts"), listOf("live", user, secret, "102.ts")),
            links.map { it.pathSegments },
        )
        val shown = env.playlists.observeSources().first().toString() + env.epg.observeSources().first() +
            env.db.sourceDao().playlists() + env.db.sourceDao().epgSources() + env.playlists.refreshState.value
        // The local server's own request log is not ours.
        for (text in ShadowLog.getLogs().filterNot { it.tag.orEmpty().startsWith("okhttp") }.map { it.msg + it.throwable } + shown) {
            assertFalse(text, text.contains("s3cr") || text.contains("password="))
        }
        assertTrue(ShadowLog.getLogs().any { it.msg.contains("channels=4") })
    }

    @Test
    fun `the guide of the account is used and shown without the login`() = runBlocking<Unit> {
        streams = "[" + row(1, "BBC News", ""","epg_channel_id":"BBCNews.uk"""") + "]"
        guide = """<tv><channel id="BBCNews.uk"><display-name>BBC News</display-name></channel>
            <programme start="20261206000000 +0000" stop="20261206020000 +0000" channel="BBCNews.uk">
            <title>Headlines</title></programme></tv>"""
        add()
        assertEquals(RefreshResult.Updated(1), env.epg.refresh())
        assertEquals("Headlines", env.epg.observeNowNext(lineup().single().id).first().now!!.title)
        val asked = requests.last()
        assertEquals("/xmltv.php", asked.encodedPath)
        assertEquals(user to secret, asked.queryParameter("username") to asked.queryParameter("password"))
        val shown = env.epg.observeSources().first().single()
        assertEquals(env.url("/xmltv.php"), shown.url)
        assertTrue(shown.fromPlaylist)

        env.playlists.removeSource(source().id)
        assertTrue(env.epg.observeSources().first().isEmpty())
    }

    @Test
    fun `an error in place of the categories keeps the channels and their categories`() = runBlocking<Unit> {
        streams = "[${row(5, "Mock News", ""","category_id":"1"""")}]"
        add()
        val before = lineup().single().categories
        assertTrue(before.toString(), before.isNotEmpty())
        for (answer in listOf("""{"error":"try later"}""", """{"user_info":{"auth":0}}""", "{}", "null", "\"busy\"", """[{"category_id":null}]""")) {
            categories = answer
            env.playlists.refresh(force = true)
            assertTrue(answer, source().lastError in listOf(RefreshFailure.INVALID_CONTENT, RefreshFailure.IO_ERROR))
            assertEquals(answer, before, lineup().single().categories)
        }
        // A panel without categories says so with an empty list.
        categories = "[]"
        env.playlists.refresh(force = true)
        assertEquals(null, source().lastError)
    }

    @Test
    fun `a very long address leaves room for fewer channels`() = runBlocking<Unit> {
        val long = AccountLogin(SourceType.XTREAM, env.url("/").trimEnd('/'), "u".repeat(512), "ü".repeat(512))
        streams = (1..12_000).joinToString(",", "[", "]") { row(it, "Channel $it") }
        val loaded = client.loadChannels(long, 2) {} as AccountChannels.Loaded
        assertTrue("${loaded.playlist.channels.size}", loaded.playlist.channels.size in 1_000..8_000)
        assertEquals(LoginResult.Invalid(AddSourceError.INVALID_ADDRESS), normalize("tv.example", "u", "p".repeat(513)))
    }

    @Test
    fun `a cancelled sign-in stops its request at once`() = runBlocking<Unit> {
        val arrived = kotlinx.coroutines.CompletableDeferred<Unit>()
        answerInstead = {
            arrived.complete(Unit)
            MockResponse.Builder().code(200).headersDelay(30, java.util.concurrent.TimeUnit.SECONDS).body("{}").build()
        }
        val check = env.scope.launch { client.checkLogin(login()) }
        arrived.await()
        val started = System.nanoTime()
        check.cancelAndJoin()
        assertTrue("took ${(System.nanoTime() - started) / 1_000_000} ms", System.nanoTime() - started < 10_000_000_000)
    }

    @Test
    fun `a guide is neither asked for nor kept once its account is gone`() = runBlocking<Unit> {
        streams = "[" + row(1, "BBC News", ""","epg_channel_id":"BBCNews.uk"""") + "]"
        guide = """<tv><channel id="BBCNews.uk"><display-name>BBC News</display-name></channel>
            <programme start="20261206000000 +0000" stop="20261206020000 +0000" channel="BBCNews.uk"><title>Headlines</title></programme></tv>"""
        val added = add()
        answerInstead = { url ->
            if (url.encodedPath == "/xmltv.php") runBlocking { env.playlists.setSourceEnabled(added.id, false) }
            null
        }
        env.epg.refresh(force = true)
        assertEquals(0, env.db.programDao().count())
    }

    @Test
    fun `a stream of the account is opened as it is, but only while the account is on`() = runBlocking<Unit> {
        streams = "[${row(5, "Mock News")}]"
        val added = add()
        val stream = env.channels.getStreams(lineup().single().id).single()
        assertTrue(env.streamResolver.needsResolving(stream))
        assertTrue("the very same: nothing was made for this start", env.streamResolver.resolve(stream) === stream)
        env.playlists.setSourceEnabled(added.id, false)
        assertTrue(runCatching { env.streamResolver.resolve(stream) }.exceptionOrNull() is com.riyadm.tellybari.core.model.StreamResolveException)
    }

    @Test
    fun `the guide comes back when the account is switched on again`() = runBlocking<Unit> {
        streams = "[" + row(1, "BBC News", ""","epg_channel_id":"BBCNews.uk"""") + "]"
        guide = """<tv><channel id="BBCNews.uk"><display-name>BBC News</display-name></channel>
            <programme start="20261206000000 +0000" stop="20261206020000 +0000" channel="BBCNews.uk"><title>Headlines</title></programme></tv>"""
        val added = add()
        var switchOff = false
        answerInstead = { url ->
            when {
                url.encodedPath != "/xmltv.php" -> null
                switchOff -> runBlocking { env.playlists.setSourceEnabled(added.id, false) }.let { ok(guide, etag = "\"g\"") }
                else -> ok(guide, etag = "\"g\"")
            }
        }
        env.epg.refresh()
        assertEquals(1, env.db.programDao().count())
        switchOff = true
        env.epg.refresh(force = true)
        assertEquals(0, env.db.programDao().count())
        assertEquals(null, env.db.sourceDao().epgSources().single { it.playlistSourceId == added.id }.etag)
    }

    @Test
    fun `nothing is sent for an account that is switched off, not even for its guide`() = runBlocking<Unit> {
        streams = "[${row(5, "Mock News")}]"
        val added = add()
        env.playlists.setSourceEnabled(added.id, false)
        requests.clear()
        env.playlists.refresh(force = true)
        env.epg.refresh(force = true)
        assertEquals(emptyList<String>(), requests.map { it.encodedPath })

        env.playlists.setSourceEnabled(added.id, true)
        env.epg.refresh(force = true)
        assertEquals(1, requests.count { it.encodedPath == "/xmltv.php" })
    }

    @Test
    fun `lists sent as objects and other formats are read too`() = runBlocking<Unit> {
        fun formats(value: String) = """{"user_info":{"auth":1,"allowed_output_formats":$value}}"""
        streams = """{"0":${row(1, "One", ""","category_id":"5"""")},"3":${row(2, "Two")}}"""
        categories = """{"a":{"category_id":5,"category_name":"Kids"}}"""
        for ((value, extension) in mapOf(
            """["m3u8","ts"]""" to "ts",
            """["m3u8"]""" to "m3u8",
            """{"0":"M3U8","1":"rtmp"}""" to "m3u8",
            "\"m3u8, ts\"" to "ts",
            """["rtmp"]""" to "ts",
            "[]" to "ts",
            "null" to "ts",
        )) {
            account = formats(value)
            val channels = loaded().playlist.channels
            assertEquals(listOf("One", "Two"), channels.map { it.name })
            assertEquals(listOf("kids"), channels[0].categories)
            assertTrue("$value -> ${channels[0].streams}", channels.all { it.streams.single().url.endsWith(".$extension") })
        }
    }

    @Test
    fun `an unchanged list is not imported again, whatever else changes in the answer`() = runBlocking<Unit> {
        fun list(name: String, token: Int) = "[" + row(1, name, ""","direct_source":"http://x.example/$token","added":"$token"""") + "]"
        streams = list("One", 1)
        add()
        streams = list("One", 2)
        assertEquals(RefreshResult.NotModified, env.playlists.refresh())
        streams = list("Uno", 2)
        assertEquals(RefreshResult.Updated(1), env.playlists.refresh())
        assertEquals("Uno", lineup().single().name)
        val before = loaded().contentSha256
        account = """{"user_info":{"auth":1,"allowed_output_formats":["m3u8"]}}"""
        assertFalse(before == loaded().contentSha256)
    }

    @Test
    fun `a failed refresh keeps the channels and says why`() = runBlocking<Unit> {
        streams = "[" + row(1, "One", ""","category_id":1""") + "]"
        add()

        suspend fun failure(): RefreshFailure? {
            env.playlists.refresh(force = true)
            assertEquals(listOf("uk news"), lineup().single().categories)
            return source().lastError
        }
        val good = account
        account = """{"user_info":{"auth":0}}"""
        assertEquals(RefreshFailure.LOGIN_REJECTED, failure())
        account = """{"user_info":{"auth":1,"status":"Expired"}}"""
        assertEquals(RefreshFailure.ACCOUNT_EXPIRED, failure())
        account = "<html></html>"
        assertEquals(RefreshFailure.INVALID_CONTENT, failure())
        account = good
        // Importing without categories would undo parental locks on them.
        answerInstead = { if (it.queryParameter("action") == "get_live_categories") status(500) else null }
        assertEquals(RefreshFailure.HTTP_ERROR, failure())
        answerInstead = { if (it.queryParameter("action") == "get_live_streams") ok("[" + row(1, "One") + "," + row(2, "Two")) else null }
        assertEquals(RefreshFailure.INVALID_CONTENT, failure())
        answerInstead = { if (it.queryParameter("action") == "get_live_streams") status(403) else null }
        assertEquals(RefreshFailure.LOGIN_REJECTED, failure())
        answerInstead = { null }
        assertNull(failure())
    }

    @Test
    fun `tens of thousands of channels are read up to the limit of a playlist`() = runBlocking<Unit> {
        val filler = "x".repeat(100)
        streams = (1..110_000).joinToString(",", "[", "]") { """{"stream_id":$it,"name":"Channel $it","plot":"$filler"}""" }
        var progress = 0f
        val result = client.loadChannels(login(), 2) { progress = it } as AccountChannels.Loaded
        assertEquals(100_000, result.playlist.channels.size)
        assertEquals("Channel 100000", result.playlist.channels.last().name)
        assertTrue("progress $progress", progress in 0.5f..1f)
    }

    @Test
    fun `headlines between the channels are recognised, channel names are not mistaken for them`() {
        for (headline in listOf(
            "#### UK ####", "== SPORTS ==", "★★★ Movies ★★★", "✦●✦ UK ✦●✦", "-- # -- 24/7 -- # --", "##########", "⚽️⚽️ Football ⚽️⚽️",
        )) {
            assertTrue(headline, XtreamClient.isSeparator(headline))
        }
        for (channel in listOf(
            "|UK| BBC One", "UK: BBC One ᴴᴰ", "*Live*", "🇬🇧 BBC One 🇬🇧", "[[HD]]", "(24/7) Friends (HD)", "Canal+", "## Ten", "সময় টিভি", "E!", "",
        )) {
            assertFalse(channel, XtreamClient.isSeparator(channel))
        }
    }

    // --- Backup --------------------------------------------------------------------------------------------------

    private fun backup(e: TestEnv, onSourcesAdded: () -> Unit = {}) =
        DefaultBackupRepository(e.db, e.settings, e.clock, listOf(client), onSourcesAdded)

    @Test
    fun `accounts survive a backup`() = runBlocking<Unit> {
        streams = "[" + row(1, "One") + "]"
        add()
        val json = backup(env).exportJson()
        val doc = SettingsJson.decodeFromString(BackupDocument.serializer(), json)
        // Still readable by app versions that know nothing of accounts, and no account in a list they do know.
        assertEquals(1, doc.version)
        assertTrue(doc.playlists.isEmpty() && doc.epgSources.isEmpty())
        assertFalse(doc.accounts.toString().contains("s3cr"))

        TestEnv().use { other ->
            var added = 0
            val restored = backup(other) { added++ }
            repeat(2) { assertTrue(restored.importJson(json).isSuccess) }
            assertEquals(1, added)
            val mine = env.db.sourceDao().playlists().single { !it.isBuiltIn }
            val theirs = other.db.sourceDao().playlists().single { !it.isBuiltIn }
            assertEquals(
                listOf(mine.name, mine.url, mine.type, mine.accountKey, user, secret, true),
                listOf(theirs.name, theirs.url, theirs.type, theirs.accountKey, theirs.username, theirs.password, theirs.enabled),
            )
        }
    }

    @Test
    fun `accounts in a backup are checked like typed ones`() = runBlocking<Unit> {
        fun file(accounts: String) = """{"format":"tellybari-backup","version":1,"accounts":[$accounts]}"""
        val repository = backup(env)
        for (bad in listOf(
            """{"name":"A","type":"XTREAM","address":"file:///etc/passwd","username":"u","password":"p"}""",
            """{"name":"A","type":"XTREAM","address":"http://tv.example","username":"u"}""",
            """{"name":"","type":"XTREAM","address":"http://tv.example","username":"u","password":"p"}""",
            """{"name":"A","type":"XTREAM","address":"http://tv.example","username":"u","password":"p\u0000"}""",
            """{"name":"A","type":"XTREAM","address":"http://tv.example","username":"u","password":"${"p".repeat(600)}"}""",
            """{"name":"A","address":"http://tv.example"}""",
            (1..51).joinToString(",") { """{"name":"A","type":"XTREAM","address":"http://tv$it.example","username":"u","password":"p"}""" },
        )) {
            val error = repository.importJson(file(bad)).exceptionOrNull()
            assertNotNull("accepted: ${bad.take(120)}", error)
            assertFalse(error!!.message!!.contains("tv.example"))
        }
        assertEquals(1, env.db.sourceDao().playlists().size)

        // A type of a later app version is left out; a hand-written address gets its stored form.
        val good = """{"name":"New","type":"FUTURE","address":"http://f.example"},
            {"name":"Mine","type":"XTREAM","address":"http://TV.example/c/","username":"u","password":"p","enabled":false}"""
        assertTrue(repository.importJson(file(good)).isSuccess)
        val stored = env.db.sourceDao().playlists().single { !it.isBuiltIn }
        assertEquals("Mine" to "http://tv.example", stored.name to stored.url)
        assertEquals("XTREAM:u" to false, stored.accountKey to stored.enabled)
        assertTrue(repository.importJson("""{"format":"tellybari-backup","version":1}""").isSuccess)
    }

    private companion object {
        const val NOW = 1_796_518_800_000L // 2026-12-06T01:00:00Z, as in TestEnv
    }
}
