package com.riyadm.tellybari.feature.tv.components

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusManager
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.MotionPreference
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * TV review 4, L11: lists scroll by whole rows — after moving focus down or up through a list taller than the screen,
 * the top row is never cut (no half row under a title or search bar). Robolectric + Compose focus, at the 1080p TV
 * canvas; the list is 300 dp high and rows 70 dp, so ordinary scrolling leaves a row cut at the top.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h540dp-television-xhdpi")
class WholeRowsTest {
    @get:Rule
    val compose = createComposeRule()

    private lateinit var state: LazyListState
    private lateinit var focus: FocusManager
    private val first = FocusRequester()

    @Composable
    private fun Rows(whole: Boolean) {
        state = rememberLazyListState()
        focus = LocalFocusManager.current
        val list = @Composable {
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(top = 8.dp, bottom = 30.dp),
                modifier = Modifier.fillMaxWidth().height(300.dp),
            ) {
                items((0 until 30).toList(), key = { it }) { i ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(70.dp)
                            .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                            .focusable(),
                    )
                }
            }
        }
        if (whole) WholeRows(state) { list() } else list()
    }

    private fun show(whole: Boolean = true) {
        compose.setContent {
            TellyBariTheme(AppSettings(motion = MotionPreference.REDUCED), isTv = true) { Rows(whole) }
        }
        compose.runOnIdle { first.requestFocus() }
        compose.waitForIdle()
    }

    private fun move(direction: FocusDirection, times: Int) = repeat(times) {
        compose.runOnIdle { focus.moveFocus(direction) }
        compose.waitForIdle()
    }

    /**
     * Pixels of the top row hidden above the list's edge (0 = the first row shown is whole). A row showing 1 px or less
     * is the end of a scroll rounded to whole pixels, not a row on screen.
     */
    private fun topRowCut(): Int {
        val info = state.layoutInfo
        val top = info.visibleItemsInfo.first { it.offset + it.size - info.viewportStartOffset > 1 }
        return (info.viewportStartOffset - top.offset).coerceAtLeast(0)
    }

    @Test
    fun movingDown_neverLeavesTheTopRowCut() {
        show()
        for (step in 1..12) {
            move(FocusDirection.Down, 1)
            assertTrue("after $step down: top row cut by ${topRowCut()} px", topRowCut() <= 1)
        }
    }

    @Test
    fun movingBackUp_neverLeavesTheTopRowCut() {
        show()
        move(FocusDirection.Down, 12)
        for (step in 1..8) {
            move(FocusDirection.Up, 1)
            assertTrue("after $step up: top row cut by ${topRowCut()} px", topRowCut() <= 1)
        }
    }

    @Test
    fun withoutWholeRows_theTopRowIsCut_soTheTestCanFail() {
        show(whole = false)
        move(FocusDirection.Down, 6)
        assertTrue("ordinary scrolling leaves a cut row here", topRowCut() > 1)
    }
}
