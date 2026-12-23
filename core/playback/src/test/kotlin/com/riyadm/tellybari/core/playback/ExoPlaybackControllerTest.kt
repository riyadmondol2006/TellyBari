package com.riyadm.tellybari.core.playback

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.test.utils.FakeClock
import androidx.media3.test.utils.ThreadTestUtil
import androidx.media3.test.utils.robolectric.ShadowMediaCodecConfig
import androidx.test.core.app.ApplicationProvider
import com.riyadm.tellybari.core.model.BufferProfile
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.StreamHealthReporter
import com.riyadm.tellybari.core.model.StreamResolveException
import com.riyadm.tellybari.core.model.StreamResolver
import com.riyadm.tellybari.core.model.StreamSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.time.Duration
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger

/**
 * Drives the real controller and a real ExoPlayer (Robolectric shadow codecs, Media3 FakeClock) against
 * MockWebServer serving the committed ffmpeg fixtures in src/test/resources/streams.
 *
 * Time: ExoPlayer runs on its auto-advancing FakeClock. The controller's own clock and timers (watchdog, backoff,
 * reconnect, 1 Hz ticker) run on a [TestCoroutineScheduler] on the main thread, so they fire only when a test calls
 * [advance] — never because the machine was slow. (Robolectric's shadow clock advances on its own while background
 * threads work, so it cannot be used for this.)
 */
@RunWith(RobolectricTestRunner::class)
class ExoPlaybackControllerTest {
    @get:Rule
    val codecs: ShadowMediaCodecConfig = ShadowMediaCodecConfig.withAllDefaultSupportedCodecs()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val server = MockWebServer()
    private val requests: MutableList<RecordedRequest> = Collections.synchronizedList(mutableListOf())
    private val reporter = RecordingReporter()
    private val clock = FakeClock(/* isAutoAdvancing = */ true)
    private val scheduler = TestCoroutineScheduler()
    private val dispatcher = StandardTestDispatcher(scheduler)
    private var online = true
    private lateinit var scope: CoroutineScope
    private var controller: ExoPlaybackController? = null
    private val states: MutableList<PlaybackState> = mutableListOf()
    private val portal = FakeResolver()

    @Before
    fun setUp() {
        server.dispatcher = FixtureDispatcher()
        server.start()
        scope = CoroutineScope(SupervisorJob() + dispatcher)
    }

    @After
    fun tearDown() {
        controller?.release()
        scope.cancel()
        server.close()
    }

    // --- Tests ---------------------------------------------------------------------------------------------------

    @Test
    fun `plays the local HLS fixture end to end and reports success after the first frame`() {
        val c = newController()
        c.play(request(channel(1), stream(11, "/ok/hls/index.m3u8")))
        assertTrue(c.state.value is PlaybackState.Connecting)

        runUntil { c.state.value is PlaybackState.Playing }

        val playing = c.state.value as PlaybackState.Playing
        assertEquals(1L, playing.channel.id)
        assertFalse(playing.isPaused)
        assertEquals(160, playing.video?.width)
        assertEquals(90, playing.video?.height)
        settle()
        assertEquals(listOf("success:11"), reporter.events)

        val d = c.diagnostics.value
        assertNotNull(d.lastStartupLatencyMs)
        assertTrue(d.lastStartupLatencyMs!! >= 0)
        assertEquals("http://${server.hostName}:${server.port}/…/index.m3u8", d.streamUrl)
        assertEquals("160x90", d.resolution)
        assertNotNull(d.videoCodec)
        assertNotNull(d.audioCodec)
        assertTrue(d.log.any { it.contains("started (first frame)") })

        assertEquals(1, c.tracks.value.audio.size)
        assertTrue(c.tracks.value.audio.single().isSelected)
        assertTrue(c.tracks.value.subtitlesOff)

        val ua = requests.first { it.url.encodedPath == "/ok/hls/index.m3u8" }.headers["User-Agent"]!!
        assertTrue(ua, ua.startsWith("TellyBari") && ua.contains("(Android) Media3/"))
    }

    @Test
    fun `sends per-stream user agent and referer`() {
        val c = newController()
        val s = stream(11, "/ok/hls/index.m3u8").copy(userAgent = "VLC/3.0.20 LibVLC/3.0.20", referrer = "https://ref.example/")
        c.play(request(channel(1), s))
        runUntil { c.state.value is PlaybackState.Playing }
        val r = requests.first { it.url.encodedPath == "/ok/hls/index.m3u8" }
        assertEquals("VLC/3.0.20 LibVLC/3.0.20", r.headers["User-Agent"])
        assertEquals("https://ref.example/", r.headers["Referer"])
        assertTrue(requests.filter { it.url.encodedPath.endsWith(".ts") }.all { it.headers["Referer"] == "https://ref.example/" })
    }

    @Test
    fun `403 moves to the next stream at once and both outcomes are reported`() {
        val c = newController()
        c.play(request(channel(1), stream(1, "/status/403/a.m3u8"), stream(2, "/ok/hls/index.m3u8")))
        runUntil { c.state.value is PlaybackState.Playing }
        settle()
        assertEquals(listOf("failure:1:FORBIDDEN", "success:2"), reporter.events)
        assertEquals(1, c.diagnostics.value.streamIndex)
        assertEquals(2, c.diagnostics.value.streamCount)
        // Neither the loader nor our policy retries a 403.
        assertEquals(1, count("/status/403/a.m3u8"))
    }

    @Test
    fun `retryable failure retries the same stream once then fails after the last stream`() {
        val c = newController(PlaybackConfig(maxAutoRetries = 1))
        c.play(request(channel(1), stream(7, "/status/503/live.m3u8")))
        runUntil { (c.state.value as? PlaybackState.Connecting)?.attempt == 2 }
        val firstAttemptRequests = count("/status/503/live.m3u8")
        assertTrue("$firstAttemptRequests", firstAttemptRequests in 2..1 + FastFailLoadErrorPolicy.MIN_RETRIES)
        assertEquals(emptyList<String>(), reporter.events)

        advance(Duration.ofMillis(600)) // start-retry backoff is 500 ms
        runUntil { c.state.value is PlaybackState.Failed }
        val failed = c.state.value as PlaybackState.Failed
        assertEquals(FailureKind.SERVER_ERROR, failed.kind)
        assertTrue(failed.detail, failed.detail.contains("HTTP 503"))
        assertEquals(2 * firstAttemptRequests, count("/status/503/live.m3u8"))
        settle()
        assertEquals("reported once, when the stream was abandoned", listOf("failure:7:SERVER_ERROR"), reporter.events)

        // Bounded: nothing else happens, however long we wait.
        advance(Duration.ofMinutes(5))
        pumpRealTime(200)
        assertEquals(2 * firstAttemptRequests, count("/status/503/live.m3u8"))
        assertTrue(c.state.value is PlaybackState.Failed)
    }

    @Test
    fun `first-frame watchdog fails a silent server with TIMEOUT`() {
        val c = newController(PlaybackConfig(connectTimeoutSeconds = 30, maxAutoRetries = 0))
        c.play(request(channel(1), stream(5, "/silent/index.m3u8")))
        runUntil { count("/silent/index.m3u8") == 1 }
        advance(Duration.ofSeconds(29))
        assertTrue(c.state.value is PlaybackState.Connecting)
        advance(Duration.ofSeconds(2))
        val failed = c.state.value as PlaybackState.Failed
        assertEquals(FailureKind.TIMEOUT, failed.kind)
        settle()
        assertEquals(listOf("failure:5:TIMEOUT"), reporter.events)
    }

    @Test
    fun `offline failures become NO_NETWORK and are never reported against the stream`() {
        online = false
        val c = newController()
        // Nothing listens on this port: connection refused.
        val dead = StreamSource(id = 3, channelId = 1, url = "http://127.0.0.1:${unusedPort()}/live/index.m3u8")
        c.play(PlayRequest(channel(1), listOf(dead, stream(4, "/ok/hls/index.m3u8"))))
        runUntil { c.state.value is PlaybackState.Failed }
        assertEquals(FailureKind.NO_NETWORK, (c.state.value as PlaybackState.Failed).kind)
        settle()
        assertEquals(emptyList<String>(), reporter.events)
        assertEquals("does not walk the stream list while offline", 0, count("/ok/hls/index.m3u8"))
    }

    @Test
    fun `latest request wins under rapid zapping`() {
        val c = newController()
        recordStates(c)
        c.play(request(channel(1), stream(101, "/delay/300/ok/hls/index.m3u8")))
        c.play(request(channel(2), stream(102, "/delay/200/ok/hls/index.m3u8")))
        c.play(request(channel(3), stream(103, "/ok/hls/index.m3u8")))
        runUntil { c.state.value is PlaybackState.Playing }
        assertEquals(3L, c.state.value.channel?.id)
        assertTrue(c.player.currentMediaItem!!.localConfiguration!!.uri.toString().endsWith("/ok/hls/index.m3u8"))

        // Give superseded requests (if they reached the server at all) time to complete; they must change nothing.
        pumpRealTime(500)
        assertTrue(c.state.value.channel?.id == 3L)
        assertEquals(listOf("success:103"), reporter.events)
        assertTrue(states.filterIsInstance<PlaybackState.Playing>().all { it.channel.id == 3L })
        assertTrue(states.none { it is PlaybackState.Failed })
    }

    @Test
    fun `extension-less HLS url is probed as HLS once and then plays`() {
        val c = newController()
        c.play(request(channel(1), stream(9, "/noext/live")))
        runUntil { c.state.value is PlaybackState.Playing }
        assertEquals("progressive attempt + HLS probe", 2, count("/noext/live"))
        assertTrue(c.diagnostics.value.log.any { it.contains("probing the same URL as HLS") })
        settle()
        assertEquals(listOf("success:9"), reporter.events)

        // The learned format is reused: a retry goes straight to HLS.
        c.retry()
        runUntil { c.state.value is PlaybackState.Playing }
        assertEquals(3, count("/noext/live"))
    }

    @Test
    fun `garbage content fails as UNSUPPORTED without endless probing`() {
        val c = newController()
        c.play(request(channel(1), stream(8, "/garbage")))
        runUntil { c.state.value is PlaybackState.Failed }
        assertEquals(FailureKind.UNSUPPORTED, (c.state.value as PlaybackState.Failed).kind)
        assertEquals(2, count("/garbage"))
        settle()
        assertEquals(listOf("failure:8:UNSUPPORTED"), reporter.events)
    }

    @Test
    fun `mpeg-ts over http plays and a stream that ends is reconnected`() {
        val c = newController()
        recordStates(c)
        c.play(request(channel(1), stream(21, "/ok/ts/stream.ts")))
        runUntil { c.state.value is PlaybackState.Playing }
        // The 2 s fixture ends; for live TV that is a dropped feed -> reconnect after 1 s.
        runUntil { c.state.value is PlaybackState.Buffering }
        assertTrue(c.diagnostics.value.log.any { it.contains("stream ended") && it.contains("reconnect in 1000ms") })
        val requestsBeforeReconnect = count("/ok/ts/stream.ts")
        advance(Duration.ofMillis(900))
        assertEquals("reconnect waits for its backoff", requestsBeforeReconnect, count("/ok/ts/stream.ts"))
        advance(Duration.ofMillis(200))
        runUntil { count("/ok/ts/stream.ts") > requestsBeforeReconnect && c.state.value is PlaybackState.Playing }
        settle()
        assertEquals(listOf("success:21", "success:21"), reporter.events)
    }

    @Test
    fun `retry restarts the channel from its best stream`() {
        val c = newController()
        c.play(request(channel(1), stream(1, "/status/404/a.m3u8"), stream(2, "/status/410/b.m3u8")))
        runUntil { c.state.value is PlaybackState.Failed }
        assertEquals(FailureKind.NOT_FOUND, (c.state.value as PlaybackState.Failed).kind)
        c.retry()
        assertEquals(0, (c.state.value as PlaybackState.Connecting).streamIndex)
        runUntil { c.state.value is PlaybackState.Failed }
        assertEquals(requestLog(), 2, count("/status/404/a.m3u8"))
        assertEquals(requestLog(), 2, count("/status/410/b.m3u8"))
    }

    @Test
    fun `stop cancels the request and nothing is reported afterwards`() {
        val c = newController()
        c.play(request(channel(1), stream(1, "/delay/200/ok/hls/index.m3u8")))
        c.stop()
        assertEquals(PlaybackState.Idle, c.state.value)
        c.mediaSessionPlayer.play() // e.g. a Bluetooth device sending PLAY on connect
        assertEquals(PlaybackState.Idle, c.state.value)
        pumpRealTime(400)
        advance(Duration.ofSeconds(30))
        assertEquals(PlaybackState.Idle, c.state.value)
        assertEquals(emptyList<String>(), reporter.events)
        assertEquals(Player.STATE_IDLE, c.player.playbackState)
    }

    @Test
    fun `pause and resume are reflected in Playing state`() {
        val c = newController()
        c.play(request(channel(1), stream(1, "/ok/hls/index.m3u8")))
        runUntil { c.state.value is PlaybackState.Playing }
        c.pause()
        assertEquals(true, (c.state.value as PlaybackState.Playing).isPaused)
        c.resume()
        assertEquals(false, (c.state.value as PlaybackState.Playing).isPaused)
    }

    @Test
    fun `media session next and previous zap channels and are always advertised`() {
        val c = newController()
        val directions = mutableListOf<Int>()
        c.setChannelSkipHandler { directions += it }
        val sessionPlayer = c.mediaSessionPlayer
        assertTrue(sessionPlayer.isCommandAvailable(Player.COMMAND_SEEK_TO_NEXT))
        assertTrue(sessionPlayer.availableCommands.contains(Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM))

        val commandsSeen = mutableListOf<Player.Commands>()
        val isPlayingSeen = mutableListOf<Boolean>()
        sessionPlayer.addListener(object : Player.Listener {
            override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
                commandsSeen += availableCommands
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPlayingSeen += isPlaying
            }
        })
        c.play(request(channel(1), stream(1, "/ok/hls/index.m3u8")))
        runUntil { c.state.value is PlaybackState.Playing }

        // Headset pause / play go through the controller.
        sessionPlayer.pause()
        assertEquals(true, (c.state.value as PlaybackState.Playing).isPaused)
        sessionPlayer.play()
        assertEquals(false, (c.state.value as PlaybackState.Playing).isPaused)

        runUntil { isPlayingSeen.contains(true) }
        assertTrue(commandsSeen.isNotEmpty())
        assertTrue(commandsSeen.all { it.contains(Player.COMMAND_SEEK_TO_NEXT) && it.contains(Player.COMMAND_SEEK_TO_PREVIOUS) })

        sessionPlayer.seekToNext()
        sessionPlayer.seekToPreviousMediaItem()
        sessionPlayer.seekToNextMediaItem()
        assertEquals(listOf(1, -1, 1), directions)
    }

    @Test
    fun `media session play after a failure restarts the channel`() {
        val c = newController()
        c.play(request(channel(1), stream(1, "/status/404/a.m3u8")))
        runUntil { c.state.value is PlaybackState.Failed }
        c.mediaSessionPlayer.play()
        assertTrue(c.state.value is PlaybackState.Connecting)
        runUntil { c.state.value is PlaybackState.Failed }
        assertEquals(2, count("/status/404/a.m3u8"))
    }

    @Test
    fun `audio-only mode and subtitle defaults go through track selection parameters`() {
        val c = newController()
        val params = c.player.trackSelectionParameters
        assertTrue("subtitles off by default", params.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))
        assertFalse(params.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO))
        c.setAudioOnly(true)
        assertTrue(c.player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO))
        c.setAudioOnly(false)
        assertFalse(c.player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_VIDEO))

        c.updateConfig(PlaybackConfig(subtitlesEnabled = true, preferredSubtitleLanguage = "ben", preferredAudioLanguage = "eng"))
        val updated = c.player.trackSelectionParameters
        assertFalse(updated.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))
        assertEquals(listOf("bn"), updated.preferredTextLanguages)
        assertEquals(listOf("en"), updated.preferredAudioLanguages)
    }

    @Test
    fun `buffer profile change is logged and applies on the next stream start`() {
        val c = newController()
        c.updateConfig(PlaybackConfig(bufferProfile = BufferProfile.FAST_START))
        assertTrue(c.diagnostics.value.log.any { it.contains("buffer profile FAST_START (applies on next stream start)") })
        c.play(request(channel(1), stream(1, "/ok/hls/index.m3u8")))
        runUntil { c.state.value is PlaybackState.Playing }
    }

    /**
     * Robolectric's audio track never triggers onAudioPositionAdvancing (observed), so this exercises the second
     * signal: position progress driven by the audio sink. Under the auto-advancing FakeClock the 2 s fixture plays to
     * its end before the 1 Hz check runs, so detection happens on the "ended" path and is followed by a reconnect.
     */
    @Test
    fun `audio-only stream counts as started once its audio has played`() {
        val c = newController()
        c.play(request(channel(1), stream(31, "/ok/audio/index.m3u8")))
        runUntil { c.diagnostics.value.log.any { it.contains("started (audio position)") } }
        settle()
        assertEquals(listOf("success:31"), reporter.events)
        assertTrue(c.state.value is PlaybackState.Buffering) // ended -> reconnect, like a dropped live feed
        assertTrue(c.tracks.value.audio.single().isSelected)
        assertEquals(null, c.diagnostics.value.resolution)
    }

    @Test
    fun `disallowed schemes are rejected before reaching the player`() {
        val c = newController()
        val rtmp = StreamSource(id = 1, channelId = 1, url = "rtmp://h.example/live/x")
        c.play(PlayRequest(channel(1), listOf(rtmp)))
        assertEquals(FailureKind.UNSUPPORTED, (c.state.value as PlaybackState.Failed).kind)
    }

    // --- Streams whose link has to be asked for ------------------------------------------------------------------

    @Test
    fun `a link is asked for before the player opens the stream and is never shown in full`() {
        val c = newController()
        val link = CompletableDeferred<String>()
        portal.link = { link.await() }
        c.play(request(channel(1), portalStream(11)))
        settle()
        assertEquals(PlaybackState.Connecting(channel(1), 0, 1, 1), c.state.value)
        assertEquals("stalker://9/11", c.diagnostics.value.streamUrl)

        link.complete(url("/ok/hls/index.m3u8?token=s3cret"))
        runUntil { c.state.value is PlaybackState.Playing }
        settle()
        assertEquals(listOf(11L), portal.asked)
        assertEquals(listOf("success:11"), reporter.events)
        assertEquals("http://${server.hostName}:${server.port}/…", c.diagnostics.value.streamUrl)
        assertTrue(c.diagnostics.value.log.none { it.contains("s3cret") || it.contains("index.m3u8") || it.contains("cmd") })
    }

    @Test
    fun `a link that works only once is opened once, the retry gets a new one`() {
        val c = newController(PlaybackConfig(maxAutoRetries = 1))
        portal.link = { if (portal.asked.size == 1) url("/once/ticket1.ts") else url("/ok/ts/stream.ts") }
        val fixtures = server.dispatcher
        val used = AtomicInteger()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when {
                request.url.encodedPath != "/once/ticket1.ts" -> fixtures.dispatch(request)
                // Accepted, then the connection breaks; from then on the ticket is spent.
                used.incrementAndGet() == 1 -> MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
                else -> MockResponse.Builder().code(403).build()
            }
        }
        c.play(request(channel(1), portalStream(1)))
        runUntil { (c.state.value as? PlaybackState.Connecting)?.attempt == 2 || c.state.value is PlaybackState.Failed }
        advance(Duration.ofMillis(600))
        runUntil { c.state.value is PlaybackState.Playing || c.state.value is PlaybackState.Failed }
        assertTrue(c.state.value.toString(), c.state.value is PlaybackState.Playing)
        assertEquals(2, portal.asked.size)
        assertTrue("opened ${used.get()} times", used.get() <= 1)
    }

    @Test
    fun `only the public list shows more of an address than the server`() {
        val c = newController()
        c.play(request(channel(1), stream(1, "/ok/ts/TICKET.ts").copy(sourceId = 2, url = url("/status/404/TICKET.ts"))))
        runUntil { c.state.value is PlaybackState.Failed }
        assertEquals("http://${server.hostName}:${server.port}/…", c.diagnostics.value.streamUrl)
        assertFalse(c.diagnostics.value.log.any { "TICKET" in it })
    }

    @Test
    fun `playable streams are never sent to the resolver`() {
        val c = newController()
        c.play(request(channel(1), stream(1, "/ok/hls/index.m3u8")))
        // Opened within the call, as ever.
        assertTrue(c.player.currentMediaItem!!.localConfiguration!!.uri.toString().endsWith("/ok/hls/index.m3u8"))
        runUntil { c.state.value is PlaybackState.Playing }
        assertEquals(emptyList<Long>(), portal.asked)
    }

    @Test
    fun `every retry and every reconnect asks for a new link`() {
        val c = newController(PlaybackConfig(maxAutoRetries = 1))
        portal.link = { if (portal.asked.size == 1) url("/status/503/live.ts") else url("/ok/ts/stream.ts?n=${portal.asked.size}") }
        c.play(request(channel(1), portalStream(21)))
        runUntil { (c.state.value as? PlaybackState.Connecting)?.attempt == 2 }
        advance(Duration.ofMillis(600))
        assertEquals(2, portal.asked.size)
        // The fixture ends after 2 s, for live TV a dropped feed.
        runUntil { c.state.value is PlaybackState.Buffering }
        advance(Duration.ofMillis(1_100))
        runUntil { portal.asked.size == 3 && c.state.value is PlaybackState.Playing }
        assertTrue(requestLog(), synchronized(requests) { requests.any { it.url.queryParameter("n") == "3" } })
    }

    @Test
    fun `asking for the link is part of the connect timeout`() {
        val c = newController(PlaybackConfig(connectTimeoutSeconds = 30, maxAutoRetries = 0))
        portal.link = {
            delay(20_000)
            url("/silent/index.m3u8")
        }
        c.play(request(channel(1), portalStream(5)))
        advance(Duration.ofSeconds(21))
        runUntil { count("/silent/index.m3u8") == 1 }
        advance(Duration.ofSeconds(8))
        assertTrue(c.state.value is PlaybackState.Connecting)
        advance(Duration.ofSeconds(2))
        assertEquals(FailureKind.TIMEOUT, (c.state.value as PlaybackState.Failed).kind)
        settle()
        assertEquals(listOf("failure:5:TIMEOUT"), reporter.events)
    }

    @Test
    fun `a server that never gives a link times out and the next stream plays`() {
        val c = newController(PlaybackConfig(connectTimeoutSeconds = 10, maxAutoRetries = 0))
        portal.link = { awaitCancellation() }
        c.play(request(channel(1), portalStream(5), stream(6, "/ok/hls/index.m3u8")))
        advance(Duration.ofSeconds(9))
        assertEquals(0, (c.state.value as PlaybackState.Connecting).streamIndex)
        advance(Duration.ofSeconds(2))
        runUntil { c.state.value is PlaybackState.Playing }
        settle()
        assertEquals(listOf("failure:5:TIMEOUT", "success:6"), reporter.events)
    }

    @Test
    fun `a link that arrives after zapping on never starts the old channel`() {
        val c = newController()
        recordStates(c)
        val late = CompletableDeferred<String>()
        portal.link = {
            // Even a resolver that does not notice being cancelled.
            if (portal.asked.size == 1) withContext(NonCancellable) { late.await() } else url("/ok/hls/index.m3u8")
        }
        c.play(request(channel(1), portalStream(101)))
        settle()
        c.play(request(channel(2), portalStream(102)))
        late.complete(url("/ok/ts/stream.ts"))
        runUntil { c.state.value is PlaybackState.Playing }
        pumpRealTime(200)
        assertEquals(2L, c.state.value.channel?.id)
        assertEquals(0, count("/ok/ts/stream.ts"))
        assertEquals(listOf("success:102"), reporter.events)
        assertTrue(states.filterIsInstance<PlaybackState.Playing>().all { it.channel.id == 2L })
    }

    @Test
    fun `stop while waiting for a link stays stopped`() {
        val c = newController()
        val late = CompletableDeferred<String>()
        portal.link = { withContext(NonCancellable) { late.await() } }
        c.play(request(channel(1), portalStream(1)))
        settle()
        c.stop()
        late.complete(url("/ok/hls/index.m3u8"))
        pumpRealTime(200)
        advance(Duration.ofSeconds(30))
        assertEquals(PlaybackState.Idle, c.state.value)
        assertEquals(0, count("/ok/hls/index.m3u8"))
        assertEquals(emptyList<String>(), reporter.events)
    }

    @Test
    fun `the previous channel is gone from the player while the next one waits for its link`() {
        val c = newController()
        c.play(request(channel(1), stream(1, "/ok/hls/index.m3u8")))
        runUntil { c.state.value is PlaybackState.Playing }
        portal.link = { awaitCancellation() }
        c.play(request(channel(2), portalStream(2)))
        settle()
        assertNull(c.player.currentMediaItem)
        c.mediaSessionPlayer.play()
        c.mediaSessionPlayer.prepare()
        settle()
        assertEquals(PlaybackState.Connecting(channel(2), 0, 1, 1), c.state.value)
        assertEquals(Player.STATE_IDLE, c.player.playbackState)
    }

    @Test
    fun `pausing while waiting for a link is respected and does not run into the timeout`() {
        val c = newController(PlaybackConfig(connectTimeoutSeconds = 10, maxAutoRetries = 0))
        val link = CompletableDeferred<String>()
        portal.link = { link.await() }
        c.play(request(channel(1), portalStream(1)))
        settle()
        c.pause()
        link.complete(url("/ok/hls/index.m3u8"))
        settle()
        assertFalse(c.player.playWhenReady)
        advance(Duration.ofSeconds(60))
        assertTrue(c.state.value.toString(), c.state.value !is PlaybackState.Failed)
        c.resume()
        runUntil { c.state.value is PlaybackState.Playing }
    }

    @Test
    fun `a refused link moves on, a server error is tried again, no network stops`() {
        val c = newController(PlaybackConfig(maxAutoRetries = 1))
        portal.link = { throw StreamResolveException(FailureKind.FORBIDDEN, "portal: HTTP 403") }
        c.play(request(channel(1), portalStream(1), stream(2, "/ok/hls/index.m3u8")))
        runUntil { c.state.value is PlaybackState.Playing }
        settle()
        assertEquals(1, portal.asked.size)
        assertEquals(listOf("failure:1:FORBIDDEN", "success:2"), reporter.events)

        reporter.events.clear()
        portal.asked.clear()
        portal.link = { throw StreamResolveException(FailureKind.SERVER_ERROR, "portal: HTTP 500 http://u:p@h.example/x?t=1") }
        c.play(request(channel(1), portalStream(1)))
        settle()
        assertEquals(2, (c.state.value as PlaybackState.Connecting).attempt)
        advance(Duration.ofMillis(600))
        val failed = c.state.value as PlaybackState.Failed
        assertEquals(FailureKind.SERVER_ERROR, failed.kind)
        assertEquals("portal: HTTP 500 http://h.example/x", failed.detail)
        assertEquals(2, portal.asked.size)
        settle()
        assertEquals(listOf("failure:1:SERVER_ERROR"), reporter.events)

        reporter.events.clear()
        portal.link = { throw StreamResolveException(FailureKind.NO_NETWORK, "offline") }
        c.play(request(channel(1), portalStream(1), stream(2, "/ok/hls/index.m3u8")))
        settle()
        assertEquals(FailureKind.NO_NETWORK, (c.state.value as PlaybackState.Failed).kind)
        assertEquals(emptyList<String>(), reporter.events)
    }

    @Test
    fun `a resolver that breaks fails the attempt instead of hanging`() {
        val c = newController(PlaybackConfig(maxAutoRetries = 0))
        portal.link = { error("bug with http://h.example/secret") }
        c.play(request(channel(1), portalStream(1)))
        settle()
        assertEquals(PlaybackState.Failed(channel(1), FailureKind.UNKNOWN, "no link: IllegalStateException"), c.state.value)
        portal.link = { withTimeout(10) { awaitCancellation() } }
        c.play(request(channel(1), portalStream(1)))
        advance(Duration.ofMillis(20))
        assertEquals(FailureKind.TIMEOUT, (c.state.value as PlaybackState.Failed).kind)
    }

    @Test
    fun `a learned format is found again although the link is a new one each time`() {
        val c = newController()
        portal.link = { url("/noext/live?token=${portal.asked.size}") }
        c.play(request(channel(1), portalStream(9)))
        runUntil { c.state.value is PlaybackState.Playing }
        assertEquals("progressive attempt + HLS probe, each with its own link", 2, count("/noext/live"))
        assertEquals(2, portal.asked.size)
        c.retry()
        runUntil { c.state.value is PlaybackState.Playing }
        assertEquals("straight to HLS", 3, count("/noext/live"))

        // The server now hands out another kind of link: what was learned for the old kind does not apply.
        portal.link = { url("/ok/ts/stream.ts") }
        c.retry()
        settle()
        assertEquals(4, portal.asked.size)
        assertTrue(c.diagnostics.value.log.last { it.contains(" open 1/1 ") }.contains("as PROGRESSIVE"))
    }

    // --- Harness -------------------------------------------------------------------------------------------------

    private fun newController(config: PlaybackConfig = PlaybackConfig()): ExoPlaybackController {
        val env = PlaybackEnvironment(
            isOnline = { online },
            elapsedRealtime = { scheduler.currentTime },
            mainDispatcher = dispatcher,
            configurePlayer = { it.setClock(clock) },
            sessionId = "test-${SESSION_IDS.incrementAndGet()}",
        )
        return ExoPlaybackController(context, OkHttpClient(), reporter, scope, config, env, portal).also {
            controller = it
            it.player.setVideoSurface(Surface(SurfaceTexture(1)))
        }
    }

    private fun recordStates(c: ExoPlaybackController) {
        scope.launch { c.state.collect { states += it } }
    }

    private fun channel(id: Long) = Channel(id = id, key = "k$id", number = id.toInt(), name = "Channel $id")

    private fun stream(id: Long, path: String) = StreamSource(id = id, channelId = 0, url = server.url(path).toString())

    private fun url(path: String) = server.url("/").toString().trimEnd('/') + path

    private fun portalStream(id: Long) = StreamSource(id = id, channelId = 0, url = "stalker://9/$id?cmd=secret")

    private fun request(channel: Channel, vararg streams: StreamSource) =
        PlayRequest(channel, streams.map { it.copy(channelId = channel.id) })

    private fun count(path: String) = synchronized(requests) { requests.count { it.url.encodedPath == path } }

    private fun requestLog(): String = synchronized(requests) { requests.joinToString { it.url.encodedPath } }

    /**
     * Runs main-looper tasks that are due *now* (never advancing the Robolectric clock, so the controller's
     * watchdog/backoff timers only fire through [advance]) until [condition] holds. Bounded by real sleeps.
     */
    private fun runUntil(maxIterations: Int = 10_000, condition: () -> Boolean) {
        var iterations = 0
        while (true) {
            settle()
            if (condition()) return
            if (++iterations > maxIterations) {
                throw AssertionError("condition not met; state=${controller?.state?.value} log=${controller?.diagnostics?.value?.log}")
            }
            Thread.sleep(1)
        }
    }

    /** Runs what is due now: main-looper messages (player callbacks) and controller coroutines (no time passes). */
    private fun settle() {
        repeat(3) {
            ThreadTestUtil.unblockThreadsWaitingForProgressOnCurrentLooper()
            shadowOf(Looper.getMainLooper()).idle()
            scheduler.runCurrent()
        }
    }

    /** Advances the controller's virtual clock, firing its timers. */
    private fun advance(duration: Duration) {
        settle()
        scheduler.advanceTimeBy(duration.toMillis())
        scheduler.runCurrent()
        settle()
    }

    /** Keeps the main looper serviced for some real time (lets network threads deliver late responses). */
    private fun pumpRealTime(millis: Long) {
        repeat(millis.toInt()) {
            settle()
            Thread.sleep(1)
        }
    }

    private fun unusedPort(): Int = java.net.ServerSocket(0).use { it.localPort }

    /** Gives [link] for streams with a stalker:// address. */
    private class FakeResolver : StreamResolver {
        val asked: MutableList<Long> = mutableListOf()
        var link: suspend () -> String = { error("no link set") }

        override fun needsResolving(stream: StreamSource): Boolean = stream.url.startsWith("stalker://")

        override suspend fun resolve(stream: StreamSource): StreamSource {
            asked += stream.id
            return stream.copy(url = link())
        }
    }

    private class RecordingReporter : StreamHealthReporter {
        val events: MutableList<String> = Collections.synchronizedList(mutableListOf())

        override suspend fun reportSuccess(streamId: Long) {
            events += "success:$streamId"
        }

        override suspend fun reportFailure(streamId: Long, kind: FailureKind) {
            events += "failure:$streamId:$kind"
        }
    }

    /** Serves src/test/resources/streams and simulates failures by path. */
    private inner class FixtureDispatcher : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
            requests += request
            val path = request.url.encodedPath
            Regex("""/delay/(\d+)(/.*)""").matchEntire(path)?.let {
                Thread.sleep(it.groupValues[1].toLong())
                return serve(it.groupValues[2])
            }
            Regex("""/status/(\d{3})/.*""").matchEntire(path)?.let {
                return MockResponse.Builder().code(it.groupValues[1].toInt()).body("simulated").build()
            }
            return when {
                path.startsWith("/silent/") -> MockResponse.Builder().onResponseStart(SocketEffect.Stall).build()
                path == "/garbage" -> MockResponse.Builder()
                    .body(Buffer().write(ByteArray(64 * 1024) { (it * 31 + 7).toByte() }))
                    .build()
                path == "/noext/live" -> serve("/ok/hls/index.m3u8")
                path.startsWith("/noext/") -> serve("/ok/hls/" + path.removePrefix("/noext/"))
                else -> serve(path)
            }
        }

        private fun serve(path: String): MockResponse {
            if (!path.startsWith("/ok/")) return MockResponse.Builder().code(404).build()
            val resource = "streams/" + path.removePrefix("/ok/")
            val bytes = javaClass.classLoader!!.getResourceAsStream(resource)?.use { it.readBytes() }
                ?: return MockResponse.Builder().code(404).build()
            val type = when {
                path.endsWith(".m3u8") -> "application/vnd.apple.mpegurl"
                path.endsWith(".ts") -> "video/mp2t"
                else -> "application/octet-stream"
            }
            return MockResponse.Builder().addHeader("Content-Type", type).body(Buffer().write(bytes)).build()
        }
    }

    private companion object {
        val SESSION_IDS = AtomicInteger()
    }
}
