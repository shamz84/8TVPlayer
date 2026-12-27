package app.playlistplayer.feature.onboarding

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnboardingErrorStatesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val id = "1AbCdEfGhIjKlMnOpQrStUvWxYz0123-_9"

    private class FakeOnboarder : PlaylistOnboarder {
        val progressFlow = MutableSharedFlow<OnboardingProgress>(extraBufferCapacity = 32)
        override val progress = progressFlow
        var result = CompletableDeferred<OnboardingResult>()

        override suspend fun addPlaylist(name: String, source: SourceInput, xtreamEnabled: Boolean, epgOverrideUrl: String?): OnboardingResult =
            result.await()
    }

    private val onboarder = FakeOnboarder()

    private fun TestScope.viewModel() = OnboardingViewModel(onboarder, isXtreamShaped = { false }, externalScope = backgroundScope)

    private fun TestScope.emit(stage: OnboardingStage, status: StageStatus) {
        check(onboarder.progressFlow.tryEmit(OnboardingProgress(stage, status)))
        runCurrent()
    }

    @Test
    fun `every error has a distinct title`() {
        val titles = OnboardingError.entries.map { context.getString(OnboardingText.errorTitle(it)) }
        assertThat(titles).containsNoDuplicates()
        titles.forEach { assertThat(it).isNotEmpty() }
    }

    @Test
    fun `connection limit keeps the usage and dismiss clears it`() = runTest {
        val vm = viewModel().apply {
            onDriveTextChanged(id)
            submit()
        }
        runCurrent()
        onboarder.result.complete(OnboardingResult.Failure(OnboardingError.ConnectionLimit, ConnectionUsage(3, 3)))
        runCurrent()
        assertThat(vm.state.value.error).isEqualTo(OnboardingError.ConnectionLimit)
        assertThat(vm.state.value.errorConnections).isEqualTo(ConnectionUsage(3, 3))
        vm.dismissError()
        assertThat(vm.state.value.error).isNull()
        assertThat(vm.state.value.errorConnections).isNull()
    }

    @Test
    fun `add another returns to an empty form only once everything finished`() = runTest {
        val vm = viewModel().apply {
            onDriveTextChanged(id)
            submit()
        }
        runCurrent()
        emit(OnboardingStage.Playlist, StageStatus.Done)
        emit(OnboardingStage.Channels, StageStatus.Done)
        assertThat(vm.addAnother()).isFalse()
        emit(OnboardingStage.Catalog, StageStatus.Done)
        emit(OnboardingStage.Guide, StageStatus.Done)
        onboarder.result.complete(OnboardingResult.Success(playlistId = 7, xtreamEnabled = true))
        runCurrent()
        assertThat(vm.addAnother()).isTrue()
        assertThat(vm.state.value.phase).isEqualTo(OnboardingPhase.Form)
        assertThat(vm.state.value.driveText).isEmpty()
        assertThat(vm.state.value.playlistId).isNull()
    }
}
