package com.riyadm.tellybari.core.parsing

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.io.Reader

/**
 * Timing tests. They print what they measured on the machine running the tests (plain JVM) and only assert
 * correctness — no timing thresholds are asserted, because numbers depend entirely on the host.
 */
class ParsingPerformanceTest {

    /** Generates a 20,000-entry playlist on the fly, shaped like IPTV-org entries, without holding it in memory. */
    private class SyntheticPlaylistReader(private val entries: Int) : Reader() {
        private var index = -1
        private var current = "#EXTM3U x-tvg-url=\"https://epg.example/guide.xml.gz\"\r\n"
        private var pos = 0

        private fun nextChunk(): Boolean {
            index++
            if (index >= entries) return false
            val country = COUNTRIES[index % COUNTRIES.size]
            val feed = if (index % 10 == 0) "HD" else "SD"
            current = "#EXTINF:-1 tvg-id=\"Channel$index.$country@$feed\" tvg-logo=\"https://i.example/$index.png\" " +
                "group-title=\"${GROUPS[index % GROUPS.size]}\",Channel $index ${NAMES[index % NAMES.size]} (720p)\r\n" +
                "https://stream$index.example/live/$index/index.m3u8\r\n"
            pos = 0
            return true
        }

        override fun read(cbuf: CharArray, off: Int, len: Int): Int {
            if (pos >= current.length && !nextChunk()) return -1
            val n = minOf(len, current.length - pos)
            current.toCharArray(cbuf, off, pos, pos + n)
            pos += n
            return n
        }

        override fun close() = Unit

        companion object {
            val COUNTRIES = listOf("us", "uk", "bd", "in", "fr", "de", "br", "ru")
            val GROUPS = listOf("News", "Animation;Kids", "Undefined", "General", "Sports")
            val NAMES = listOf("News", "সময় টিভি", "Télé", "Sport", "Kids")
        }
    }

    @Test
    fun parseAndAssemble20kSyntheticEntries() {
        repeat(2) { warmup -> runSynthetic(print = warmup == 1) }
    }

    private fun runSynthetic(print: Boolean) {
        val assembler = PlaylistAssembler()
        val start = System.nanoTime()
        val result = M3uParser().parse(SyntheticPlaylistReader(20_000)) { assembler.add(it) }
        val parsed = System.nanoTime()
        val playlist = assembler.build()
        val built = System.nanoTime()
        assertEquals(20_000, result.stats.entries)
        assertEquals(20_000, playlist.channels.size)
        if (print) {
            println(
                "[JVM measurement] 20,000 synthetic entries: parse ${(parsed - start) / 1_000_000} ms, " +
                    "group/assemble ${(built - parsed) / 1_000_000} ms (second run, after one warm-up run)",
            )
        }
    }

    @Test
    fun foldThroughput() {
        val names = List(20_000) { "Channel $it Télé-Québec সময় টিভি (720p)" }
        val start = System.nanoTime()
        var total = 0
        for (n in names) total += SearchText.fold(n).length
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(true, total > 0)
        println("[JVM measurement] SearchText.fold over 20,000 names: $ms ms (first run, includes JIT warm-up)")
    }

    /**
     * Parses a real downloaded playlist when TELLYBARI_REAL_M3U points at one (e.g. a fresh copy of
     * https://iptv-org.github.io/iptv/index.m3u). Skipped otherwise.
     */
    @Test
    fun realPlaylistIfProvided() {
        val path = System.getenv("TELLYBARI_REAL_M3U")
        assumeTrue("TELLYBARI_REAL_M3U not set", path != null && File(path).isFile)
        val file = File(path!!)
        repeat(2) { run ->
            val assembler = PlaylistAssembler()
            val start = System.nanoTime()
            val result = file.bufferedReader(Charsets.UTF_8).use { M3uParser().parse(it) { e -> assembler.add(e) } }
            val parsed = System.nanoTime()
            val playlist = assembler.build()
            val built = System.nanoTime()
            if (run == 1) {
                val s = result.stats
                println(
                    "[JVM measurement] real playlist ${file.length()} bytes: entries=${s.entries} malformed=${s.malformed} " +
                        "unsupported=${s.unsupportedSchemes} channels=${playlist.channels.size} " +
                        "duplicateUrls=${playlist.duplicateUrls} unnamed=${playlist.unnamed} " +
                        "multiStreamChannels=${playlist.channels.count { it.streams.size > 1 }} " +
                        "parse=${(parsed - start) / 1_000_000} ms assemble=${(built - parsed) / 1_000_000} ms",
                )
            }
        }
    }
}
