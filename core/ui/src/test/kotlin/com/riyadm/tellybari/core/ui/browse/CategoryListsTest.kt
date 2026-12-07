package com.riyadm.tellybari.core.ui.browse

import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.ChannelFilter
import com.riyadm.tellybari.core.model.Facet
import com.riyadm.tellybari.core.ui.fakes.FakeChannels
import com.riyadm.tellybari.core.ui.fakes.FakeEpg
import com.riyadm.tellybari.core.ui.fakes.FakeFavorites
import com.riyadm.tellybari.core.ui.fakes.FakeHistory
import com.riyadm.tellybari.core.ui.fakes.FakeReminders
import com.riyadm.tellybari.core.ui.fakes.FakeSettings
import com.riyadm.tellybari.core.ui.fakes.FakeStore
import com.riyadm.tellybari.core.ui.fakes.channel
import com.riyadm.tellybari.core.ui.guide.GuideViewModel
import com.riyadm.tellybari.core.ui.home.HomeViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** D42: category lists exist only while Settings › Channels › "Channel categories" is on. */
class CategoryListsTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() = Dispatchers.setMain(dispatcher)

    @After
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun orderPutsCuratedCategoriesInDisplayOrderThenOthersBySize() {
        val facets = listOf(
            Facet("general", 3885), Facet("mygroup", 3), Facet("kids", 400), Facet("news", 900),
            Facet("othergroup", 12), Facet("legislative", 20), Facet("sports", 500),
        )
        assertEquals(
            listOf("news", "sports", "kids", "legislative", "general", "othergroup", "mygroup"),
            CategoryLists.order(facets).map { it.id },
        )
    }

    @Test
    fun usableTurnsOnlyCategoryListsIntoAllChannelsWhileOff() {
        val news = ChannelFilter.Category("news")
        assertEquals(ChannelFilter.All, CategoryLists.usable(news, showCategories = false))
        assertEquals(news, CategoryLists.usable(news, showCategories = true))
        assertEquals(ChannelFilter.Recent, CategoryLists.usable(ChannelFilter.Recent, showCategories = false))
        assertEquals(ChannelFilter.Country("BD"), CategoryLists.usable(ChannelFilter.Country("BD"), showCategories = false))
    }

    private class Env(settings: AppSettings) {
        val store = FakeStore().apply {
            channels.value = listOf(channel(1, categories = listOf("news")), channel(2, categories = listOf("general")))
        }
        val settings = FakeSettings(settings)
        val home = HomeViewModel(FakeChannels(store), FakeFavorites(store), FakeHistory(store), this.settings)
        val guide = GuideViewModel(FakeChannels(store), FakeFavorites(store), FakeHistory(store), FakeEpg(), FakeReminders(), this.settings)
    }

    @Test
    fun homeShowsCategoriesOnlyWhileOn() = runTest(dispatcher) {
        val e = Env(AppSettings())
        backgroundScope.launch { e.home.state.collect {} }
        runCurrent()
        assertEquals(emptyList<Facet>(), e.home.state.value.categories)
        e.settings.settings.value = AppSettings(showCategories = true)
        runCurrent()
        assertEquals(listOf("news", "general"), e.home.state.value.categories.map { it.id })
    }

    /** The guide's state waits for its (debounced) programme query. */
    private fun TestScope.settle() {
        advanceTimeBy(200)
        runCurrent()
    }

    @Test
    fun guideNeverShowsACategoryListWhileOff() = runTest(dispatcher) {
        val e = Env(AppSettings(showCategories = true))
        backgroundScope.launch { e.guide.state.collect {} }
        settle()
        e.guide.setFilter(ChannelFilter.Category("news"))
        settle()
        assertEquals(ChannelFilter.Category("news"), e.guide.state.value.filter)

        e.settings.settings.value = AppSettings(showCategories = false)
        settle()
        assertEquals(ChannelFilter.All, e.guide.state.value.filter)
        e.guide.setFilter(ChannelFilter.Category("news"))
        settle()
        assertEquals(ChannelFilter.All, e.guide.state.value.filter)
    }
}
