package com.riyadm.tellybari.feature.mobile.screenshot

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.model.StartupBehavior
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * D42 on phones: no category entry point while Settings › Channels › "Channel categories" is off (the default); with
 * it on, the Categories chip, Home's "Browse by category" and channel info's categories come back. Also D39 on phones:
 * picking a channel in the guide keeps the list channel changes go through when that list has the channel.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], application = TestApp::class, qualifiers = ScreenshotHarness.PHONE)
class CategoriesPhoneTest : ScreenshotHarness() {

    private fun openChannelInfo() {
        compose.onRoot().performTouchInput { this.click(Offset(centerX, 100.dp.toPx())) }
        settle()
        clickDescribed("More options")
        clickRow("Channel info")
    }

    @Test
    fun categoriesOff_noCategoryEntryPoints() {
        launch(graph(settings = Deterministic.copy(startupBehavior = StartupBehavior.HOME)))
        compose.onNode(hasText("Browse by country")).assertExists()
        compose.onNode(hasText("Browse by category")).assertDoesNotExist()

        openTab("Channels")
        compose.onNode(hasText("Countries")).assertExists()
        compose.onNode(hasText("Categories")).assertDoesNotExist()
    }

    @Test
    fun categoriesOff_channelInfoHasNoCategories() {
        launch(graph())
        openChannelInfo()
        compose.onAllNodes(hasText("Languages")).onFirst().assertExists()
        // Neither the Live TV list's chip nor a line in the sheet.
        compose.onAllNodes(hasText("Categories")).assertCountEquals(0)
    }

    @Test
    fun categoriesOn_channelInfoNamesThem() {
        launch(graph(settings = Deterministic.copy(showCategories = true)))
        openChannelInfo()
        // The Live TV list's chip and the sheet's line.
        compose.onAllNodes(hasText("Categories")).assertCountEquals(2)
        compose.onNode(hasText("News")).assertExists()
    }

    @Test
    fun categoriesOn_entryPointsInDisplayOrder() {
        launch(graph(settings = Deterministic.copy(startupBehavior = StartupBehavior.HOME, showCategories = true)))
        compose.onNode(hasText("Browse by category")).assertExists()

        openTab("Channels")
        clickRow("Categories") // scrolls the chip row to it
        captureScreen("category_picker_phone")
    }

    @Test
    fun guidePick_keepsTheListChannelChangesGoThrough_whenItHasTheChannel() {
        launch(graph())
        compose.onNode(hasText("All channels") and isSelected()).assertExists()
        // The guide opens on Favorites (1, 4, 9); All channels has channel 4 too, so it stays the list.
        openTab("Guide")
        compose.onAllNodes(hasText("Demo Music Hits", substring = true)).onFirst().performClick()
        settle()
        // Live TV now plays 4 and lists its neighbours in All channels (3 is not a favourite).
        compose.onNode(hasText("Demo Kids Fun")).assertExists()
        // The Channels tab shows the list channel changes go through (the shared WatchViewModel's list).
        openTab("Channels")
        compose.onNode(hasText("All channels") and isSelected()).assertExists()
        compose.onNode(hasText("Favorites") and isSelected()).assertDoesNotExist()
    }
}
