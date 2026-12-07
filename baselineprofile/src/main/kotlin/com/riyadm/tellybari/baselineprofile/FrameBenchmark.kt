package com.riyadm.tellybari.baselineprofile

import android.view.KeyEvent
import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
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
 * Frame timing while driving the TV UI with the D-pad, with the bundled Baseline Profile applied (what users get).
 * Video keeps playing underneath, as in real use.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class FrameBenchmark {

    @get:Rule
    val rule = MacrobenchmarkRule()

    /** Hold Down through the channel sidebar (11k-row lineup). */
    @Test
    fun sidebarScroll() = frames(setup = { device.openChannelList() }) {
        device.holdDown(30)
        device.holdDown(30, up = true)
    }

    /** Move through the programme guide: channels down, programmes right. */
    @Test
    fun guideNavigation() = frames(setup = { device.openGuide() }) {
        device.holdDown(15)
        device.step(6, KeyEvent.KEYCODE_DPAD_RIGHT, pauseMs = 120)
        device.holdDown(15, up = true)
    }

    /** Home rows: down through the rows, right along a row. */
    @Test
    fun homeRows() = frames(setup = { device.openHome() }) {
        device.step(4, KeyEvent.KEYCODE_DPAD_DOWN, pauseMs = 250)
        device.step(8, KeyEvent.KEYCODE_DPAD_RIGHT, pauseMs = 120)
        device.step(4, KeyEvent.KEYCODE_DPAD_UP, pauseMs = 250)
    }

    /** Quick actions panel: open, move through the rows. */
    @Test
    fun quickActions() = frames(setup = {}) {
        device.openQuickActions()
        device.step(8, KeyEvent.KEYCODE_DPAD_DOWN, pauseMs = 120)
        device.step(8, KeyEvent.KEYCODE_DPAD_UP, pauseMs = 120)
        device.pressBack()
    }

    private fun frames(
        setup: androidx.benchmark.macro.MacrobenchmarkScope.() -> Unit,
        measure: androidx.benchmark.macro.MacrobenchmarkScope.() -> Unit,
    ) = rule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        // No startupMode: Macrobenchmark would kill the process after setupBlock. Each iteration restarts the app
        // itself, so every measurement is the first use of that screen in a fresh process.
        startupMode = null,
        iterations = ITERATIONS,
        setupBlock = {
            killProcess()
            pressHome()
            startToPlayer()
            setup()
        },
        measureBlock = measure,
    )

    private companion object {
        const val ITERATIONS = 5
    }
}
