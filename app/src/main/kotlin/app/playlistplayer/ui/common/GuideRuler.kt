package app.playlistplayer.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.playlistplayer.feature.epg.ProgrammeTiming
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Pure rules for the guide's time ruler, shared by the TV and phone guides so they stay in step and
 * are JVM-tested: which slot starts a new day, whether the now-line is off screen (and on which
 * side), which programmes are dimmed, and when a programme needs its date spelled out.
 */
object GuideRuler {
    /** Which side of the visible window "now" is on. */
    enum class NowPill { NONE, EARLIER, LATER }

    /** True when [millis] is local midnight: the ruler shows the new day's date instead of a time. */
    fun isMidnight(millis: Long, zone: ZoneId = ZoneId.systemDefault()): Boolean =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalTime() == LocalTime.MIDNIGHT

    fun dateOf(millis: Long, zone: ZoneId = ZoneId.systemDefault()): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    /**
     * Where "now" is relative to the window `[windowStart, windowEnd)`: [NowPill.EARLIER] when the
     * guide shows a later time (now is to the left), [NowPill.LATER] when it shows an earlier one.
     */
    fun nowPill(nowMillis: Long, windowStart: Long, windowEnd: Long): NowPill = when {
        nowMillis < windowStart -> NowPill.EARLIER
        nowMillis >= windowEnd -> NowPill.LATER
        else -> NowPill.NONE
    }

    /** A past programme with no archive to play it from: drawn muted so it reads as unavailable. */
    fun isDimmed(timing: ProgrammeTiming?, catchup: Boolean): Boolean = timing == ProgrammeTiming.PAST && !catchup

    /** The date of [millis] when it is not the date of [nowMillis], else null (today's programmes need no date). */
    fun datePrefix(millis: Long, nowMillis: Long, formatter: DateTimeFormatter, zone: ZoneId = ZoneId.systemDefault()): String? {
        val date = dateOf(millis, zone)
        return if (date == dateOf(nowMillis, zone)) null else formatter.format(date)
    }

    /** `Wed 23 Dec` in the device language. */
    fun dateFormatter(locale: Locale = Locale.getDefault()): DateTimeFormatter = DateTimeFormatter.ofPattern("EEE d MMM", locale)
}

/** The ruler's date formatter, remembered for the composition. */
@Composable
fun rememberGuideDateFormatter(): DateTimeFormatter = remember { GuideRuler.dateFormatter() }
