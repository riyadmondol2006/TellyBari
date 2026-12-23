package com.riyadm.tellybari.core.playback

import android.app.PendingIntent
import android.content.Context
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.core.net.toUri
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.Log as Media3Log
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.dash.DashMediaSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.DecoderMode
import com.riyadm.tellybari.core.model.FailureKind
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.StreamHealthReporter
import com.riyadm.tellybari.core.model.StreamResolveException
import com.riyadm.tellybari.core.model.StreamResolver
import com.riyadm.tellybari.core.model.StreamSource
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient

/**
 * The app-wide live TV engine: one [ExoPlayer] for the whole app lifetime, a bounded start/retry/fallback state
 * machine on top of it, and a Media3 [MediaSession] so media keys, Bluetooth and Picture-in-Picture can zap.
 *
 * See docs/playback.md for the state machine, timeouts and buffer values.
 *
 * Main thread only (construction included).
 *
 * @param okHttpClient the app's shared client. A derived client (`newBuilder()`, shared pool/dispatcher) with
 *   connect/read timeouts from [PlaybackConfig.connectTimeoutSeconds] is used for media.
 * @param scope app-lifetime scope. Timers run on the main thread; health reports are launched here.
 * @param streamResolver asked for a fresh link before every open of a stream whose stored address cannot be played.
 */
@OptIn(UnstableApi::class)
class ExoPlaybackController internal constructor(
    context: Context,
    okHttpClient: OkHttpClient,
    private val healthReporter: StreamHealthReporter,
    private val scope: CoroutineScope,
    config: PlaybackConfig,
    private val env: PlaybackEnvironment,
    private val streamResolver: StreamResolver = StreamResolver.Direct,
) : PlaybackController {

    constructor(
        context: Context,
        okHttpClient: OkHttpClient,
        healthReporter: StreamHealthReporter,
        scope: CoroutineScope,
        config: PlaybackConfig = PlaybackConfig(),
        streamResolver: StreamResolver = StreamResolver.Direct,
    ) : this(context, okHttpClient, healthReporter, scope, config, PlaybackEnvironment.forContext(context), streamResolver)

    private val appContext: Context = context.applicationContext

    init {
        Media3Log.setLogger(RedactingMedia3Log)
    }

    private var config: PlaybackConfig = config
    private val baseClient = okHttpClient
    private var mediaClient: OkHttpClient = deriveClient(config.connectTimeoutSeconds)
    private val defaultUserAgent = UserAgents.default(appContext)
    private val loadControl = SwitchableLoadControl(config.bufferProfile, lowRam = env.lowRam)
    private val loadErrorPolicy = FastFailLoadErrorPolicy()
    private val extractorsFactory = DefaultExtractorsFactory()

    /** Renderers (and therefore decoder fallback) are built once; a different mode applies after app restart. */
    private val decoderModeInUse: DecoderMode = config.decoderMode

    private val _state = MutableStateFlow<PlaybackState>(PlaybackState.Idle)
    override val state: StateFlow<PlaybackState> = _state.asStateFlow()

    private val _tracks = MutableStateFlow(TrackOptions())
    override val tracks: StateFlow<TrackOptions> = _tracks.asStateFlow()

    private val _diagnostics = MutableStateFlow(PlaybackDiagnostics())
    override val diagnostics: StateFlow<PlaybackDiagnostics> = _diagnostics.asStateFlow()

    private val log = DiagnosticsLog()

    // --- Request bookkeeping (main thread only) ------------------------------------------------------------------
    private var generation = 0L
    private var session: ChannelSession? = null
    private var lastRequest: PlayRequest? = null

    /** Parent of every timer belonging to [session]; cancelled when a newer request arrives. */
    private var sessionJob: Job? = null
    private var watchdogJob: Job? = null
    private var recoveryJob: Job? = null
    private var audioGraceJob: Job? = null

    private var skipHandler: ((Int) -> Unit)? = null
    private var userPaused = false
    private var audioOnly = false
    private var released = false
    private var lastStartupLatencyMs: Long? = null
    private var bitrateEstimate: Long? = null
    private var droppedFrames = 0
    private var lastError: Classification? = null

    /**
     * Formats learned by probing (e.g. extension-less URL that turned out to be HLS). Bounded LRU. By the *stored* address,
     * because a resolved link is a different one every time, and by what the opened link looked like.
     */
    private val learnedKinds = object : LinkedHashMap<Pair<String, ContentKind>, ContentKind>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Pair<String, ContentKind>, ContentKind>?) =
            size > LEARNED_KINDS_MAX
    }

    private val playerListener = PlayerEvents()
    private val analyticsListener = AnalyticsEvents()
    private val sessionControls = object : SessionControls {
        override fun onSkipRequested(direction: Int) {
            val handler = skipHandler
            if (handler == null) log("media session skip $direction ignored (no handler)") else handler(direction)
        }

        override fun onPlayRequested() {
            when (_state.value) {
                // Restart a failed channel. After stop() (Idle) the app decided playback ends; a stray PLAY (some
                // Bluetooth devices send one on connect) must not start audio in the background.
                is PlaybackState.Failed -> retry()
                PlaybackState.Idle -> log("media session play ignored while stopped")
                else -> resume()
            }
        }

        override fun onPauseRequested() = pause()
    }

    private val exoPlayer: ExoPlayer = buildPlayer()

    /** Stable for the controller's lifetime. */
    override val player: Player get() = exoPlayer

    private val sessionPlayer = SessionPlayer(exoPlayer, sessionControls)
    private var mediaSession: MediaSession? = null

    /** The player the media session sees (next/previous = channel zap). Exposed for tests. */
    internal val mediaSessionPlayer: Player get() = sessionPlayer

    init {
        if (env.lowRam) {
            val capMb = BufferProfiles.valuesFor(config.bufferProfile, lowRam = true).targetBufferBytes / (1024 * 1024)
            log("low-RAM device: media buffer capped at $capMb MiB")
        }
        exoPlayer.addListener(playerListener)
        exoPlayer.addAnalyticsListener(analyticsListener)
        exoPlayer.trackSelectionParameters = applyPreferences(exoPlayer.trackSelectionParameters.buildUpon()).build()
        if (env.createMediaSession) {
            mediaSession = MediaSession.Builder(appContext, sessionPlayer)
                .setId(env.sessionId)
                .setCallback(SessionCallback)
                .build()
        }
        publishDiagnostics()
    }

    private fun buildPlayer(): ExoPlayer {
        check(Looper.myLooper() == Looper.getMainLooper()) { "ExoPlaybackController must be created on the main thread" }
        val renderersFactory = DefaultRenderersFactory(appContext)
            .setEnableDecoderFallback(decoderModeInUse == DecoderMode.ALLOW_FALLBACK)
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()
        val builder = ExoPlayer.Builder(appContext, renderersFactory)
            .setTrackSelector(DefaultTrackSelector(appContext))
            .setLoadControl(loadControl)
            .setBandwidthMeter(DefaultBandwidthMeter.Builder(appContext).build())
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            // CPU + Wi-Fi lock only while actually playing, so audio-only / PiP survive the screen turning off.
            .setWakeMode(C.WAKE_MODE_NETWORK)
        env.configurePlayer(builder)
        return builder.build()
    }

    // --- PlaybackController ----------------------------------------------------------------------------------------

    override fun play(request: PlayRequest) {
        checkThread()
        if (released) return
        startRequest(request, "play")
    }

    override fun retry() {
        checkThread()
        if (released) return
        val request = lastRequest ?: return
        startRequest(request, "retry")
    }

    override fun stop() {
        checkThread()
        if (released) return
        cancelSession()
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        _state.value = PlaybackState.Idle
        _tracks.value = TrackOptions()
        log("stop")
        publishDiagnostics()
    }

    override fun pause() {
        checkThread()
        if (released) return
        userPaused = true
        exoPlayer.pause()
        refreshPlayingState()
    }

    override fun resume() {
        checkThread()
        if (released) return
        userPaused = false
        if (session?.attempt?.finished == false) exoPlayer.play()
        refreshPlayingState()
    }

    override fun selectAudioTrack(trackId: String?) {
        checkThread()
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (trackId == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
        } else {
            builder.setOverrideForType(overrideFor(trackId, C.TRACK_TYPE_AUDIO) ?: return)
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    override fun selectSubtitleTrack(trackId: String?) {
        checkThread()
        val builder = exoPlayer.trackSelectionParameters.buildUpon()
        if (trackId == null) {
            builder.clearOverridesOfType(C.TRACK_TYPE_TEXT).setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val override = overrideFor(trackId, C.TRACK_TYPE_TEXT) ?: return
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false).setOverrideForType(override)
        }
        exoPlayer.trackSelectionParameters = builder.build()
    }

    override fun setAudioOnly(enabled: Boolean) {
        checkThread()
        if (audioOnly == enabled) return
        audioOnly = enabled
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, enabled)
            .build()
        log(if (enabled) "audio-only on" else "audio-only off")
        val s = session
        val a = s?.attempt
        if (enabled && s != null && a != null && isLive(s, a) && !a.started && a.audioAdvancing) {
            markStarted(s, a, "audio")
        }
    }

    override fun updateConfig(config: PlaybackConfig) {
        checkThread()
        val old = this.config
        if (old == config) return
        this.config = config
        if (config.connectTimeoutSeconds != old.connectTimeoutSeconds) {
            mediaClient = deriveClient(config.connectTimeoutSeconds)
            log("connect timeout ${config.connectTimeoutSeconds}s (applies on next stream start)")
        }
        if (config.bufferProfile != old.bufferProfile) {
            loadControl.requestProfile(config.bufferProfile)
            log("buffer profile ${config.bufferProfile} (applies on next stream start)")
        }
        if (config.decoderMode != old.decoderMode) {
            log("decoder mode ${config.decoderMode} (applies after app restart; in use: $decoderModeInUse)")
        }
        if (config.preferredAudioLanguage != old.preferredAudioLanguage ||
            config.subtitlesEnabled != old.subtitlesEnabled ||
            config.preferredSubtitleLanguage != old.preferredSubtitleLanguage
        ) {
            exoPlayer.trackSelectionParameters = applyPreferences(exoPlayer.trackSelectionParameters.buildUpon()).build()
        }
        publishDiagnostics()
    }

    override fun setChannelSkipHandler(handler: ((direction: Int) -> Unit)?) {
        checkThread()
        skipHandler = handler
    }

    override fun setSessionActivity(intent: PendingIntent) {
        checkThread()
        mediaSession?.setSessionActivity(intent)
    }

    override fun release() {
        checkThread()
        if (released) return
        released = true
        cancelSession()
        mediaSession?.release()
        mediaSession = null
        exoPlayer.removeListener(playerListener)
        exoPlayer.removeAnalyticsListener(analyticsListener)
        exoPlayer.release()
        _state.value = PlaybackState.Idle
        _tracks.value = TrackOptions()
    }

    // --- State machine ---------------------------------------------------------------------------------------------

    private fun startRequest(request: PlayRequest, reason: String) {
        cancelSession()
        lastRequest = request
        userPaused = false
        lastError = null
        droppedFrames = 0
        val s = ChannelSession(request, ++generation, env.elapsedRealtime())
        session = s
        sessionJob = SupervisorJob(scope.coroutineContext[Job])
        exoPlayer.trackSelectionParameters =
            applyPreferences(exoPlayer.trackSelectionParameters.buildUpon().clearOverrides()).build()
        _tracks.value = TrackOptions()
        log("$reason: ch ${request.channel.number} \"${request.channel.name}\", ${request.streams.size} stream(s)")
        if (request.streams.isEmpty()) {
            exoPlayer.stop()
            lastError = Classification(FailureKind.NOT_FOUND, retryable = false, "no stream sources")
            _state.value = PlaybackState.Failed(request.channel, FailureKind.NOT_FOUND, "no stream sources")
            publishDiagnostics()
            return
        }
        startTicker(s)
        openStream(s, index = 0, retriesUsed = 0, reconnect = false)
    }

    private fun cancelSession() {
        session?.attempt?.finished = true
        session = null
        sessionJob?.cancel()
        sessionJob = null
        watchdogJob = null
        recoveryJob = null
        audioGraceJob = null
    }

    private fun openStream(
        s: ChannelSession,
        index: Int,
        retriesUsed: Int,
        reconnect: Boolean,
        forcedKind: ContentKind? = null,
        formatProbe: Boolean = false,
    ) {
        if (session !== s || released) return
        s.attempt?.finished = true
        watchdogJob?.cancel()
        audioGraceJob?.cancel()
        recoveryJob?.cancel()
        val stream = s.request.streams[index]
        s.streamIndex = index
        s.retriesUsed = retriesUsed
        s.stableSince = null
        val a = Attempt(
            token = "${s.generation}.${++s.attemptSeq}",
            stream = stream,
            startedAt = env.elapsedRealtime(),
            isReconnect = reconnect,
            forcedKind = forcedKind,
            isFormatProbe = formatProbe,
        )
        s.attempt = a
        _state.value = if (reconnect) {
            PlaybackState.Buffering(s.channel)
        } else {
            PlaybackState.Connecting(s.channel, index, s.streamCount, retriesUsed + 1)
        }
        if (streamResolver.needsResolving(stream)) resolveAndOpen(s, a) else openInPlayer(s, a, stream)
    }

    /** Asks for the link to play. That takes part of the attempt's connect timeout; [cancelSession] cancels it. */
    private fun resolveAndOpen(s: ChannelSession, a: Attempt) {
        log("${s.elapsed()} asking for a link: ${UrlRedactor.redactToHost(a.stream.url)}")
        // The previous channel must neither go on playing nor be there for a media key to start again.
        exoPlayer.stop()
        exoPlayer.clearMediaItems()
        exoPlayer.playWhenReady = !userPaused
        publishDiagnostics()
        launchTimer(0) {
            val timeoutMs = connectTimeoutMs()
            var failure: Classification? = null
            val playable = try {
                withTimeoutOrNull(timeoutMs) { streamResolver.resolve(a.stream) }
            } catch (e: StreamResolveException) {
                failure = FailureClassifier.unresolved(e)
                null
            } catch (e: CancellationException) {
                // A newer request, unless the resolver gave up by itself.
                currentCoroutineContext().ensureActive()
                null
            } catch (e: Exception) {
                failure = Classification(FailureKind.UNKNOWN, retryable = true, "no link: ${e.javaClass.simpleName}")
                null
            }
            when {
                !isLive(s, a) -> Unit
                playable != null -> openInPlayer(s, a, playable)
                else -> onAttemptFailed(s, a, failure ?: FailureClassifier.startTimeout(timeoutMs, env.isOnline()))
            }
        }
    }

    private fun openInPlayer(s: ChannelSession, a: Attempt, opened: StreamSource) {
        val inferred = StreamTypes.infer(opened.url)
        val kind = a.forcedKind ?: learnedKinds[a.stream.url to inferred] ?: inferred
        a.opened = opened
        a.inferredKind = inferred
        a.kind = kind
        log(
            "${s.elapsed()} open ${s.streamIndex + 1}/${s.streamCount} try ${s.retriesUsed + 1}" +
                (if (a.isReconnect) " (reconnect ${s.reconnectsUsed})" else "") +
                " as $kind: ${a.redactedUrl()}",
        )
        if (!StreamTypes.isAllowedScheme(opened.url)) {
            exoPlayer.stop()
            onAttemptFailed(s, a, Classification(FailureKind.UNSUPPORTED, retryable = false, "scheme not allowed"))
            return
        }
        val mediaSource = buildMediaSource(s.channel, opened, kind, a.token, madeForThisStart = opened !== a.stream)
        // stop() first: no overlapping audio, releases connections, and lets the LoadControl apply a new profile.
        exoPlayer.stop()
        exoPlayer.setMediaSource(mediaSource, /* resetPosition = */ true)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = !userPaused
        armWatchdog(s, a, alreadySpentMs = if (opened === a.stream) 0 else env.elapsedRealtime() - a.startedAt)
        publishDiagnostics()
    }

    private fun armWatchdog(s: ChannelSession, a: Attempt, alreadySpentMs: Long = 0) {
        watchdogJob?.cancel()
        // While paused before the first frame nothing is expected to play; re-armed on resume.
        if (!exoPlayer.playWhenReady) return
        val timeoutMs = connectTimeoutMs()
        watchdogJob = launchTimer((timeoutMs - alreadySpentMs).coerceAtLeast(0)) {
            if (!isLive(s, a) || a.started) return@launchTimer
            if (a.audioAdvancing) {
                markStarted(s, a, "audio (no video frame)")
            } else {
                onAttemptFailed(s, a, FailureClassifier.startTimeout(timeoutMs, env.isOnline()))
            }
        }
    }

    private fun markStarted(s: ChannelSession, a: Attempt, how: String) {
        if (!isLive(s, a) || a.started) return
        a.started = true
        watchdogJob?.cancel()
        audioGraceJob?.cancel()
        val now = env.elapsedRealtime()
        if (!s.everStarted) {
            s.everStarted = true
            lastStartupLatencyMs = now - s.requestedAt
        }
        s.hasStarted = true
        s.stableSince = now
        s.bufferingSince = null
        if (a.kind != a.inferredKind) learnedKinds[a.stream.url to a.inferredKind] = a.kind
        log("${s.elapsed()} started ($how) ${now - a.startedAt}ms after open")
        report { healthReporter.reportSuccess(a.stream.id) }
        // Diagnostics first: anyone reacting to Playing must already see this start's latency.
        publishDiagnostics()
        refreshPlayingState()
    }

    private fun onAttemptFailed(s: ChannelSession, a: Attempt, reported: Classification) {
        if (!isLive(s, a)) return
        watchdogJob?.cancel()
        audioGraceJob?.cancel()

        if (reported.unrecognizedFormat && (a.kind == ContentKind.UNKNOWN || a.kind == ContentKind.PROGRESSIVE)) {
            log("${s.elapsed()} no container recognised; probing the same URL as HLS")
            openStream(s, s.streamIndex, s.retriesUsed, a.isReconnect, forcedKind = ContentKind.HLS, formatProbe = true)
            return
        }
        // Neither a container nor an HLS playlist: the URL serves something else (often an HTML page).
        val failure = if (a.isFormatProbe && reported.malformedContent) {
            reported.copy(kind = FailureKind.UNSUPPORTED, retryable = false, detail = "not media: ${reported.detail}".take(180))
        } else {
            reported
        }

        lastError = failure
        val progress = StreamProgress(
            streamIndex = s.streamIndex,
            streamCount = s.streamCount,
            retriesUsed = s.retriesUsed,
            hasStarted = s.hasStarted,
            reconnectsUsed = s.reconnectsUsed,
            liveWindowRecoveries = s.liveWindowRecoveries,
        )
        val decision = RecoveryPolicy(config.maxAutoRetries).decide(failure, progress)
        log("${s.elapsed()} ${failure.kind} [${failure.detail}] -> ${describe(decision)}")
        when (decision) {
            RecoveryDecision.RecoverLiveWindow -> {
                s.liveWindowRecoveries++
                if (streamResolver.needsResolving(a.stream)) {
                    // Asks again whether the stream may be played, like every other start.
                    a.finished = true
                    openStream(s, s.streamIndex, s.retriesUsed, reconnect = a.started)
                    return
                }
                exoPlayer.seekToDefaultPosition()
                exoPlayer.prepare()
                if (a.started) {
                    _state.value = PlaybackState.Buffering(s.channel)
                } else {
                    armWatchdog(s, a)
                }
            }

            is RecoveryDecision.RetrySameStream -> {
                a.finished = true
                exoPlayer.stop()
                val nextTry = s.retriesUsed + 1
                _state.value = PlaybackState.Connecting(s.channel, s.streamIndex, s.streamCount, nextTry + 1)
                recoveryJob = launchTimer(decision.delayMs) { openStream(s, s.streamIndex, nextTry, reconnect = false) }
            }

            is RecoveryDecision.Reconnect -> {
                a.finished = true
                s.reconnectsUsed++
                exoPlayer.stop()
                _state.value = PlaybackState.Buffering(s.channel)
                recoveryJob = launchTimer(decision.delayMs) { openStream(s, s.streamIndex, s.retriesUsed, reconnect = true) }
            }

            is RecoveryDecision.NextStream -> {
                a.finished = true
                report { healthReporter.reportFailure(a.stream.id, failure.kind) }
                s.hasStarted = false
                s.reconnectsUsed = 0
                s.liveWindowRecoveries = 0
                openStream(s, decision.index, retriesUsed = 0, reconnect = false)
            }

            is RecoveryDecision.Fail -> {
                a.finished = true
                if (failure.kind != FailureKind.NO_NETWORK) {
                    report { healthReporter.reportFailure(a.stream.id, failure.kind) }
                }
                exoPlayer.stop()
                sessionJob?.cancel()
                _state.value = PlaybackState.Failed(s.channel, decision.kind, failure.detail)
            }
        }
        publishDiagnostics()
    }

    private fun startTicker(s: ChannelSession) {
        launchTimer(0) {
            while (session === s) {
                delay(TICK_MS)
                tick(s)
            }
        }
    }

    /** 1 Hz: diagnostics, rebuffer-stall detection and the "stable playback" budget reset. */
    private fun tick(s: ChannelSession) {
        if (session !== s) return
        val a = s.attempt
        val now = env.elapsedRealtime()
        if (a != null && isLive(s, a) && !a.started && isCurrentItem(a)) {
            audioProgressStart(a)?.let { markStarted(s, a, it) }
        }
        if (a != null && isLive(s, a) && a.started) {
            val stableSince = s.stableSince
            if (stableSince != null && now - stableSince >= STABLE_PLAYBACK_MS &&
                (s.reconnectsUsed > 0 || s.liveWindowRecoveries > 0)
            ) {
                log("${s.elapsed()} stable for ${STABLE_PLAYBACK_MS / 1000}s; recovery budget reset")
                s.reconnectsUsed = 0
                s.liveWindowRecoveries = 0
            }
            if (exoPlayer.playbackState == Player.STATE_BUFFERING && exoPlayer.playWhenReady) {
                val buffered = exoPlayer.bufferedPosition
                if (s.bufferingSince == null || buffered != s.lastBufferedPositionMs) {
                    s.bufferingSince = s.bufferingSince ?: now
                    s.lastBufferedPositionMs = buffered
                    s.lastBufferProgressAt = now
                } else if (now - s.lastBufferProgressAt >= stallTimeoutMs()) {
                    onAttemptFailed(s, a, FailureClassifier.stall(stallTimeoutMs(), env.isOnline()))
                    return
                }
            }
        }
        publishDiagnostics()
    }

    private fun isLive(s: ChannelSession, a: Attempt): Boolean =
        !released && session === s && s.generation == generation && s.attempt === a && !a.finished

    /** True when the player's current item belongs to [a] (guards against events from a replaced item). */
    private fun isCurrentItem(a: Attempt): Boolean = exoPlayer.currentMediaItem?.mediaId == a.token

    private fun currentLiveAttempt(): Pair<ChannelSession, Attempt>? {
        val s = session ?: return null
        val a = s.attempt ?: return null
        return if (isLive(s, a) && isCurrentItem(a)) s to a else null
    }

    private fun expectsVideo(a: Attempt): Boolean = a.hasVideo && !audioOnly

    /**
     * Second "audio is actually playing" signal next to onAudioPositionAdvancing: with an audio track selected the
     * player position is driven by the audio sink, so position progress while playing means audio is being output.
     * Returns how the start was detected, or null.
     */
    private fun audioProgressStart(a: Attempt): String? {
        if (!a.tracksSeen || !a.hasAudio || a.playingFromPositionMs == C.TIME_UNSET) return null
        val progressedMs = exoPlayer.currentPosition - a.playingFromPositionMs
        return when {
            !expectsVideo(a) && progressedMs >= AUDIO_PROGRESS_START_MS -> "audio position"
            expectsVideo(a) && progressedMs >= AUDIO_START_GRACE_MS -> "audio position (no video frame)"
            else -> null
        }
    }

    private fun refreshPlayingState() {
        val s = session ?: return
        val a = s.attempt ?: return
        if (!isLive(s, a) || !a.started) return
        _state.value = if (exoPlayer.playbackState == Player.STATE_BUFFERING && s.bufferingSince != null) {
            PlaybackState.Buffering(s.channel)
        } else {
            PlaybackState.Playing(s.channel, isPaused = !exoPlayer.playWhenReady, video = currentVideoInfo())
        }
    }

    // --- Player callbacks ------------------------------------------------------------------------------------------

    private inner class PlayerEvents : Player.Listener {
        override fun onPlayerError(error: PlaybackException) {
            val (s, a) = currentLiveAttempt() ?: return
            onAttemptFailed(s, a, FailureClassifier.classify(error, env.isOnline()))
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val (s, a) = currentLiveAttempt() ?: return
            when (playbackState) {
                Player.STATE_BUFFERING -> if (a.started) {
                    val now = env.elapsedRealtime()
                    s.bufferingSince = now
                    s.lastBufferedPositionMs = exoPlayer.bufferedPosition
                    s.lastBufferProgressAt = now
                    s.stableSince = null
                    _state.value = PlaybackState.Buffering(s.channel)
                }

                Player.STATE_READY -> if (a.started) {
                    s.bufferingSince = null
                    if (s.stableSince == null) s.stableSince = env.elapsedRealtime()
                    refreshPlayingState()
                }

                // Errors arrive through onPlayerError; IDLE alone (our own stop()) needs nothing.
                Player.STATE_IDLE -> Unit

                Player.STATE_ENDED -> {
                    // A short feed can end before the 1 Hz check ran; if its audio clearly played, it did start.
                    if (!a.started) audioProgressStart(a)?.let { markStarted(s, a, it) }
                    onAttemptFailed(s, a, FailureClassifier.ended())
                }
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val (s, a) = currentLiveAttempt() ?: return
            if (!a.started) {
                if (playWhenReady) armWatchdog(s, a) else watchdogJob?.cancel()
            } else {
                if (playWhenReady) s.lastBufferProgressAt = env.elapsedRealtime()
                refreshPlayingState()
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val (_, a) = currentLiveAttempt() ?: return
            a.playingFromPositionMs = if (isPlaying) exoPlayer.currentPosition else C.TIME_UNSET
        }

        override fun onTracksChanged(tracks: Tracks) {
            val (s, a) = currentLiveAttempt() ?: return
            if (!tracks.isEmpty) {
                a.tracksSeen = true
                a.hasVideo = tracks.isTypeSelected(C.TRACK_TYPE_VIDEO)
                a.hasAudio = tracks.isTypeSelected(C.TRACK_TYPE_AUDIO)
            }
            publishTracks(tracks)
            if (!a.started && a.audioAdvancing && !expectsVideo(a)) markStarted(s, a, "audio")
        }

        override fun onRenderedFirstFrame() {
            val (s, a) = currentLiveAttempt() ?: return
            // Tracks of this attempt arrive (via the player's state queue) before its first frame; a frame event
            // seen earlier belongs to the previous item and is ignored.
            if (a.tracksSeen && !a.started) markStarted(s, a, "first frame")
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (currentLiveAttempt()?.second?.started == true) {
                refreshPlayingState()
                publishDiagnostics()
            }
        }
    }

    private inner class AnalyticsEvents : AnalyticsListener {
        override fun onAudioPositionAdvancing(eventTime: AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
            val (s, a) = currentLiveAttempt() ?: return
            if (!a.tracksSeen || a.started) return
            a.audioAdvancing = true
            if (!expectsVideo(a)) {
                markStarted(s, a, "audio")
            } else {
                // Audio plays but no frame yet (e.g. no surface attached): give video a moment, then count audio.
                audioGraceJob?.cancel()
                audioGraceJob = launchTimer(AUDIO_START_GRACE_MS) { markStarted(s, a, "audio (no video frame)") }
            }
        }

        override fun onBandwidthEstimate(
            eventTime: AnalyticsListener.EventTime,
            totalLoadTimeMs: Int,
            totalBytesLoaded: Long,
            bitrateEstimate: Long,
        ) {
            // Only real transfer samples land here; the meter's initial table-based guess is never shown.
            this@ExoPlaybackController.bitrateEstimate = bitrateEstimate
        }

        override fun onDroppedVideoFrames(eventTime: AnalyticsListener.EventTime, droppedFrames: Int, elapsedMs: Long) {
            this@ExoPlaybackController.droppedFrames += droppedFrames
        }
    }

    private object SessionCallback : MediaSession.Callback {
        override fun onConnect(session: MediaSession, controller: MediaSession.ControllerInfo): MediaSession.ConnectionResult =
            MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                .setAvailablePlayerCommands(SessionPlayer.EXTERNAL_CONTROLLER_COMMANDS)
                .build()
    }

    // --- Media sources ---------------------------------------------------------------------------------------------

    private fun buildMediaSource(
        channel: Channel,
        stream: StreamSource,
        kind: ContentKind,
        token: String,
        madeForThisStart: Boolean,
    ): MediaSource {
        val headers = buildMap {
            stream.referrer?.trim()?.takeIf { it.isNotEmpty() && isSafeHeaderValue(it) }?.let { put("Referer", it) }
        }
        val userAgent = stream.userAgent?.trim()?.takeIf { it.isNotEmpty() && isSafeHeaderValue(it) } ?: defaultUserAgent
        val client = if (stream.fromAccount || madeForThisStart) {
            mediaClient.newBuilder()
                .addNetworkInterceptor(LoginStaysEncrypted(stream.encryptedOnly))
                // The HTTP client would also repeat a broken request by itself.
                .retryOnConnectionFailure(!madeForThisStart)
                .build()
        } else {
            mediaClient
        }
        val dataSourceFactory = OkHttpDataSource.Factory(client)
            .setUserAgent(userAgent)
            .setDefaultRequestProperties(headers)
        val metadata = MediaMetadata.Builder()
            .setTitle(channel.name)
            .setDisplayTitle(channel.name)
            .setMediaType(MediaMetadata.MEDIA_TYPE_TV_CHANNEL)
            .setIsPlayable(true)
            .apply { channel.logoUrl?.takeIf(StreamTypes::isAllowedScheme)?.let { setArtworkUri(it.toUri()) } }
            .build()
        val item = MediaItem.Builder()
            .setUri(stream.url.trim())
            .setMediaId(token)
            .setMimeType(kind.mimeType)
            .setLiveConfiguration(LIVE_CONFIGURATION)
            .setMediaMetadata(metadata)
            .build()
        return when (kind) {
            ContentKind.HLS -> HlsMediaSource.Factory(dataSourceFactory)
                .setAllowChunklessPreparation(true)
                .setLoadErrorHandlingPolicy(loadErrorPolicy)
                .createMediaSource(item)

            ContentKind.DASH -> DashMediaSource.Factory(dataSourceFactory)
                .setLoadErrorHandlingPolicy(loadErrorPolicy)
                .createMediaSource(item)

            ContentKind.PROGRESSIVE, ContentKind.UNKNOWN -> ProgressiveMediaSource.Factory(dataSourceFactory, extractorsFactory)
                // A link made for this start may work only once: Media3 must not open it again, the retry gets a new one.
                .setLoadErrorHandlingPolicy(if (madeForThisStart) SingleUseLinkPolicy else loadErrorPolicy)
                .createMediaSource(item)
        }
    }

    private fun deriveClient(timeoutSeconds: Int): OkHttpClient = mediaClient(baseClient, timeoutSeconds)

    private fun connectTimeoutMs(): Long = config.connectTimeoutSeconds.coerceIn(MIN_TIMEOUT_S, MAX_TIMEOUT_S) * 1000L

    private fun stallTimeoutMs(): Long = connectTimeoutMs() + STALL_EXTRA_MS

    // --- Tracks ----------------------------------------------------------------------------------------------------

    private fun applyPreferences(builder: TrackSelectionParameters.Builder): TrackSelectionParameters.Builder =
        builder
            .setPreferredAudioLanguage(config.preferredAudioLanguage)
            .setPreferredTextLanguage(config.preferredSubtitleLanguage)
            .setSelectUndeterminedTextLanguage(config.subtitlesEnabled)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !config.subtitlesEnabled)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, audioOnly)

    private fun publishTracks(tracks: Tracks) {
        val audio = ArrayList<TrackOption>()
        val text = ArrayList<TrackOption>()
        tracks.groups.forEachIndexed { groupIndex, group ->
            val (prefix, target) = when (group.type) {
                C.TRACK_TYPE_AUDIO -> AUDIO_PREFIX to audio
                C.TRACK_TYPE_TEXT -> TEXT_PREFIX to text
                else -> return@forEachIndexed
            }
            for (trackIndex in 0 until group.length) {
                if (!group.isTrackSupported(trackIndex)) continue
                val format = group.getTrackFormat(trackIndex)
                target += TrackOption(
                    id = "$prefix:$groupIndex:$trackIndex",
                    label = trackLabel(format, target.size + 1),
                    language = format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED },
                    isSelected = group.isTrackSelected(trackIndex),
                )
            }
        }
        _tracks.value = TrackOptions(
            audio = disambiguate(audio),
            subtitles = disambiguate(text),
            subtitlesOff = text.none { it.isSelected },
        )
    }

    private fun overrideFor(trackId: String, type: Int): TrackSelectionOverride? {
        val parts = trackId.split(':')
        val expectedPrefix = if (type == C.TRACK_TYPE_AUDIO) AUDIO_PREFIX else TEXT_PREFIX
        if (parts.size != 3 || parts[0] != expectedPrefix) return null
        val groupIndex = parts[1].toIntOrNull() ?: return null
        val trackIndex = parts[2].toIntOrNull() ?: return null
        val group = exoPlayer.currentTracks.groups.getOrNull(groupIndex) ?: return null
        if (group.type != type || trackIndex !in 0 until group.length) return null
        return TrackSelectionOverride(group.mediaTrackGroup, trackIndex)
    }

    private fun currentVideoInfo(): VideoInfo? {
        val format = exoPlayer.videoFormat ?: return null
        val size = exoPlayer.videoSize
        val width = if (size.width > 0) size.width else format.width
        val height = if (size.height > 0) size.height else format.height
        if (width <= 0 || height <= 0) return null
        return VideoInfo(
            width = width,
            height = height,
            frameRate = format.frameRate.takeIf { it > 0f },
            codec = codecLabel(format),
        )
    }

    // --- Diagnostics -----------------------------------------------------------------------------------------------

    private fun publishDiagnostics() {
        if (released) return
        val s = session
        val a = s?.attempt
        val video = currentVideoInfo()
        _diagnostics.value = PlaybackDiagnostics(
            streamUrl = a?.redactedUrl(),
            streamIndex = s?.streamIndex ?: 0,
            streamCount = s?.streamCount ?: 0,
            attempt = if (a != null) s.retriesUsed + 1 else 0,
            lastStartupLatencyMs = lastStartupLatencyMs,
            bufferedMs = if (a != null) exoPlayer.totalBufferedDuration.coerceAtLeast(0) else 0,
            bitrateEstimate = bitrateEstimate,
            droppedFrames = droppedFrames,
            videoCodec = exoPlayer.videoFormat?.let(::codecLabel),
            audioCodec = exoPlayer.audioFormat?.let(::codecLabel),
            resolution = video?.let { "${it.width}x${it.height}" },
            lastErrorKind = lastError?.kind,
            lastErrorDetail = lastError?.detail,
            log = log.snapshot(),
        )
    }

    private fun log(message: String) {
        log.add(message)
        Log.i(TAG, UrlRedactor.redactText(message))
    }

    // --- Helpers ---------------------------------------------------------------------------------------------------

    private fun launchTimer(delayMs: Long, block: suspend () -> Unit): Job? {
        val parent = sessionJob ?: return null
        return scope.launch(parent + env.mainDispatcher) {
            if (delayMs > 0) delay(delayMs)
            block()
        }
    }

    private fun report(block: suspend () -> Unit) {
        scope.launch(env.mainDispatcher) {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "health report failed: ${e.javaClass.simpleName}")
            }
        }
    }

    private fun checkThread() {
        check(Looper.myLooper() == exoPlayer.applicationLooper) { "PlaybackController must be called on the main thread" }
    }

    private fun describe(decision: RecoveryDecision): String = when (decision) {
        RecoveryDecision.RecoverLiveWindow -> "seek to live edge"
        is RecoveryDecision.RetrySameStream -> "retry same stream in ${decision.delayMs}ms"
        is RecoveryDecision.Reconnect -> "reconnect in ${decision.delayMs}ms"
        is RecoveryDecision.NextStream -> "next stream ${decision.index + 1}"
        is RecoveryDecision.Fail -> "failed (${decision.kind})"
    }

    private class ChannelSession(val request: PlayRequest, val generation: Long, val requestedAt: Long) {
        val channel: Channel get() = request.channel
        val streamCount: Int get() = request.streams.size
        var streamIndex = 0
        var retriesUsed = 0

        /** The current stream rendered media (resets when moving to another stream). */
        var hasStarted = false

        /** Any stream of this request rendered media (startup latency is measured once). */
        var everStarted = false
        var reconnectsUsed = 0
        var liveWindowRecoveries = 0
        var stableSince: Long? = null
        var bufferingSince: Long? = null
        var lastBufferedPositionMs = C.TIME_UNSET
        var lastBufferProgressAt = 0L
        var attemptSeq = 0
        var attempt: Attempt? = null
    }

    private class Attempt(
        val token: String,
        /** As stored by the data layer. */
        val stream: StreamSource,
        val startedAt: Long,
        val isReconnect: Boolean,
        val forcedKind: ContentKind?,
        /** Re-opening an unrecognised URL as HLS. */
        val isFormatProbe: Boolean,
    ) {
        /** What the player was given: [stream] itself or the link made for this attempt. */
        var opened: StreamSource = stream
        var inferredKind = ContentKind.UNKNOWN
        var kind = ContentKind.UNKNOWN
        var tracksSeen = false
        var hasVideo = false
        var hasAudio = false

        /** Player position when this attempt last started playing (audio-progress start signal). */
        var playingFromPositionMs = C.TIME_UNSET
        var audioAdvancing = false
        var started = false
        var finished = false

        /** Only links of the built-in public list show more than the server: in all others any part may be a login or a ticket. */
        fun redactedUrl(): String =
            if (opened === stream && stream.sourceId == PlaylistSource.DEFAULT_ID) {
                UrlRedactor.redact(stream.url)
            } else {
                UrlRedactor.redactToHost(opened.url)
            }
    }

    private fun ChannelSession.elapsed(): String = "+${env.elapsedRealtime() - requestedAt}ms"

    companion object {
        private const val TAG = "TellyBari/Playback"
        private const val AUDIO_PREFIX = "a"
        private const val TEXT_PREFIX = "t"
        private const val TICK_MS = 1_000L
        private const val MIN_TIMEOUT_S = 1
        private const val MAX_TIMEOUT_S = 120
        private const val LEARNED_KINDS_MAX = 128

        /** Rebuffering with no new data for connect timeout + this -> treated as a mid-playback TIMEOUT. */
        internal const val STALL_EXTRA_MS = 5_000L

        /** Uninterrupted playback after which reconnect / live-window budgets are refilled. */
        internal const val STABLE_PLAYBACK_MS = 60_000L

        /** Audio is playing but a video track produced no frame yet; after this the start counts. */
        internal const val AUDIO_START_GRACE_MS = 2_000L

        /** Audio-only stream: position progress (driven by the audio sink) that counts as "audio is playing". */
        internal const val AUDIO_PROGRESS_START_MS = 500L

        /** Gentle live-edge speed correction (Media3 default is 0.97–1.03); offsets come from the manifest. */
        private val LIVE_CONFIGURATION = MediaItem.LiveConfiguration.Builder()
            .setMinPlaybackSpeed(0.98f)
            .setMaxPlaybackSpeed(1.02f)
            .build()

        private fun isSafeHeaderValue(value: String): Boolean = value.all { it == '\t' || it in ' '..'~' }

        private fun codecLabel(format: Format): String? = format.codecs?.takeIf { it.isNotBlank() } ?: format.sampleMimeType

        private fun trackLabel(format: Format, ordinal: Int): String {
            format.label?.takeIf { it.isNotBlank() }?.let { return it }
            val language = format.language?.takeIf { it.isNotBlank() && it != C.LANGUAGE_UNDETERMINED }
            if (language != null) {
                val name = Locale.forLanguageTag(language).getDisplayLanguage(Locale.getDefault())
                if (name.isNotBlank()) return name.replaceFirstChar { it.titlecase(Locale.getDefault()) }
            }
            return ordinal.toString()
        }

        private fun disambiguate(options: List<TrackOption>): List<TrackOption> {
            val counts = options.groupingBy { it.label }.eachCount()
            val seen = HashMap<String, Int>()
            return options.map { option ->
                if ((counts[option.label] ?: 0) < 2) {
                    option
                } else {
                    val n = (seen[option.label] ?: 0) + 1
                    seen[option.label] = n
                    option.copy(label = "${option.label} ($n)")
                }
            }
        }
    }
}

/**
 * The HTTP client used for media. OkHttpDataSource does not follow redirects itself, so the client must follow every
 * redirect, including http <-> https switches that many IPTV CDNs use. (Metadata downloads keep refusing https -> http.)
 */
internal fun mediaClient(base: OkHttpClient, timeoutSeconds: Int): OkHttpClient {
    val seconds = timeoutSeconds.coerceIn(1, 120).toLong()
    return base.newBuilder()
        .connectTimeout(seconds, TimeUnit.SECONDS)
        .readTimeout(seconds, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .build()
}
