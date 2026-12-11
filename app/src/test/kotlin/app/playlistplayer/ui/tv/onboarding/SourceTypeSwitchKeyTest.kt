package app.playlistplayer.ui.tv.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.playlistplayer.feature.onboarding.OnboardingUiState
import app.playlistplayer.feature.onboarding.SourceType
import app.playlistplayer.ui.tv.theme.TvTheme
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w1280dp-h720dp-land")
class SourceTypeSwitchKeyTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun leftAndRightMoveBetweenSourceOptionsWithoutWrapping() {
        var state by mutableStateOf(OnboardingUiState())
        compose.setContent {
            TvTheme {
                OnboardingContent(
                    state = state,
                    isFirstRun = true,
                    actions = OnboardingActions(
                        onNameChanged = {},
                        onSourceTypeChanged = { state = state.copy(sourceType = it) },
                        onDriveTextChanged = {},
                        onM3uTextChanged = {},
                        onXtreamToggled = {},
                        onSubmit = {},
                        onContinue = {},
                        onCancelProgress = {},
                    ),
                )
            }
        }
        val switch = compose.onNodeWithTag(OnboardingTags.SOURCE_SWITCH)
        switch.performScrollTo()
        switch.requestFocus()

        switch.performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()
        assertThat(state.sourceType).isEqualTo(SourceType.DriveId)

        switch.performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        assertThat(state.sourceType).isEqualTo(SourceType.M3uUrl)

        switch.performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        assertThat(state.sourceType).isEqualTo(SourceType.Xtream)

        switch.performKeyInput { pressKey(Key.DirectionRight) }
        compose.waitForIdle()
        assertThat(state.sourceType).isEqualTo(SourceType.Xtream)

        switch.performKeyInput { pressKey(Key.DirectionLeft) }
        compose.waitForIdle()
        assertThat(state.sourceType).isEqualTo(SourceType.M3uUrl)
    }
}
