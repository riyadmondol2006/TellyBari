package com.riyadm.tellybari.feature.tv.screenshot

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.riyadm.tellybari.core.designsystem.theme.Telly
import com.riyadm.tellybari.core.designsystem.theme.TellyBariTheme
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.MotionPreference
import com.riyadm.tellybari.core.model.PlaylistSource
import com.riyadm.tellybari.core.model.RefreshFailure
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.model.TextSize
import com.riyadm.tellybari.core.ui.settings.AccountFormState
import com.riyadm.tellybari.core.ui.settings.AddAccountState
import com.riyadm.tellybari.feature.tv.ProvideLatinDigits
import com.riyadm.tellybari.feature.tv.settings.AccountFormDialog
import com.riyadm.tellybari.feature.tv.settings.SettingRow
import com.riyadm.tellybari.feature.tv.settings.SourceKindDialog
import com.riyadm.tellybari.feature.tv.settings.sourceItem
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Adding an account on the TV and the rows of the source list, at normal text and at the largest (Simple Mode, Extra large). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = TvScreenshotTest.TV_1080P)
class AddSourceScreenshotTest {
    @get:Rule
    val compose = createComposeRule()

    private val normal = AppSettings(motion = MotionPreference.REDUCED)
    private val largest = normal.copy(textSize = TextSize.EXTRA_LARGE, simpleMode = true)

    private fun capture(name: String, s: AppSettings = normal, content: @Composable () -> Unit) {
        compose.setContent {
            TellyBariTheme(settings = s, isTv = true) {
                ProvideLatinDigits {
                    Box(Modifier.fillMaxSize().background(Telly.colors.background).testTag(TAG)) { content() }
                }
            }
        }
        compose.waitForIdle()
        compose.onNodeWithTag(TAG).captureRoboImage("src/test/screenshots/$name.png")
    }

    private fun filled() = AccountFormState().apply {
        address = "tv.example.net:8080"
        username = "viewer7"
        password = "secret12"
        macAddress = "00:1A:79:00:00:01"
    }

    @Composable
    private fun Form(type: SourceType, form: AccountFormState, state: AddAccountState = AddAccountState.Editing) =
        AccountFormDialog(type, form, state, onAdd = {}, onEdited = {}, onStopWaiting = {}, onBack = {}, onCancel = {})

    @Test
    fun kinds() = capture("add_source_kinds") { SourceKindDialog(SourceType.M3U, {}, {}) }

    @Test
    fun kinds_largest() = capture("add_source_kinds_xl_simple", largest) { SourceKindDialog(SourceType.M3U, {}, {}) }

    @Test
    fun xtream() = capture("add_account_xtream") { Form(SourceType.XTREAM, AccountFormState()) }

    @Test
    fun xtream_refused() = capture("add_account_xtream_refused") {
        Form(SourceType.XTREAM, filled(), AddAccountState.Failed(AddSourceError.LOGIN_REJECTED))
    }

    @Test
    fun xtream_refused_largest() = capture("add_account_xtream_refused_xl_simple", largest) {
        Form(SourceType.XTREAM, filled().apply { passwordVisible = true }, AddAccountState.Failed(AddSourceError.LOGIN_REJECTED))
    }

    @Test
    fun xtream_unreachable_largest() = capture("add_account_xtream_unreachable_xl_simple", largest) {
        Form(SourceType.XTREAM, filled(), AddAccountState.Failed(AddSourceError.SERVER_UNREACHABLE))
    }

    @Test
    fun checking() = capture("add_account_checking") { Form(SourceType.XTREAM, filled(), AddAccountState.Checking) }

    @Test
    fun checking_largest() = capture("add_account_checking_xl_simple", largest) { Form(SourceType.XTREAM, filled(), AddAccountState.Checking) }

    @Test
    fun stalker() = capture("add_account_stalker") { Form(SourceType.STALKER, filled()) }

    @Test
    fun stalker_wrongMac_largest() = capture("add_account_stalker_mac_xl_simple", largest) {
        Form(SourceType.STALKER, filled().apply { portalLogin = true }, AddAccountState.Failed(AddSourceError.INVALID_MAC))
    }

    @Test
    @Config(qualifiers = TvScreenshotTest.TV_720P_XHDPI)
    fun xtream_720p() = capture("add_account_xtream_720p_xhdpi") {
        Form(SourceType.XTREAM, filled(), AddAccountState.Failed(AddSourceError.LOGIN_REJECTED))
    }

    private val sources = listOf(
        PlaylistSource(
            PlaylistSource.DEFAULT_ID, PlaylistSource.DEFAULT_NAME, PlaylistSource.DEFAULT_URL, isBuiltIn = true,
            lastSuccessAt = 2, lastAttemptAt = 1, channelCount = 11_423,
        ),
        PlaylistSource(
            2, "tv.example.net:8080", "http://tv.example.net:8080", type = SourceType.XTREAM, accountLabel = "viewer7",
            lastSuccessAt = 1, lastAttemptAt = 2, channelCount = 1_204, lastError = RefreshFailure.LOGIN_REJECTED,
        ),
        PlaylistSource(
            3, "Living room", "http://portal.example.org/c", type = SourceType.STALKER, accountLabel = "00:1A:79:00:00:01",
            lastAttemptAt = 2, lastError = RefreshFailure.ACCOUNT_EXPIRED,
        ),
    )

    /** As wide as the right pane of Settings. */
    @Composable
    private fun Rows() = Column(Modifier.padding(Telly.spacing.xl).width(530.dp), verticalArrangement = Arrangement.spacedBy(Telly.spacing.sm)) {
        for (s in sources) SettingRow(sourceItem(s, refreshing = false, onClick = {}), Modifier, onOpen = {}, onOpenChoice = {})
    }

    @Test
    fun rows() = capture("source_rows") { Rows() }

    @Test
    fun rows_largest() = capture("source_rows_xl_simple", largest) { Rows() }

    private companion object {
        const val TAG = "screen"
    }
}
