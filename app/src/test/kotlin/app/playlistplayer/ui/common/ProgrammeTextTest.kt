package app.playlistplayer.ui.common

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ProgrammeTextTest {
    @Test
    fun `a blurb is trimmed and its whitespace collapsed`() {
        assertThat(programmeBlurb("  A new\n mission.\t Go! ", "Show")).isEqualTo("A new mission. Go!")
    }

    @Test
    fun `no blurb for missing or blank descriptions`() {
        assertThat(programmeBlurb(null, "Show")).isNull()
        assertThat(programmeBlurb("   \n", "Show")).isNull()
    }

    @Test
    fun `no blurb when it only repeats the title`() {
        assertThat(programmeBlurb("the news", "The News ")).isNull()
        assertThat(programmeBlurb("The News at Ten", "The News")).isEqualTo("The News at Ten")
        assertThat(programmeBlurb("Something", null)).isEqualTo("Something")
    }
}
