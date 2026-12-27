package app.playlistplayer.ui.tv.livetv

import android.view.KeyEvent
import app.playlistplayer.feature.epg.EpgCell
import app.playlistplayer.feature.epg.EpgRow
import app.playlistplayer.feature.epg.ProgrammeTiming
import app.playlistplayer.feature.epg.dayStepTarget
import app.playlistplayer.feature.epg.earliestStartingAtOrAfter
import app.playlistplayer.feature.live.ChannelRef
import app.playlistplayer.feature.live.LiveChannel
import app.playlistplayer.feature.live.RecentChannel
import com.google.common.truth.Truth.assertThat
import org.junit.Test

/** Pure logic of the Live TV mockup-parity work: day keys, recent tiles, preview caption, day steps. */
class LiveTvT1LogicTest {

    private fun row(ordinal: Int, number: Int, name: String, vararg cells: EpgCell) =
        EpgRow(LiveChannel(playlistId = 1, ordinal = ordinal, groupOrdinal = 0, name = name), number, cells.toList())

    private fun cell(id: Long, title: String, timing: ProgrammeTiming) =
        EpgCell(id, title, startMillis = id * 1000, stopMillis = id * 1000 + 500, timing = timing, catchup = false, restartable = false)

    @Test
    fun `rewind and page up step back a day, fast-forward and page down forward`() {
        assertThat(dayStepFor(KeyEvent.KEYCODE_MEDIA_REWIND)).isEqualTo(-1)
        assertThat(dayStepFor(KeyEvent.KEYCODE_PAGE_UP)).isEqualTo(-1)
        assertThat(dayStepFor(KeyEvent.KEYCODE_MEDIA_FAST_FORWARD)).isEqualTo(1)
        assertThat(dayStepFor(KeyEvent.KEYCODE_PAGE_DOWN)).isEqualTo(1)
        assertThat(dayStepFor(KeyEvent.KEYCODE_DPAD_LEFT)).isEqualTo(0)
    }

    @Test
    fun `play pause, home and N jump to now`() {
        assertThat(isNowKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)).isTrue()
        assertThat(isNowKey(KeyEvent.KEYCODE_MOVE_HOME)).isTrue()
        assertThat(isNowKey(KeyEvent.KEYCODE_N)).isTrue()
        assertThat(isNowKey(KeyEvent.KEYCODE_DPAD_CENTER)).isFalse()
    }

    @Test
    fun `day step stays inside the guide days`() {
        assertThat(dayStepTarget(selected = 0, min = -7, max = 2, delta = -1)).isEqualTo(-1)
        assertThat(dayStepTarget(selected = 2, min = -7, max = 2, delta = 1)).isNull()
        assertThat(dayStepTarget(selected = -7, min = -7, max = 2, delta = -1)).isNull()
        assertThat(dayStepTarget(selected = 0, min = 0, max = 2, delta = -1)).isNull()
    }

    @Test
    fun `next programme is the earliest one starting at or after the end`() {
        val items = listOf(30L to "c", 10L to "a", 20L to "b")
        assertThat(earliestStartingAtOrAfter(items, 15L) { it.first }?.second).isEqualTo("b")
        assertThat(earliestStartingAtOrAfter(items, 20L) { it.first }?.second).isEqualTo("b")
        assertThat(earliestStartingAtOrAfter(items, 31L) { it.first }).isNull()
    }

    @Test
    fun `recent tiles show the group number when known, else the initial`() {
        val rows = listOf(row(ordinal = 5, number = 3, name = "BBC One"))
        val recent = listOf(
            RecentChannel(ChannelRef(1, 5), "BBC One"),
            RecentChannel(ChannelRef(1, 9), "  itv2"),
            RecentChannel(ChannelRef(1, 1), "Four"),
        )
        val tiles = buildRecentTiles(recent, rows, max = 2)
        assertThat(tiles.map { it.label }).containsExactly("3", "I").inOrder()
        assertThat(recentTileLabel(null, "---")).isEqualTo("?")
    }

    @Test
    fun `preview caption uses the row of the playing channel and its airing programme`() {
        val rows = listOf(
            row(5, 3, "BBC One", cell(1, "Earlier", ProgrammeTiming.PAST), cell(2, "News", ProgrammeTiming.AIRING)),
        )
        val caption = previewCaptionFor(ChannelRef(1, 5), rows, emptyList())
        assertThat(caption).isEqualTo(PreviewCaption(3, "BBC One", "News"))
    }

    @Test
    fun `preview caption falls back to the recent name, or nothing`() {
        val recent = listOf(RecentChannel(ChannelRef(2, 7), "Elsewhere"))
        assertThat(previewCaptionFor(ChannelRef(2, 7), emptyList(), recent)).isEqualTo(PreviewCaption(null, "Elsewhere", null))
        assertThat(previewCaptionFor(ChannelRef(2, 8), emptyList(), recent)).isNull()
        assertThat(previewCaptionFor(null, emptyList(), recent)).isNull()
    }
}
