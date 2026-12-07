package com.riyadm.tellybari.core.data

import com.riyadm.tellybari.core.data.net.DownloadLimits
import com.riyadm.tellybari.core.data.net.DownloadOutcome
import com.riyadm.tellybari.core.data.net.HttpClients
import com.riyadm.tellybari.core.data.net.MetadataDownloader
import com.riyadm.tellybari.core.model.RefreshFailure
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test

/** Redirect rules, using a stub interceptor (no network, no TLS needed). */
class MetadataDownloaderTest {
    private val requested = mutableListOf<String>()

    private fun downloader(routes: Map<String, Pair<Int, String?>>): MetadataDownloader {
        val stub = Interceptor { chain ->
            val url = chain.request().url.toString()
            requested += url
            val (code, location) = routes[url] ?: (404 to null)
            Response.Builder()
                .request(chain.request())
                .protocol(Protocol.HTTP_1_1)
                .code(code)
                .message("stub")
                .apply { if (location != null) header("Location", location) }
                .body(if (code == 200) "#EXTM3U\n".toResponseBody() else "".toResponseBody())
                .build()
        }
        val client = HttpClients.create().newBuilder().addInterceptor(stub).build()
        return MetadataDownloader(client, Dispatchers.IO)
    }

    private fun fetch(d: MetadataDownloader, url: String) = runBlocking {
        d.download(url, null, null, DownloadLimits(maxBytes = 1024)) { it.readBytes().size }
    }

    @Test
    fun httpsToHttpRedirectIsRefused() {
        val d = downloader(mapOf("https://secure.example/list.m3u" to (302 to "http://plain.example/list.m3u")))
        val outcome = fetch(d, "https://secure.example/list.m3u") as DownloadOutcome.Failed
        assertEquals(RefreshFailure.HTTP_ERROR, outcome.reason)
        assertEquals("refused https to http redirect", outcome.detail)
        assertEquals(listOf("https://secure.example/list.m3u"), requested)
    }

    @Test
    fun httpToHttpsUpgradeAndRelativeRedirectsAreFollowed() {
        val d = downloader(
            mapOf(
                "http://plain.example/list.m3u" to (301 to "https://secure.example/list.m3u"),
                "https://secure.example/list.m3u" to (307 to "/v2/list.m3u"),
                "https://secure.example/v2/list.m3u" to (200 to null),
            ),
        )
        val outcome = fetch(d, "http://plain.example/list.m3u") as DownloadOutcome.Success
        assertEquals(8, outcome.value)
        assertEquals(3, requested.size)
    }

    @Test
    fun nonHttpUrlsAndRedirectTargetsAreRefused() {
        val d = downloader(mapOf("https://a.example/x" to (302 to "file:///etc/passwd")))
        assertEquals(RefreshFailure.HTTP_ERROR, (fetch(d, "file:///etc/passwd") as DownloadOutcome.Failed).reason)
        assertEquals(RefreshFailure.HTTP_ERROR, (fetch(d, "https://a.example/x") as DownloadOutcome.Failed).reason)
        assertEquals(listOf("https://a.example/x"), requested)
    }
}
