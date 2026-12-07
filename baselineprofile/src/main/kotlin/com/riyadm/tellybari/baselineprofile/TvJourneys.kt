package com.riyadm.tellybari.baselineprofile

import android.os.SystemClock
import androidx.benchmark.macro.MacrobenchmarkScope
import androidx.test.uiautomator.By
import androidx.test.uiautomator.BySelector
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until

/** Package of the app under test (release-like builds have no applicationId suffix). */
const val TARGET_PACKAGE = "com.riyadm.tellybari"

/**
 * Remote-control journeys through the TV interface, shared by the Baseline Profile generator and the benchmarks.
 * Only D-pad / OK / Back are used, exactly like a viewer with a basic remote. Texts are the English UI strings
 * (the test device runs in English).
 */
object TvJourneys {
    private const val UI_TIMEOUT_MS = 10_000L

    /** Delay between presses while "holding" a D-pad key: roughly Android's key-repeat rate (~20/s). */
    private const val HOLD_REPEAT_MS = 50L

    /** Cold/warm start until the player is on screen (the splash stays up only while the local cache is read). */
    fun MacrobenchmarkScope.startToPlayer() {
        try {
            startActivityAndWait()
        } catch (e: IllegalStateException) {
            // Seen on a heavily loaded emulator: the launch raced with the process started for the profile-installer
            // broadcast and the check found no process. One retry.
            SystemClock.sleep(3_000)
            startActivityAndWait()
        }
        device.waitForPackage()
        // Let the start-up channel connect (and its banner appear), so later steps start from the live player.
        SystemClock.sleep(3_000)
    }

    fun UiDevice.waitForPackage() {
        wait(Until.hasObject(By.pkg(TARGET_PACKAGE).depth(0)), UI_TIMEOUT_MS)
    }

    /** D-pad Left from full screen: the channel sidebar opens on the playing channel. */
    fun UiDevice.openChannelList() {
        pressDPadLeft()
        waitFor(By.textEndsWith(" channels"))
        SystemClock.sleep(500)
    }

    /** Holds D-pad Down (or Up) for [presses] key repeats. */
    fun UiDevice.holdDown(presses: Int, up: Boolean = false) {
        repeat(presses) {
            if (up) pressDPadUp() else pressDPadDown()
            SystemClock.sleep(HOLD_REPEAT_MS)
        }
        waitForIdle()
    }

    /** Steps through a list one item at a time, as a viewer reading the rows would. */
    fun UiDevice.step(presses: Int, keyCode: Int, pauseMs: Long = 200) {
        repeat(presses) {
            pressKeyCode(keyCode)
            SystemClock.sleep(pauseMs)
        }
        waitForIdle()
    }

    /** D-pad Right from full screen: quick actions ("Options"). */
    fun UiDevice.openQuickActions() {
        pressDPadRight()
        waitFor(By.text("Options"))
        SystemClock.sleep(400)
    }

    /**
     * Opens a quick-action row by its label: moves the focus down from the top until that row is focused, then OK.
     * The panel remembers the last focused row, so the search starts at the top. On a slow device the accessibility
     * tree lags behind key handling, so every press waits until the focus is seen to move before the next one.
     */
    fun UiDevice.chooseQuickAction(label: String) {
        repeat(16) {
            pressDPadUp()
            SystemClock.sleep(60)
        }
        var current = waitForStableFocus()
        val seen = ArrayList<String>()
        repeat(20) {
            seen += current.joinToString("/")
            if (label in current) {
                pressDPadCenter()
                return
            }
            pressDPadDown()
            current = waitForFocusChange(current)
        }
        error("Quick action \"$label\" not reached; focused rows seen: $seen")
    }

    /** Texts inside the focused element. */
    private fun UiDevice.focusedTexts(): List<String> =
        findObject(By.focused(true))?.findObjects(By.textContains(""))?.mapNotNull { it.text }.orEmpty()

    private fun UiDevice.waitForFocusChange(previous: List<String>, timeoutMs: Long = 3_000): List<String> {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var now: List<String>
        do {
            SystemClock.sleep(100)
            now = focusedTexts()
        } while (now == previous && SystemClock.uptimeMillis() < deadline)
        return now
    }

    /** Waits until the focused element has stayed the same for a second (queued key presses are done). */
    private fun UiDevice.waitForStableFocus(timeoutMs: Long = 6_000): List<String> {
        val deadline = SystemClock.uptimeMillis() + timeoutMs
        var last = focusedTexts()
        var stableSince = SystemClock.uptimeMillis()
        while (SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(150)
            val now = focusedTexts()
            if (now != last) {
                last = now
                stableSince = SystemClock.uptimeMillis()
            } else if (SystemClock.uptimeMillis() - stableSince >= 1_000) {
                break
            }
        }
        return last
    }

    /** Quick actions → Program guide. */
    fun UiDevice.openGuide() {
        openQuickActions()
        chooseQuickAction("Program guide")
        SystemClock.sleep(1_500)
        waitForIdle()
    }

    /** Quick actions → Home. */
    fun UiDevice.openHome() {
        openQuickActions()
        chooseQuickAction("Home")
        SystemClock.sleep(1_500)
        waitForIdle()
    }

    fun UiDevice.back() {
        pressBack()
        SystemClock.sleep(400)
    }

    private fun UiDevice.waitFor(selector: BySelector) {
        wait(Until.hasObject(selector), UI_TIMEOUT_MS)
    }
}
