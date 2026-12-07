package com.riyadm.tellybari.core.playback

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.ParserException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.IOException
import java.net.SocketTimeoutException

@RunWith(RobolectricTestRunner::class)
class FastFailLoadErrorPolicyTest {
    private val policy = FastFailLoadErrorPolicy()
    private val dataSpec = DataSpec(Uri.parse("https://h.example/a.m3u8"))

    private fun info(error: IOException, errorCount: Int) = LoadErrorHandlingPolicy.LoadErrorInfo(
        LoadEventInfo.Builder(LoadEventInfo.getNewId(), dataSpec, 0).build(),
        MediaLoadData(C.DATA_TYPE_MANIFEST),
        error,
        errorCount,
    )

    private fun http(code: Int) =
        HttpDataSource.InvalidResponseCodeException(code, null, null, emptyMap(), dataSpec, ByteArray(0))

    @Test
    fun `client errors are not retried by the loader`() {
        for (code in listOf(400, 401, 403, 404, 410, 451)) {
            assertEquals("HTTP $code", C.TIME_UNSET, policy.getRetryDelayMsFor(info(http(code), 1)))
        }
    }

    @Test
    fun `transient errors get short bounded retries`() {
        assertEquals(500L, policy.getRetryDelayMsFor(info(http(503), 1)))
        assertEquals(1_000L, policy.getRetryDelayMsFor(info(http(429), 2)))
        assertEquals(1_000L, policy.getRetryDelayMsFor(info(SocketTimeoutException(), 5)))
        assertEquals(FastFailLoadErrorPolicy.MIN_RETRIES, policy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA))
    }

    @Test
    fun `parser errors are not retried`() {
        assertEquals(C.TIME_UNSET, policy.getRetryDelayMsFor(info(ParserException.createForMalformedManifest("bad", null), 1)))
    }
}
