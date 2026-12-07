package com.riyadm.tellybari.feature.tv.sidebar

import androidx.activity.OnBackPressedDispatcher
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.Channel
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.FavoriteGroup
import com.riyadm.tellybari.core.model.MotionPreference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * H1 (TV review 2): focus is never left nowhere when rows leave the channel list. Robolectric + Compose focus, at the
 * 1080p TV canvas.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h540dp-television-xhdpi")
class ChannelSidebarFocusTest {
    @get:Rule
    val compose = createComposeRule()

    private fun ch(id: Long, name: String) = Channel(
        id = id, key = "k$id", number = 100 + id.toInt(), name = name, categories = emptyList(), countryCode = "BD",
        languages = emptyList(), isFavorite = true, streamCount = 1,
    )

    private var lineup by mutableStateOf(emptyList<Channel>())
    private var showCategories by mutableStateOf(false)
    private var backDispatcher: OnBackPressedDispatcher? = null
    private val searches = mutableListOf<SidebarSearchOrigin>()

    private fun show(
        initial: List<Channel>,
        focusId: Long,
        startInFilters: Boolean = false,
        returnFromSearch: SidebarSearchOrigin? = null,
    ) {
        lineup = initial
        compose.setContent {
            backDispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
            TellyBariTheme(AppSettings(motion = MotionPreference.REDUCED), isTv = true) {
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    ChannelSidebar(
                        data = SidebarData(
                            lineup = lineup,
                            filter = ChannelFilter.Favorites(FavoriteGroup.DEFAULT_ID),
                            favoriteGroups = emptyList(),
                            categories = emptyList(),
                            countries = emptyList(),
                            languages = emptyList(),
                            nowPlaying = emptyMap(),
                            playingChannelId = focusId,
                            showCategories = showCategories,
                        ),
                        screenWidth = maxWidth,
                        widthFraction = 0.4f,
                        compactRows = false,
                        initialFocusChannelId = focusId,
                        startInFilters = startInFilters,
                        onSelectFilter = {}, onTune = {}, onToggleFavorite = { _, _ -> }, onSearch = { searches += it },
                        onFocusedChannel = {}, onVisibleChannelsChanged = {},
                        returnFromSearch = returnFromSearch,
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun removingTheOnlyFavorite_movesFocusToTheListsColumn() {
        show(listOf(ch(1, "Only Favorite")), focusId = 1)
        compose.onNode(hasText("Only Favorite", substring = true) and isFocused(), useUnmergedTree = false).assertExists()

        lineup = emptyList()
        compose.waitForIdle()

        // The Lists column opened with its "Favorites" entry focused: Down / Up / Right / Back all work from there.
        compose.onNode(hasText("Favorites") and isFocused()).assertExists()
    }

    @Test
    fun removingTheFocusedRow_movesFocusToTheRowInItsPlace() {
        show(listOf(ch(1, "First"), ch(2, "Second"), ch(3, "Third")), focusId = 2)
        compose.onNode(hasText("Second", substring = true) and isFocused()).assertExists()

        lineup = listOf(ch(1, "First"), ch(3, "Third"))
        compose.waitForIdle()

        compose.onNode(hasText("Third", substring = true) and isFocused()).assertExists()
    }

    @Test
    fun backOnAChannelGoesToTheSearchBar_thenBackClosesAndDownReturns() {
        show(listOf(ch(1, "First"), ch(2, "Second"), ch(3, "Third")), focusId = 2)
        compose.onNode(hasText("Second", substring = true) and isFocused()).assertExists()

        compose.runOnIdle { backDispatcher!!.onBackPressed() }
        compose.waitForIdle()
        compose.onNode(hasText("Search channels") and isFocused()).assertExists()
        // The sidebar no longer takes Back: the next Back reaches the player, which closes the list.
        compose.runOnIdle { assertFalse(backDispatcher!!.hasEnabledCallbacks()) }

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNode(hasText("Second", substring = true) and isFocused()).assertExists()
    }

    // --- D42: the Lists column offers Categories only while "Channel categories" is on ---------------------------

    @Test
    fun listsColumnOffersCategoriesOnlyWhileTheyAreOn() {
        show(listOf(ch(1, "First"), ch(2, "Second")), focusId = 1, startInFilters = true)
        compose.onNode(hasText("Countries")).assertExists()
        compose.onNode(hasText("Categories")).assertDoesNotExist()

        showCategories = true
        compose.waitForIdle()
        compose.onNode(hasText("Categories")).assertExists()
    }

    // --- Back from Search returns to the control that opened it ----------------------------------------------------

    @Test
    fun searchOpenedOnTheBar_backFocusesTheBar_andDownReturnsToTheChannel() {
        show(listOf(ch(1, "First"), ch(2, "Second"), ch(3, "Third")), focusId = 2)
        compose.runOnIdle { backDispatcher!!.onBackPressed() }
        compose.waitForIdle()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals(listOf(SidebarSearchOrigin.SEARCH_BAR), searches)
    }

    @Test
    fun comingBackFromSearchOpenedOnTheBar_focusesTheBar() {
        show(listOf(ch(1, "First"), ch(2, "Second"), ch(3, "Third")), focusId = 2, returnFromSearch = SidebarSearchOrigin.SEARCH_BAR)
        compose.onNode(hasText("Search channels") and isFocused()).assertExists()
        compose.onNode(hasText("All channels")).assertDoesNotExist() // the Lists column stays closed

        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        compose.onNode(hasText("Second", substring = true) and isFocused()).assertExists()
    }

    @Test
    fun comingBackFromSearchOpenedInTheListsColumn_focusesItsSearchEntry() {
        show(listOf(ch(1, "First"), ch(2, "Second")), focusId = 2, returnFromSearch = SidebarSearchOrigin.LISTS)
        compose.onNode(hasText("Search channels") and isFocused()).assertExists()
        compose.onNode(isFocused()).performKeyInput { pressKey(Key.DirectionCenter) }
        compose.waitForIdle()
        assertEquals("the focused \"Search channels\" is the Lists column's entry", listOf(SidebarSearchOrigin.LISTS), searches)
    }
}
