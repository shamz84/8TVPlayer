package app.playlistplayer.ui.common

import app.playlistplayer.feature.epg.ProgrammeTiming
import app.playlistplayer.ui.common.GuideRuler.NowPill
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

class GuideRulerTest {
    private val zone = ZoneId.of("Europe/London")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int = 0) =
        LocalDateTime.of(y, mo, d, h, mi).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun midnightSlotsStartANewDay() {
        assertThat(GuideRuler.isMidnight(at(2026, 12, 24, 0), zone)).isTrue()
        assertThat(GuideRuler.isMidnight(at(2026, 12, 24, 0, 30), zone)).isFalse()
        assertThat(GuideRuler.isMidnight(at(2026, 12, 23, 23, 30), zone)).isFalse()
    }

    @Test
    fun nowPillPointsTowardsNow() {
        val start = at(2026, 12, 24, 17)
        val end = at(2026, 12, 24, 20)
        // Looking at tomorrow: now is earlier (to the left).
        assertThat(GuideRuler.nowPill(at(2026, 12, 23, 18, 40), start, end)).isEqualTo(NowPill.EARLIER)
        // Looking at yesterday: now is later (to the right).
        assertThat(GuideRuler.nowPill(at(2026, 12, 25, 9), start, end)).isEqualTo(NowPill.LATER)
        assertThat(GuideRuler.nowPill(at(2026, 12, 24, 18), start, end)).isEqualTo(NowPill.NONE)
        // The window end is exclusive, the start inclusive.
        assertThat(GuideRuler.nowPill(end, start, end)).isEqualTo(NowPill.LATER)
        assertThat(GuideRuler.nowPill(start, start, end)).isEqualTo(NowPill.NONE)
    }

    @Test
    fun onlyPastProgrammesWithoutArchiveAreDimmed() {
        assertThat(GuideRuler.isDimmed(ProgrammeTiming.PAST, catchup = false)).isTrue()
        assertThat(GuideRuler.isDimmed(ProgrammeTiming.PAST, catchup = true)).isFalse()
        assertThat(GuideRuler.isDimmed(ProgrammeTiming.AIRING, catchup = false)).isFalse()
        assertThat(GuideRuler.isDimmed(ProgrammeTiming.FUTURE, catchup = false)).isFalse()
        assertThat(GuideRuler.isDimmed(null, catchup = false)).isFalse()
    }

    @Test
    fun datePrefixIsOmittedForToday() {
        val formatter = GuideRuler.dateFormatter(Locale.UK)
        val now = at(2026, 12, 23, 18, 40)
        assertThat(GuideRuler.datePrefix(at(2026, 12, 23, 21), now, formatter, zone)).isNull()
        assertThat(GuideRuler.datePrefix(at(2026, 12, 22, 21), now, formatter, zone)).isEqualTo("Tue 22 Dec")
        assertThat(GuideRuler.datePrefix(at(2026, 12, 24, 0, 30), now, formatter, zone)).isEqualTo("Thu 24 Dec")
    }
}
