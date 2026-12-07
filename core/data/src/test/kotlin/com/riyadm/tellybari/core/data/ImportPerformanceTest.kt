package com.riyadm.tellybari.core.data

import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.RefreshResult
import com.riyadm.tellybari.core.model.SortMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.File

/**
 * Timing tests. They print what was measured — on the JVM under Robolectric with its native SQLite, on whatever
 * machine runs the tests — and assert only correctness. No timing thresholds: numbers depend on the host and say
 * little about a real Android TV box.
 */
@RunWith(RobolectricTestRunner::class)
class ImportPerformanceTest {
    private val env = TestEnv()

    @After
    fun tearDown() = env.close()

    private fun syntheticPlaylist(count: Int): String {
        val countries = listOf("us", "uk", "bd", "in", "fr", "de", "br", "ru", "es", "it")
        val groups = listOf("News", "Animation;Kids", "Undefined", "General", "Sports", "Movies;Entertainment")
        val words = listOf("News", "সময় টিভি", "Télé", "Sport", "Kids", "Cinema", "Music", "Life")
        return m3u(
            List(count) { i ->
                val feed = if (i % 10 == 0) "HD" else "SD"
                E(
                    tvgId = "Channel$i.${countries[i % countries.size]}@$feed",
                    name = "Channel $i ${words[i % words.size]} (720p)",
                    url = "https://stream$i.example/live/$i/index.m3u8",
                    group = groups[i % groups.size],
                )
            },
            epgUrl = "https://epg.example/guide.xml.gz",
        )
    }

    private inline fun <T> timed(block: () -> T): Pair<T, Long> {
        val start = System.nanoTime()
        val value = block()
        return value to (System.nanoTime() - start) / 1_000_000
    }

    @Test
    fun import20kChannelsThenSearchAndLineup() = runBlocking {
        val body = syntheticPlaylist(20_000)
        env.server.enqueue(ok(body))
        val (first, firstMs) = timed { runBlocking { env.playlists.refresh() } }
        assertEquals(RefreshResult.Updated(20_000), first)

        // Second import of changed content: every row exists, so this is the update path.
        env.server.enqueue(ok(body.replace("(720p)", "(1080p)")))
        val (second, secondMs) = timed { runBlocking { env.playlists.refresh(force = true) } }
        assertEquals(RefreshResult.Updated(20_000), second)

        val (lineup, lineupMs) = timed { runBlocking { env.channels.observeLineup(ChannelFilter.All, SortMode.NUMBER).first() } }
        assertEquals(20_000, lineup.size)
        val (byName, nameMs) = timed { runBlocking { env.channels.observeLineup(ChannelFilter.All, SortMode.NAME).first() } }
        assertEquals(20_000, byName.size)
        val (kids, kidsMs) = timed { runBlocking { env.channels.observeLineup(ChannelFilter.Category("kids"), SortMode.NUMBER).first() } }
        assertTrue(kids.isNotEmpty())

        val searches = listOf("news", "channel 1999", "সময়", "tele", "12345", "bangladesh", "zzzz")
        val timings = searches.map { q ->
            // Run each query twice; report the second (warm) run.
            runBlocking { env.channels.search(q).first() }
            val (results, ms) = timed { runBlocking { env.channels.search(q).first() } }
            "\"$q\"=${results.size} results/$ms ms"
        }
        println(
            "[JVM/Robolectric measurement] 20,000 synthetic channels: first import (download from local MockWebServer + " +
                "parse + merge) $firstMs ms; re-import with every row changed $secondMs ms; lineup ALL by number $lineupMs ms; " +
                "by name $nameMs ms; category filter $kidsMs ms (${kids.size} rows)",
        )
        println("[JVM/Robolectric measurement] search (limit 200, warm): ${timings.joinToString("; ")}")
        println("[JVM/Robolectric measurement] FTS4 comparison on the same rows: ${measureFts4(searches)}")
    }

    /**
     * Comparison only (not used by the app): the same token-prefix search through an FTS4 index built from
     * channels.search_text, so the LIKE-scan choice is backed by numbers.
     */
    private fun measureFts4(queries: List<String>): String {
        val db = env.db.openHelper.writableDatabase
        return try {
            val (_, buildMs) = timed {
                db.execSQL("CREATE VIRTUAL TABLE fts_cmp USING fts4(search_text, tokenize=unicode61)")
                db.execSQL("INSERT INTO fts_cmp(docid, search_text) SELECT id, search_text FROM channels")
            }
            val parts = queries.map { raw ->
                val q = com.riyadm.tellybari.core.parsing.SearchQuery(raw)
                val match = q.tokens.joinToString(" ") { "\"" + it.replace("\"", "") + "\"*" }
                if (match.isEmpty()) return@map "\"$raw\"=n/a"
                val sql = "SELECT c.id FROM fts_cmp JOIN channels c ON c.id = fts_cmp.docid WHERE fts_cmp MATCH ? ORDER BY c.number LIMIT 200"
                db.query(sql, arrayOf<Any>(match)).use { it.count }
                val (count, ms) = timed { db.query(sql, arrayOf<Any>(match)).use { it.count } }
                "\"$raw\"=$count results/$ms ms"
            }
            "index build $buildMs ms; " + parts.joinToString("; ")
        } catch (e: Exception) {
            "FTS4 not available in this SQLite build (${e.javaClass.simpleName})"
        } finally {
            runCatching { db.execSQL("DROP TABLE IF EXISTS fts_cmp") }
        }
    }

    /**
     * Imports a real downloaded playlist (TELLYBARI_REAL_M3U) and optionally a real guide (TELLYBARI_REAL_EPG, the
     * .xml.gz file as downloaded). Skipped when the variables are not set.
     */
    @Test
    fun realPlaylistAndGuideIfProvided() = runBlocking {
        val m3uPath = System.getenv("TELLYBARI_REAL_M3U")
        assumeTrue("TELLYBARI_REAL_M3U not set", m3uPath != null && File(m3uPath).isFile)
        val m3uFile = File(m3uPath!!)
        val bytes = m3uFile.readBytes()
        env.server.enqueue(okBytes(bytes))
        val (result, importMs) = timed { runBlocking { env.playlists.refresh() } }
        val count = (result as RefreshResult.Updated).itemCount
        val sources = env.epg.observeSources().first().map { it.url }
        val search = listOf("news", "bbc", "somoy", "al jazeera").associateWith { q ->
            runBlocking { env.channels.search(q).first() }
            timed { runBlocking { env.channels.search(q).first().size } }
        }
        println(
            "[JVM/Robolectric measurement] real playlist ${bytes.size} bytes -> $count channels; import $importMs ms; " +
                "guide sources from header: $sources; search warm: " +
                search.entries.joinToString { (q, r) -> "\"$q\"=${r.first}/${r.second} ms" },
        )

        val epgPath = System.getenv("TELLYBARI_REAL_EPG") ?: return@runBlocking
        val epgFile = File(epgPath)
        if (!epgFile.isFile) return@runBlocking
        // Guide times are absolute; put "now" at the guide's own date so the storage window overlaps it.
        val guideDay = System.getenv("TELLYBARI_REAL_EPG_NOW")?.let { java.time.Instant.parse(it).toEpochMilli() }
        if (guideDay != null) env.clock.now = guideDay
        val epgSource = env.epg.observeSources().first().first()
        env.db.sourceDao().updateEpg(env.db.sourceDao().epgSources().first().copy(url = env.url("/guide.xml.gz")))
        env.server.enqueue(okBytes(epgFile.readBytes()))
        val (epgResult, epgMs) = timed { runBlocking { env.epg.refresh() } }
        val stats = env.epg.lastImportStats.singleOrNull()
        println(
            "[JVM/Robolectric measurement] real guide (header source ${epgSource.url}) ${epgFile.length()} bytes on the wire, " +
                "${stats?.decodedBytes} bytes XML: result=$epgResult in $epgMs ms (download from local server + gunzip + " +
                "parse + match + store); xmltv channels=${stats?.xmltv?.channels} programmes delivered=${stats?.xmltv?.programmes} " +
                "filtered=${stats?.xmltv?.filtered} invalid=${stats?.xmltv?.invalid}; our channels with guide data=" +
                "${stats?.matchedChannels}; rows stored=${stats?.stored}",
        )
    }
}
