package com.riyadm.tellybari.core.designsystem.screenshot

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.github.takahirom.roborazzi.captureRoboImage
import com.riyadm.tellybari.core.designsystem.preview.TellyGallery
import com.riyadm.tellybari.core.designsystem.preview.TellyPreviewSurface
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the component gallery to PNG (Robolectric native graphics + Roborazzi) as visual baselines.
 *
 *   ./gradlew :core:designsystem:testDebugUnitTest -Proborazzi.record=true   # write src/test/screenshots/
 *   ./gradlew :core:designsystem:testDebugUnitTest -Proborazzi.verify=true   # compare against them
 *
 * Reduced motion is on so renders are deterministic (no in-flight animations; looping indicators static).
 * "Focused" samples use a fake focus interaction so several focus states are visible in one image.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = DesignSystemScreenshotTest.TV)
class DesignSystemScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private fun capture(
        name: String,
        tv: Boolean,
        settings: AppSettings = Deterministic,
        content: @Composable () -> Unit,
    ) {
        compose.setContent {
            TellyPreviewSurface(Modifier.testTag(TAG), isTv = tv, settings = settings) { content() }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(TAG).captureRoboImage("src/test/screenshots/${name}_${if (tv) "tv" else "phone"}.png")
    }

    @Test fun brand_tv() = capture("brand", tv = true) { TellyGallery.Brand() }

    @Test fun badges_tv() = capture("badges", tv = true) { TellyGallery.Badges() }

    @Test fun buttons_tv() = capture("buttons", tv = true) { TellyGallery.Buttons() }

    @Test fun chips_tv() = capture("chips", tv = true) { TellyGallery.Chips() }

    @Test fun listRows_tv() = capture("list_rows", tv = true) { TellyGallery.ListRows() }

    @Test fun cards_tv() = capture("cards", tv = true) { TellyGallery.Cards() }

    @Test fun logos_tv() = capture("channel_logos", tv = true) { TellyGallery.Logos() }

    @Test fun headers_tv() = capture("section_headers", tv = true) { TellyGallery.Headers() }

    @Test fun feedback_tv() = capture("loading_error", tv = true) { TellyGallery.Feedback() }

    @Test fun scrim_tv() = capture("video_scrim", tv = true) { TellyGallery.ScrimOverVideo() }

    @Test fun icons_tv() = capture("icons", tv = true) { TellyGallery.Icons() }

    @Test
    fun listRowsSimpleMode_tv() = capture(
        "list_rows_simple_mode_high_contrast",
        tv = true,
        settings = Deterministic.copy(simpleMode = true),
    ) { TellyGallery.ListRows() }

    @Test
    fun buttonsTrueBlack_tv() = capture(
        "buttons_true_black",
        tv = true,
        settings = Deterministic.copy(theme = ThemeMode.TRUE_BLACK),
    ) { TellyGallery.Buttons() }

    @Config(qualifiers = PHONE)
    @Test fun badges_phone() = capture("badges", tv = false) { TellyGallery.Badges() }

    @Config(qualifiers = PHONE)
    @Test fun buttons_phone() = capture("buttons", tv = false) { TellyGallery.Buttons() }

    @Config(qualifiers = PHONE)
    @Test fun chips_phone() = capture("chips", tv = false) { TellyGallery.Chips() }

    @Config(qualifiers = PHONE)
    @Test fun listRows_phone() = capture("list_rows", tv = false) { TellyGallery.ListRows() }

    @Config(qualifiers = PHONE)
    @Test fun cards_phone() = capture("cards", tv = false) { TellyGallery.Cards() }

    @Config(qualifiers = PHONE)
    @Test fun logos_phone() = capture("channel_logos", tv = false) { TellyGallery.Logos() }

    @Config(qualifiers = PHONE)
    @Test fun feedback_phone() = capture("loading_error", tv = false) { TellyGallery.Feedback() }

    @Config(qualifiers = PHONE)
    @Test fun scrim_phone() = capture("video_scrim", tv = false) { TellyGallery.ScrimOverVideo() }

    @Config(qualifiers = PHONE)
    @Test fun brand_phone() = capture("brand", tv = false) { TellyGallery.Brand() }

    companion object {
        const val TV = "w960dp-h1600dp-television-xhdpi"
        const val PHONE = "w411dp-h1600dp-xhdpi"
        private const val TAG = "screenshot"
        private val Deterministic = AppSettings(motion = MotionPreference.REDUCED)
    }
}
