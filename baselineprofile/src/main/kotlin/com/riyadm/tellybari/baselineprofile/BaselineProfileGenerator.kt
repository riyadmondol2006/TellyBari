package com.riyadm.tellybari.baselineprofile

import android.view.KeyEvent
import androidx.benchmark.macro.junit4.BaselineProfileRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.riyadm.tellybari.baselineprofile.TvJourneys.back
import com.riyadm.tellybari.baselineprofile.TvJourneys.holdDown
import com.riyadm.tellybari.baselineprofile.TvJourneys.openChannelList
import com.riyadm.tellybari.baselineprofile.TvJourneys.openGuide
import com.riyadm.tellybari.baselineprofile.TvJourneys.openHome
import com.riyadm.tellybari.baselineprofile.TvJourneys.openQuickActions
import com.riyadm.tellybari.baselineprofile.TvJourneys.startToPlayer
import com.riyadm.tellybari.baselineprofile.TvJourneys.step
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Generates the app's Baseline Profile on a TV device / emulator (the TV interface is the primary target):
 * cold start to live video, channel list + scrolling, zapping, quick actions, the guide and Home.
 *
 * The app must already have its channel list (open it once first), so start-up follows the normal cached path.
 * Run: see docs/performance.md.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class BaselineProfileGenerator {

    @get:Rule
    val rule = BaselineProfileRule()

    /** Cold start to live video only: also the start-up profile R8 uses to lay out the primary dex file. */
    @Test
    fun startup() = rule.collect(
        packageName = TARGET_PACKAGE,
        includeInStartupProfile = true,
        maxIterations = 3,
        stableIterations = 2,
    ) {
        pressHome()
        startToPlayer()
    }

    /** Everything a viewer does with the remote after start-up. */
    @Test
    fun journeys() = rule.collect(
        packageName = TARGET_PACKAGE,
        includeInStartupProfile = false,
        maxIterations = 3,
        stableIterations = 2,
    ) {
        pressHome()
        startToPlayer()

        // Channel list: open, hold Down through the 11k rows, page back up.
        device.openChannelList()
        device.holdDown(40)
        device.holdDown(20, up = true)
        device.back()

        // Zapping in full screen.
        device.step(3, KeyEvent.KEYCODE_DPAD_UP, pauseMs = 1_500)
        device.step(2, KeyEvent.KEYCODE_DPAD_DOWN, pauseMs = 1_500)

        // Quick actions: move through the rows, close.
        device.openQuickActions()
        device.step(8, KeyEvent.KEYCODE_DPAD_DOWN, pauseMs = 150)
        device.back()

        // Program guide: move through channels and programmes.
        device.openGuide()
        device.holdDown(15)
        device.step(6, KeyEvent.KEYCODE_DPAD_RIGHT, pauseMs = 150)
        device.back()

        // Home rows.
        device.openHome()
        device.step(4, KeyEvent.KEYCODE_DPAD_DOWN, pauseMs = 300)
        device.step(6, KeyEvent.KEYCODE_DPAD_RIGHT, pauseMs = 150)
        device.back()
    }
}
