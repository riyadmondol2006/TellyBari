package com.riyadm.tellybari.core.playback

import android.graphics.ImageFormat
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.StreamHealthReporter
import com.riyadm.tellybari.core.model.StreamSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections
import java.util.concurrent.TimeUnit

/**
 * Real-device run of the controller against tools/test-streams/serve.py (see docs/playback.md, "Measuring").
 *
 *   tools/test-streams/generate.sh
 *   python3 tools/test-streams/serve.py --port 18080 --max-minutes 15 &
 *   adb reverse tcp:18080 tcp:18080
 *   ./gradlew :core:playback:connectedDebugAndroidTest
 *   adb logcat -d -s TellyBari/Measure:I
 *   adb reverse --remove tcp:18080
 *
 * Skipped (not failed) when the server is not reachable. Every number logged here is measured on the device
 * with SystemClock.elapsedRealtime(); network timings come from an OkHttp network interceptor.
 */
@RunWith(AndroidJUnit4::class)
class LocalFixtureDeviceTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val base = "http://127.0.0.1:18080"

    /** Network events of the current run, relative to play(). */
    private val timeline: MutableList<String> = Collections.synchronizedList(mutableListOf())

    @Volatile
    private var playCalledAt = 0L

    private val client = OkHttpClient.Builder()
        .addNetworkInterceptor { chain ->
            val start = SystemClock.elapsedRealtime()
            val response = chain.proceed(chain.request())
            val headers = SystemClock.elapsedRealtime()
            timeline += "${chain.request().url.encodedPath} sent+${start - playCalledAt}ms " +
                "headers+${headers - playCalledAt}ms ${response.code}"
            response
        }
        .build()

    private val reports: MutableList<String> = Collections.synchronizedList(mutableListOf())
    private val reporter = object : StreamHealthReporter {
        override suspend fun reportSuccess(streamId: Long) {
            reports += "success:$streamId"
        }

        override suspend fun reportFailure(streamId: Long, kind: FailureKind) {
            reports += "failure:$streamId:$kind"
        }
    }

    private lateinit var scope: CoroutineScope
    private lateinit var controller: ExoPlaybackController
    private lateinit var surfaceThread: HandlerThread
    private lateinit var imageReader: ImageReader

    @Before
    fun setUp() {
        val reachable = runCatching {
            OkHttpClient.Builder().callTimeout(2, TimeUnit.SECONDS).build()
                .newCall(Request.Builder().url("$base/vod/index.m3u8").build()).execute().use { it.isSuccessful }
        }.getOrDefault(false)
        assumeTrue("fixture server not reachable at $base (see tools/test-streams/README.md)", reachable)

        // A real decoder output surface that is drained continuously (stands in for the UI's SurfaceView).
        surfaceThread = HandlerThread("test-surface").also { it.start() }
        imageReader = ImageReader.newInstance(640, 360, ImageFormat.PRIVATE, 4)
        imageReader.setOnImageAvailableListener({ it.acquireLatestImage()?.close() }, Handler(surfaceThread.looper))
        instrumentation.runOnMainSync {
            scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
            controller = ExoPlaybackController(context, client, reporter, scope, PlaybackConfig())
            controller.player.setVideoSurface(imageReader.surface)
        }
        log("device: ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
    }

    @After
    fun tearDown() {
        if (!::controller.isInitialized) return
        instrumentation.runOnMainSync {
            controller.release()
            scope.cancel()
        }
        imageReader.close()
        surfaceThread.quitSafely()
    }

    @Test
    fun playsEveryLocalFixtureFormat() {
        val fixtures = listOf(
            "live HLS (rolling)" to "/live/index.m3u8",
            "VOD HLS" to "/vod/index.m3u8",
            "audio-only HLS" to "/audio/index.m3u8",
            "MPEG-TS over HTTP" to "/ts/stream.ts",
            "DASH" to "/dash/manifest.mpd",
            "extension-less HLS" to "/noext/live",
        )
        for ((index, fixture) in fixtures.withIndex()) {
            val (name, path) = fixture
            repeat(RUNS) { run ->
                val result = playAndWait(channelId = index + 1L, path = path)
                log("start | $name | run ${run + 1} | ${result.summary()}")
                assertTrue("$name: ${result.summary()}", result.state is PlaybackState.Playing)
            }
            stop()
        }
    }

    @Test
    fun zappingBetweenLiveAndVodHls() {
        val paths = listOf("/live/index.m3u8", "/vod/index.m3u8")
        val latencies = mutableListOf<Long>()
        repeat(ZAPS) { i ->
            val result = playAndWait(channelId = 100L + i, path = paths[i % 2])
            log("zap | ${i + 1} | ${paths[i % 2]} | ${result.summary()}")
            assertTrue(result.summary(), result.state is PlaybackState.Playing)
            latencies += result.latencyMs!!
            SystemClock.sleep(DWELL_MS)
        }
        val sorted = latencies.sorted()
        log("zap summary | n=${sorted.size} | min=${sorted.first()}ms median=${sorted[sorted.size / 2]}ms max=${sorted.last()}ms")
    }

    @Test
    fun rapidZappingKeepsOnlyTheLastChannel() {
        playCalledAt = SystemClock.elapsedRealtime()
        instrumentation.runOnMainSync {
            for (i in 1..5L) controller.play(request(200 + i, "/live/index.m3u8?zap=$i"))
        }
        val state = waitForOutcome()
        log("rapid zap | final=${state.channel?.id} | reports=$reports")
        assertTrue(state is PlaybackState.Playing)
        assertEquals(205L, state.channel?.id)
        SystemClock.sleep(2_000)
        assertEquals(listOf("success:205"), reports.toList())
    }

    @Test
    fun simulatedFailuresAreClassified() {
        val cases = listOf(
            "/error/404" to FailureKind.NOT_FOUND,
            "/error/403" to FailureKind.FORBIDDEN,
            "/error/500" to FailureKind.SERVER_ERROR,
            "/garbage" to FailureKind.UNSUPPORTED,
        )
        for ((path, expected) in cases) {
            val result = playAndWait(channelId = 300, path = path)
            log("failure | $path | ${result.summary()}")
            assertEquals(path, expected, (result.state as? PlaybackState.Failed)?.kind)
        }
        // Slow first byte (5 s) is still within the 10 s connect timeout.
        val slow = playAndWait(channelId = 301, path = "/slow/5000/live/index.m3u8")
        log("slow | /slow/5000 | ${slow.summary()}")
        assertTrue(slow.state is PlaybackState.Playing)
    }

    // --- helpers ---------------------------------------------------------------------------------------------------

    private data class Result(
        val state: PlaybackState,
        val latencyMs: Long?,
        val wallMs: Long,
        val network: List<String>,
        val startedVia: String?,
    ) {
        fun summary(): String {
            val outcome = when (state) {
                is PlaybackState.Playing -> "Playing ${state.video?.let { "${it.width}x${it.height} ${it.codec}" } ?: "audio"}"
                is PlaybackState.Failed -> "Failed ${state.kind} [${state.detail}]"
                else -> state.javaClass.simpleName
            }
            return "$outcome | via=${startedVia ?: "-"} | startup=${latencyMs?.let { "${it}ms" } ?: "-"} | " +
                "observed=${wallMs}ms | net=${network.joinToString("; ")}"
        }
    }

    private fun request(channelId: Long, path: String) = PlayRequest(
        Channel(id = channelId, key = "test$channelId", number = channelId.toInt(), name = "Test $channelId"),
        listOf(StreamSource(id = channelId, channelId = channelId, url = base + path)),
    )

    private fun playAndWait(channelId: Long, path: String): Result {
        timeline.clear()
        playCalledAt = SystemClock.elapsedRealtime()
        instrumentation.runOnMainSync { controller.play(request(channelId, path)) }
        val state = waitForOutcome()
        val wall = SystemClock.elapsedRealtime() - playCalledAt
        var diagnostics = controller.diagnostics.value
        instrumentation.runOnMainSync { diagnostics = controller.diagnostics.value }
        // Set by the controller for the latest request when it reaches its first frame / audio.
        val latency = if (state is PlaybackState.Playing) diagnostics.lastStartupLatencyMs else null
        val how = diagnostics.log.lastOrNull { it.contains("started (") }?.substringAfter("started (")?.substringBefore(")")
        return Result(state, latency, wall, timeline.toList(), how)
    }

    private fun waitForOutcome(timeoutMs: Long = 45_000): PlaybackState {
        val deadline = SystemClock.elapsedRealtime() + timeoutMs
        while (SystemClock.elapsedRealtime() < deadline) {
            val s = controller.state.value
            if (s is PlaybackState.Playing || s is PlaybackState.Failed) return s
            SystemClock.sleep(2)
        }
        return controller.state.value
    }

    private fun stop() = instrumentation.runOnMainSync { controller.stop() }

    private fun log(line: String) {
        Log.i(TAG, line)
    }

    private companion object {
        const val TAG = "TellyBari/Measure"
        const val RUNS = 3
        const val ZAPS = 10
        const val DWELL_MS = 3_000L
    }
}
