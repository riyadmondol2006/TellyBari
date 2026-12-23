package com.riyadm.tellybari.core.model

/**
 * Why a stream failed, classified so the UI can show a plain-language message and the data layer can
 * decide how long to treat the stream as temporarily unavailable.
 */
enum class FailureKind {
    /** The device has no usable network connection. Not the stream's fault — never counted against it. */
    NO_NETWORK,
    /** Connection or first-frame timeout. */
    TIMEOUT,
    /** HTTP 404/410 or DNS failure for the stream host. */
    NOT_FOUND,
    /** HTTP 401/403/451 — usually geo-restriction or access control. We never try to bypass it. */
    FORBIDDEN,
    /** HTTP 5xx or a broken/empty manifest. */
    SERVER_ERROR,
    /** Container/protocol/codec this device or player cannot handle. */
    UNSUPPORTED,
    /** A decoder failed while playing. */
    DECODER,
    UNKNOWN,
}

/** Receives real playback outcomes so stream ordering and availability hints improve over time. */
interface StreamHealthReporter {
    /** Called once media actually rendered (first frame / audio started), not merely on HTTP 200. */
    suspend fun reportSuccess(streamId: Long)

    suspend fun reportFailure(streamId: Long, kind: FailureKind)
}

/**
 * Turns a stored stream into one the player can open now. Most streams already are; a Stalker portal hands out a link
 * that is valid for a short time only, so it is asked for again on every start and every retry.
 */
interface StreamResolver {
    /** False = [resolve] would return the stream as it is; the player then opens it without any extra step. */
    fun needsResolving(stream: StreamSource): Boolean

    /** The same stream (same id) with a playable http(s) address. Throws [StreamResolveException]. */
    suspend fun resolve(stream: StreamSource): StreamSource

    /** For streams that are always playable as stored. */
    object Direct : StreamResolver {
        override fun needsResolving(stream: StreamSource): Boolean = false

        override suspend fun resolve(stream: StreamSource): StreamSource = stream
    }
}

/** [detail] is for diagnostics: never put a login, token or full address in it. */
class StreamResolveException(val kind: FailureKind, val detail: String) : Exception(detail)

/** How the video fills the screen. Applied by the UI layer to the video surface. */
enum class AspectMode { FIT, FILL, STRETCH, ZOOM }

/** Buffer sizing presets mapped to ExoPlayer LoadControl values by :core:playback. */
enum class BufferProfile {
    /** Starts fastest; more rebuffering on weak networks. */
    FAST_START,
    BALANCED,
    /** Larger buffer for unstable connections; slower channel start. */
    STABLE,
}

/** Decoder policy. */
enum class DecoderMode {
    /** Prefer hardware decoders (default). */
    HARDWARE_PREFERRED,
    /** Allow falling back to other (possibly software) decoders when initialisation fails. */
    ALLOW_FALLBACK,
}
