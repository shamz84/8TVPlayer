package app.playlistplayer.ui.tv.epg

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.playlistplayer.core.database.entity.ChannelProgramme
import app.playlistplayer.feature.epg.EpgGridViewModel
import app.playlistplayer.feature.live.EpgGridSource
import app.playlistplayer.feature.live.programme
import app.playlistplayer.feature.live.utc
import app.playlistplayer.ui.mobile.epg.GuideFixture
import app.playlistplayer.ui.tv.theme.TvTheme
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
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
        val vm = EpgGridViewModel(f.group, f.channels, grid, f.coordinator, f.clock, f.zone, rowBlock = 1, versionsDispatcher = Dispatchers.Unconfined)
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

    /**
     * Up/Down keep the time: through a programme that spans the window, Down lands on the later
     * programme again, not the first one (the selection time used to reset to the long cell's start).
     */
    @Test
    fun `up and down keep the selected time through a long programme`() {
        f.grid.rows.clear()
        // Window 19:30–21:30; now 19:40.
        f.grid.add(10, programme(1, "bbc1", utc("2026-10-29T19:30:00Z"), utc("2026-10-29T20:30:00Z"), "A Early"))
        f.grid.add(10, programme(2, "bbc1", utc("2026-10-29T20:30:00Z"), utc("2026-10-29T21:30:00Z"), "A Late"))
        f.grid.add(11, programme(3, "bbc2", utc("2026-10-29T18:00:00Z"), utc("2026-10-29T23:00:00Z"), "B Long"))
        f.grid.add(13, programme(4, "itv", utc("2026-10-29T19:30:00Z"), utc("2026-10-29T20:30:00Z"), "C Early"))
        f.grid.add(13, programme(5, "itv", utc("2026-10-29T20:30:00Z"), utc("2026-10-29T21:30:00Z"), "C Late"))
        val vm = EpgGridViewModel(f.group, f.channels, f.grid, f.coordinator, f.clock, f.zone, versionsDispatcher = Dispatchers.Unconfined)
        compose.setContent { TvTheme { EpgGridScreen(vm, onPlayCatchup = {}, onWatchLive = {}) } }
        compose.waitUntil(10_000) { vm.state.value.rows.all { it.loaded } && vm.state.value.rows.isNotEmpty() }
        compose.waitForIdle()
        fun press(key: Key) {
            compose.onNode(isFocused(), useUnmergedTree = true).performKeyInput { pressKey(key) }
            compose.waitForIdle()
        }

        cell("A Early").assertIsFocused()
        press(Key.DirectionRight)
        assertThat(vm.focusedCell.value?.programmeId).isEqualTo(2L)
        val time = vm.focusedCell.value?.timeMillis
        press(Key.DirectionDown)
        assertThat(vm.focusedCell.value?.programmeId).isEqualTo(3L)
        press(Key.DirectionDown)
        assertThat(vm.focusedCell.value?.programmeId).isEqualTo(5L)
        assertThat(vm.focusedCell.value?.timeMillis).isEqualTo(time)
        press(Key.DirectionUp)
        press(Key.DirectionUp)
        assertThat(vm.focusedCell.value?.programmeId).isEqualTo(2L)
    }

    /** From the programme on now, Down lands on the programme on now, not one that ended at the window's edge. */
    @Test
    fun `down from the programme on now lands on what is on now`() {
        f.grid.rows.clear()
        // Window 19:30–21:30; now 19:40.
        f.grid.add(10, programme(1, "bbc1", utc("2026-10-29T19:30:00Z"), utc("2026-10-29T20:30:00Z"), "A Now"))
        f.grid.add(11, programme(2, "bbc2", utc("2026-10-29T18:30:00Z"), utc("2026-10-29T19:35:00Z"), "B Ended"))
        f.grid.add(11, programme(3, "bbc2", utc("2026-10-29T19:35:00Z"), utc("2026-10-29T20:30:00Z"), "B Now"))
        val vm = EpgGridViewModel(f.group, f.channels, f.grid, f.coordinator, f.clock, f.zone, versionsDispatcher = Dispatchers.Unconfined)
        compose.setContent { TvTheme { EpgGridScreen(vm, onPlayCatchup = {}, onWatchLive = {}) } }
        compose.waitUntil(10_000) { vm.state.value.rows.all { it.loaded } && vm.state.value.rows.isNotEmpty() }
        compose.waitForIdle()
        cell("A Now").assertIsFocused()
        compose.onNode(isFocused(), useUnmergedTree = true).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        assertThat(vm.focusedCell.value?.programmeId).isEqualTo(3L)
    }

    /**
     * Down always lands on the next channel. Geometric focus search compared cell centres, so a long
     * programme (here the whole window) skipped a row whose cells were far from its centre and jumped
     * to the row below, whose single cell was centred under it.
     */
    @Test
    fun `down from a long programme lands on the next channel, not the one after`() {
        f.grid.rows.clear()
        // Window 19:30–21:30. BBC One: one programme across all of it.
        f.grid.add(10, programme(1, "bbc1", utc("2026-10-29T18:00:00Z"), utc("2026-10-29T23:00:00Z"), "Epic Film"))
        // BBC Two: cells near each edge only, so both centres are far from the window centre.
        f.grid.add(11, programme(2, "bbc2", utc("2026-10-29T19:30:00Z"), utc("2026-10-29T19:50:00Z"), "Early Show"))
        f.grid.add(11, programme(3, "bbc2", utc("2026-10-29T21:10:00Z"), utc("2026-10-29T21:30:00Z"), "Late Show"))
        // ITV: one cell centred under the long programme.
        f.grid.add(13, programme(4, "itv", utc("2026-10-29T20:00:00Z"), utc("2026-10-29T21:00:00Z"), "Middle Show"))
        val vm = EpgGridViewModel(f.group, f.channels, f.grid, f.coordinator, f.clock, f.zone, versionsDispatcher = Dispatchers.Unconfined)
        compose.setContent { TvTheme { EpgGridScreen(vm, onPlayCatchup = {}, onWatchLive = {}) } }
        compose.waitUntil(10_000) { vm.state.value.rows.all { it.loaded } && vm.state.value.rows.isNotEmpty() }
        compose.waitForIdle()

        val film = cell("Epic Film")
        film.assertIsFocused()
        film.performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        assertThat(vm.focusedCell.value?.channelOrdinal).isEqualTo(f.bbcTwo.ordinal)

        // And on to ITV from whichever BBC Two cell took focus.
        compose.onNode(isFocused(), useUnmergedTree = true).performKeyInput { pressKey(Key.DirectionDown) }
        compose.waitForIdle()
        assertThat(vm.focusedCell.value?.channelOrdinal).isEqualTo(f.itv.ordinal)
    }
}
