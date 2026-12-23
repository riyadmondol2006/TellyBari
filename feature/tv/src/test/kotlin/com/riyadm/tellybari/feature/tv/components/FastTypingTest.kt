package com.riyadm.tellybari.feature.tv.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.performTextInput
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Typing faster than the screen is redrawn, as with a keyboard or a phone used as a remote on a slow TV. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w960dp-h540dp-television-xhdpi")
class FastTypingTest {
    @get:Rule
    val compose = createComposeRule()

    private var value by mutableStateOf("")
    private var secret by mutableStateOf(false)

    @Test
    fun nothingIsLostOrRepeated_whenSeveralKeysArriveBetweenTwoFrames() {
        for (password in listOf(false, true)) for (keysPerFrame in 1..5) {
            value = ""
            secret = password
            compose.waitForIdle()
            compose.mainClock.autoAdvance = false
            for (keys in ADDRESS.chunked(keysPerFrame)) {
                for (typed in keys) compose.onNode(hasSetTextAction()).performTextInput(typed.toString())
                compose.mainClock.advanceTimeByFrame()
            }
            compose.mainClock.autoAdvance = true
            compose.waitForIdle()
            assertEquals("password=$password, $keysPerFrame keys per frame", ADDRESS, value)
        }
    }

    @Before
    fun setUp() {
        compose.setContent {
            TellyBariTheme(AppSettings(), isTv = true) {
                key(secret) {
                    TvTextField(value = value, onValueChange = { value = it }, label = "Field", startEditing = true, secret = secret)
                }
            }
        }
    }

    private companion object {
        const val ADDRESS = "10.0.2.2:8765/c/index.php?a=1111"
    }
}
