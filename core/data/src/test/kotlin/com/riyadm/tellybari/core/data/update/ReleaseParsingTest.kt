package com.riyadm.tellybari.core.data.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseParsingTest {
    private fun release(
        tag: String = "v1.0.80",
        assets: List<GitHubAsset> = listOf(
            GitHubAsset("TellyBari-1.0.80.apk", 3_400_000, "https://github.com/o/r/releases/download/v1.0.80/TellyBari-1.0.80.apk"),
            GitHubAsset("TellyBari-1.0.80.apk.sha256", 90, "https://github.com/o/r/releases/download/v1.0.80/TellyBari-1.0.80.apk.sha256"),
        ),
        draft: Boolean = false,
        prerelease: Boolean = false,
        body: String = "## What's new\n- Faster channel list\n- Bigger text\n\n**Full Changelog**: https://x",
    ) = GitHubRelease(tagName = tag, body = body, draft = draft, prerelease = prerelease, htmlUrl = "https://github.com/o/r/releases/tag/$tag", assets = assets)

    @Test
    fun parsesVersionCodeFromTag_andFindsApkAndChecksum() {
        val u = GitHubUpdateRepository.parseRelease(release())
        assertNotNull(u)
        assertEquals(80, u!!.versionCode)
        assertEquals("1.0.80", u.versionName)
        assertEquals(3_400_000, u.apkSizeBytes)
        assertEquals(true, u.sha256Url.endsWith(".apk.sha256"))
    }

    @Test
    fun notesAreCleanedOfMarkdownNoise() {
        val notes = GitHubUpdateRepository.parseRelease(release())!!.notes
        assertEquals("What's new\nFaster channel list\nBigger text", notes)
    }

    @Test
    fun rejectsReleasesWithoutChecksumOrApk_badTags_drafts_prereleases_andNonHttps() {
        assertNull(GitHubUpdateRepository.parseRelease(release(assets = release().assets.take(1))))
        assertNull(GitHubUpdateRepository.parseRelease(release(assets = release().assets.drop(1))))
        assertNull(GitHubUpdateRepository.parseRelease(release(tag = "nightly")))
        assertNull(GitHubUpdateRepository.parseRelease(release(tag = "v1.0.0-rc.1")))
        assertNull(GitHubUpdateRepository.parseRelease(release(draft = true)))
        assertNull(GitHubUpdateRepository.parseRelease(release(prerelease = true)))
        val http = release().assets.map { it.copy(url = it.url.replace("https://", "http://")) }
        assertNull(GitHubUpdateRepository.parseRelease(release(assets = http)))
    }

    @Test
    fun longNotesAreCapped() {
        val notes = GitHubUpdateRepository.parseRelease(release(body = "x".repeat(5_000)))!!.notes
        assertFalse(notes.length > 600)
    }

    private val goodSha = "a".repeat(64)

    @Test
    fun manifestBuildsDownloadUrlsAndCarriesTheChecksum() {
        val u = GitHubUpdateRepository.parseManifest(
            UpdateManifest("1.0.95", 95, "TellyBari-1.0.95.apk", goodSha, 3_300_000, "- Bigger text"), "o/r",
        )!!
        assertEquals(95, u.versionCode)
        assertEquals("https://github.com/o/r/releases/download/v1.0.95/TellyBari-1.0.95.apk", u.apkUrl)
        assertEquals(goodSha, u.sha256)
        assertEquals("Bigger text", u.notes)
    }

    @Test
    fun manifestPicksBengaliNotesForBengaliViewers() {
        val m = UpdateManifest("1.0.95", 95, "TellyBari-1.0.95.apk", goodSha, 3_300_000, "- Bigger text", "- বড় লেখা")
        assertEquals("বড় লেখা", GitHubUpdateRepository.parseManifest(m, "o/r", "bn")!!.notes)
        assertEquals("Bigger text", GitHubUpdateRepository.parseManifest(m, "o/r", "en")!!.notes)
        val englishOnly = m.copy(notesBn = null)
        assertEquals("Bigger text", GitHubUpdateRepository.parseManifest(englishOnly, "o/r", "bn")!!.notes)
        assertEquals("", GitHubUpdateRepository.parseManifest(m.copy(notes = null, notesBn = null), "o/r", "en")!!.notes)
    }

    @Test
    fun manifestRejectsInconsistentOrUnsafeValues() {
        fun parse(m: UpdateManifest) = GitHubUpdateRepository.parseManifest(m, "o/r")
        assertNull(parse(UpdateManifest("1.0.95", 96, "TellyBari-1.0.95.apk", goodSha)))            // code mismatch
        assertNull(parse(UpdateManifest("1.0.95", 95, "../evil.apk", goodSha)))                       // path in name
        assertNull(parse(UpdateManifest("1.0.95", 95, "TellyBari-1.0.95.apk", "nothex")))            // bad checksum
        assertNull(parse(UpdateManifest("nightly", 95, "TellyBari-1.0.95.apk", goodSha)))            // bad version
    }
}
