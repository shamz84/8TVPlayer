package app.playlistplayer.ui.tv.player

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class PlayerOverlayLogicTest {
    @Test
    fun `behind live chip uses a minus sign and m ss`() {
        assertThat(behindLiveChipText(135_000)).isEqualTo("\u22122:15")
    }

    @Test
    fun `timeline position is the share of the kept stream behind the picture`() {
        assertThat(timeshiftPositionFraction(behindLiveMs = 30_000, canSkipBackMs = 90_000)).isWithin(0.001f).of(0.75f)
    }

    @Test
    fun `timeline sits at live when nothing is kept`() {
        assertThat(timeshiftPositionFraction(0, 0)).isEqualTo(1f)
        assertThat(timeshiftPositionFraction(-5, -5)).isEqualTo(1f)
    }

    @Test
    fun `tile hue is stable and within range`() {
        val hue = channelTileHue("Harbour News 24")
        assertThat(hue).isEqualTo(channelTileHue("Harbour News 24"))
        assertThat(hue).isAtLeast(0f)
        assertThat(hue).isLessThan(360f)
        assertThat(channelTileHue("")).isAtLeast(0f)
    }
}
