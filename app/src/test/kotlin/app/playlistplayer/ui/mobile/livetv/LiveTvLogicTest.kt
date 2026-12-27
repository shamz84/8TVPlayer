package app.playlistplayer.ui.mobile.livetv

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LiveTvLogicTest {

    @Test
    fun `a name always picks the same gradient and it is in range`() {
        val a = ChannelArtPalette.indexOf("Harbour News 24")
        assertThat(ChannelArtPalette.indexOf("harbour news 24")).isEqualTo(a)
        assertThat(a).isAtLeast(0)
        assertThat(a).isLessThan(ChannelArtPalette.pairs.size)
        listOf("", "x", "UK: BBC One HD", "日本語", "Ünïcode").forEach {
            assertThat(ChannelArtPalette.indexOf(it)).isIn(0 until ChannelArtPalette.pairs.size)
        }
    }

    @Test
    fun `initials come from the first two words`() {
        assertThat(ChannelArtPalette.initials("Harbour News 24")).isEqualTo("HN")
        assertThat(ChannelArtPalette.initials("Pitchside")).isEqualTo("PI")
        assertThat(ChannelArtPalette.initials("UK: BBC One")).isEqualTo("UB")
        assertThat(ChannelArtPalette.initials("  ")).isEmpty()
        assertThat(ChannelArtPalette.initials("--- ###")).isEmpty()
    }

    @Test
    fun `programme fraction is clamped and zero without data`() {
        assertThat(programmeFraction(50, 0, 100)).isEqualTo(0.5f)
        assertThat(programmeFraction(-10, 0, 100)).isEqualTo(0f)
        assertThat(programmeFraction(500, 0, 100)).isEqualTo(1f)
        assertThat(programmeFraction(50, null, 100)).isEqualTo(0f)
        assertThat(programmeFraction(50, 100, 100)).isEqualTo(0f)
    }

    private fun slot(title: String, start: Long, stop: Long) = ScheduleSlot(title, null, start, stop)

    @Test
    fun `schedule tags now next later and drops ended programmes`() {
        val schedule = buildSchedule(
            listOf(slot("later", 300, 400), slot("ended", 0, 50), slot("now", 90, 200), slot("next", 200, 300), slot("last", 400, 500)),
            nowMillis = 100,
            limit = 3,
        )
        assertThat(schedule.map { it.slot.title }).containsExactly("now", "next", "later").inOrder()
        assertThat(schedule.map { it.tag }).containsExactly(ScheduleTag.NOW, ScheduleTag.NEXT, ScheduleTag.LATER).inOrder()
    }

    @Test
    fun `schedule without an airing programme starts at next`() {
        val schedule = buildSchedule(listOf(slot("b", 300, 400), slot("a", 200, 300)), nowMillis = 100)
        assertThat(schedule.map { it.tag }).containsExactly(ScheduleTag.NEXT, ScheduleTag.LATER).inOrder()
        assertThat(buildSchedule(emptyList(), 100)).isEmpty()
    }

    @Test
    fun `hero index wraps and is clamped after a removal`() {
        assertThat(heroNextIndex(0, 3)).isEqualTo(1)
        assertThat(heroNextIndex(2, 3)).isEqualTo(0)
        assertThat(heroNextIndex(0, 1)).isEqualTo(0)
        assertThat(heroNextIndex(5, 0)).isEqualTo(0)
        assertThat(heroClampIndex(4, 3)).isEqualTo(2)
        assertThat(heroClampIndex(1, 3)).isEqualTo(1)
        assertThat(heroClampIndex(2, 0)).isEqualTo(0)
    }
}
