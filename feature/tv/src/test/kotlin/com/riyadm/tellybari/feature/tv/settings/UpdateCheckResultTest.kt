package com.riyadm.tellybari.feature.tv.settings

import com.riyadm.tellybari.core.model.AppUpdate
import com.riyadm.tellybari.core.model.UpdateFailure
import com.riyadm.tellybari.core.model.UpdateState
import org.junit.Assert.assertEquals
import org.junit.Test

/** The line under "Check for updates" (TV review 3, L3): the result stays readable after the toast has gone. */
class UpdateCheckResultTest {
    private val update = AppUpdate("1.0.200", 200, "", "https://example.invalid/a.apk", 1, "https://example.invalid/a.sha256", null, "")

    @Test
    fun upToDate_saysWhenThisRowChecked() {
        assertEquals(UpdateCheckResult.UP_TO_DATE_CHECKED_HERE, updateCheckResult(UpdateState.UpToDate, checkedHere = true, failedHere = false))
        assertEquals(UpdateCheckResult.UP_TO_DATE, updateCheckResult(UpdateState.UpToDate, checkedHere = false, failedHere = false))
    }

    @Test
    fun checking_andFailures() {
        assertEquals(UpdateCheckResult.CHECKING, updateCheckResult(UpdateState.Checking, checkedHere = true, failedHere = false))
        val noNet = UpdateState.Failed(UpdateFailure.NO_NETWORK, update = null)
        assertEquals(UpdateCheckResult.FAILED, updateCheckResult(noNet, checkedHere = false, failedHere = true))
        assertEquals("a failure of another, automatic check", UpdateCheckResult.NONE, updateCheckResult(noNet, checkedHere = false, failedHere = false))
        val downloadFailed = UpdateState.Failed(UpdateFailure.DOWNLOAD_FAILED, update = update)
        assertEquals(UpdateCheckResult.NONE, updateCheckResult(downloadFailed, checkedHere = false, failedHere = true))
    }

    @Test
    fun anAvailableUpdate_leavesItToThePopup() {
        assertEquals(UpdateCheckResult.NONE, updateCheckResult(UpdateState.Available(update), checkedHere = true, failedHere = false))
        assertEquals(UpdateCheckResult.NONE, updateCheckResult(UpdateState.Idle, checkedHere = false, failedHere = false))
    }
}
