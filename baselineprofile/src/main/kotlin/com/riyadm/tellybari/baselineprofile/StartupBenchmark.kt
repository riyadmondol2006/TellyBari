package com.riyadm.tellybari.baselineprofile

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.LargeTest
import com.riyadm.tellybari.baselineprofile.TvJourneys.waitForPackage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Cached-launch start-up: time to the first frame after the splash (timeToInitialDisplay). The splash stays only while
 * the local channel cache is read, so this covers process start, DI, Room open and the first Compose frame.
 *
 * - `none`: no ahead-of-time compilation at all (JIT only, worst case right after install without profiles).
 * - `profile`: what users get from a store / sideload install once the bundled Baseline Profile is applied.
 */
@RunWith(AndroidJUnit4::class)
@LargeTest
class StartupBenchmark {

    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test fun coldNone() = startup(StartupMode.COLD, CompilationMode.None())

    @Test fun coldProfile() = startup(StartupMode.COLD, CompilationMode.Partial(BaselineProfileMode.Require))

    @Test fun warmNone() = startup(StartupMode.WARM, CompilationMode.None())

    @Test fun warmProfile() = startup(StartupMode.WARM, CompilationMode.Partial(BaselineProfileMode.Require))

    private fun startup(mode: StartupMode, compilation: CompilationMode) = rule.measureRepeated(
        packageName = TARGET_PACKAGE,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = compilation,
        startupMode = mode,
        iterations = ITERATIONS,
        setupBlock = { pressHome() },
    ) {
        startActivityAndWait()
        device.waitForPackage()
    }

    private companion object {
        const val ITERATIONS = 10
    }
}
