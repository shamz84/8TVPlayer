package app.playlistplayer.ui.mobile.settings

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MobileSettingsChipsTest {

    @Test
    fun `presetsWith keeps presets when current is one of them`() {
        assertThat(presetsWith(listOf(2, 4, 6, 12), 6)).containsExactly(2, 4, 6, 12).inOrder()
    }

    @Test
    fun `presetsWith adds a stored non-preset value in order`() {
        assertThat(presetsWith(listOf(2, 4, 6, 12), 8)).containsExactly(2, 4, 6, 8, 12).inOrder()
        assertThat(presetsWith(listOf(6, 12, 24, 48), 168)).containsExactly(6, 12, 24, 48, 168).inOrder()
    }
}
