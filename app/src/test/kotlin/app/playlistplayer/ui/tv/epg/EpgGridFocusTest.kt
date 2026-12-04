package app.playlistplayer.ui.tv.epg

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.playlistplayer.core.database.entity.ChannelProgramme
import app.playlistplayer.feature.epg.EpgGridViewModel
import app.playlistplayer.feature.live.EpgGridSource
import app.playlistplayer.ui.mobile.epg.GuideFixture
import app.playlistplayer.ui.tv.theme.TvTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * TV guide focus while rows load lazily: moving onto a row that is still loading and then
 * receiving its programmes keeps focus in that row (it used to drop out of the list, and the
 * guide jumped on the next key press).
 */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = "w1280dp-h720dp-land")
class EpgGridFocusTest {

    private val f = GuideFixture()

    @get:Rule
    val compose = createComposeRule()

    /** The first block loads at once; later blocks wait for [release]. */
    private class GatedGrid(private val inner: EpgGridSource) : EpgGridSource {
        val release = CompletableDeferred<Unit>()
        private var calls = 0

        override suspend fun gridForGroup(playlistId: Long, groupOrdinal: Int, fromMillis: Long, toMillis: Long): List<ChannelProgramme> {
            if (calls++ > 0) release.await()
            return inner.gridForGroup(playlistId, groupOrdinal, fromMillis, toMillis)
        }
    }

    private fun cell(title: String) =
        compose.onAllNodes(hasClickAction() and hasAnyDescendant(hasText(title)), useUnmergedTree = true).onFirst()

    @Test
    fun `focus stays on a row whose programmes arrive while it is focused`() {
        val grid = GatedGrid(f.grid)
        val vm = EpgGridViewModel(f.group, f.channels, grid, f.coordinator, f.clock, f.zone, rowBlock = 1)
        compose.setContent { TvTheme { EpgGridScreen(vm, onPlayCatchup = {}, onWatchLive = {}) } }
        compose.waitUntil(10_000) { vm.state.value.rows.isNotEmpty() }
        compose.waitForIdle()
        assertThat(vm.state.value.rows.map { it.loaded }).containsExactly(true, false, false).inOrder()

        val current = cell("The Celebrity Traitors")
        current.assertIsFocused()
        // Down onto BBC Two, still a placeholder.
        current.performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        assertThat(vm.focusedCell.value?.channelOrdinal).isEqualTo(f.bbcTwo.ordinal)

        grid.release.complete(Unit)
        compose.waitUntil(10_000) { vm.state.value.rows.all { it.loaded } }
        compose.waitForIdle()
        cell("Gardeners' World").assertIsFocused()
        assertThat(vm.focusedCell.value?.channelOrdinal).isEqualTo(f.bbcTwo.ordinal)
    }
}
