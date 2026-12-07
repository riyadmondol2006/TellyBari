package com.riyadm.tellybari.core.data.playlist

import android.content.Context
import com.riyadm.tellybari.core.data.DataLog
import com.riyadm.tellybari.core.parsing.CategoryOverrides
import com.riyadm.tellybari.core.parsing.CategoryTaxonomy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/**
 * The curated categories of the built-in IPTV-org channels (DECISIONS D42): `assets/channel_categories.tsv`, read once
 * per process on [io] and kept (≈1,500 short rows). The file ships in the APK but is still treated as data: at most
 * [CategoryTaxonomy.MAX_OVERRIDE_BYTES], invalid rows skipped. A missing or unreadable file leaves only
 * [CategoryTaxonomy.fold].
 */
class CuratedCategories(
    private val open: () -> InputStream?,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    /**
     * [version] names the asset content and the fold rules together: the built-in list is imported again when the
     * categories it was imported with have another version.
     */
    data class Loaded(val overrides: CategoryOverrides, val version: String)

    private val mutex = Mutex()

    @Volatile
    private var loaded: Loaded? = null

    suspend fun load(): Loaded = loaded ?: mutex.withLock { loaded ?: withContext(io) { read() }.also { loaded = it } }

    private fun read(): Loaded {
        val bytes = try {
            open()?.use { readAtMost(it, CategoryTaxonomy.MAX_OVERRIDE_BYTES + 1) }
        } catch (e: IOException) {
            DataLog.w("Categories", "curated categories unreadable", e)
            null
        }
        if (bytes == null) return Loaded(CategoryOverrides.EMPTY, "$RULES_VERSION:none")
        if (bytes.size > CategoryTaxonomy.MAX_OVERRIDE_BYTES) {
            DataLog.w("Categories", "curated categories larger than ${CategoryTaxonomy.MAX_OVERRIDE_BYTES} bytes; not used")
            return Loaded(CategoryOverrides.EMPTY, "$RULES_VERSION:too-large")
        }
        val overrides = CategoryTaxonomy.parseOverrides(String(bytes, Charsets.UTF_8))
        if (overrides.skipped > 0) DataLog.w("Categories", "${overrides.skipped} invalid curated category rows skipped")
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hash = digest.take(HASH_BYTES).joinToString("") { "%02x".format(it) }
        return Loaded(overrides, "$RULES_VERSION:$hash")
    }

    private fun readAtMost(input: InputStream, limit: Int): ByteArray {
        val buffer = ByteArray(limit)
        var total = 0
        while (total < limit) {
            val n = input.read(buffer, total, limit - total)
            if (n < 0) break
            total += n
        }
        return buffer.copyOf(total)
    }

    companion object {
        const val ASSET = "channel_categories.tsv"

        /** Bump when [CategoryTaxonomy.fold] changes, so existing installs re-import with the new rule. */
        const val RULES_VERSION = 1
        private const val HASH_BYTES = 8

        fun fromAssets(context: Context, io: CoroutineDispatcher = Dispatchers.IO): CuratedCategories {
            val app = context.applicationContext
            return CuratedCategories({ app.assets.open(ASSET) }, io)
        }

        /** No asset: the built-in channels get [CategoryTaxonomy.fold] only. */
        fun foldOnly(): CuratedCategories = CuratedCategories({ null })
    }
}
