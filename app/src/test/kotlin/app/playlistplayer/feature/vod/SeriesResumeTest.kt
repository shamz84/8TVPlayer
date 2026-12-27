package app.playlistplayer.feature.vod

import app.playlistplayer.core.consolidation.VodKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class SeriesResumeTest {

    private val order = listOf(EpisodeKey(1, 1), EpisodeKey(1, 2), EpisodeKey(1, 3))

    private fun entry(season: Int, episode: Int, positionMs: Long, durationMs: Long = 100_000, watched: Boolean = false) = PlaybackProgress(
        key = ProgressKey("show", season, episode),
        playlistId = 1,
        kind = VodKind.SERIES,
        label = "show",
        versionId = "v",
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAt = 0,
        markedWatched = watched,
    )

    @Test
    fun `no episodes means no target`() {
        assertThat(SeriesResume.pick(emptyList(), emptyList())).isNull()
    }

    @Test
    fun `no history plays the first episode from the start`() {
        val target = SeriesResume.pick(order, emptyList())!!
        assertThat(target).isEqualTo(SeriesResume.Target(EpisodeKey(1, 1), resume = false, startOverUseful = false))
    }

    @Test
    fun `an unfinished episode is resumed and start over is offered`() {
        val target = SeriesResume.pick(order, listOf(entry(1, 1, positionMs = 40_000)))!!
        assertThat(target).isEqualTo(SeriesResume.Target(EpisodeKey(1, 1), resume = true, startOverUseful = true))
    }

    @Test
    fun `a barely started episode is played from the start without resume`() {
        val target = SeriesResume.pick(order, listOf(entry(1, 2, positionMs = 1_000)))!!
        assertThat(target).isEqualTo(SeriesResume.Target(EpisodeKey(1, 2), resume = false, startOverUseful = true))
    }

    @Test
    fun `a finished episode moves on to the next one`() {
        val target = SeriesResume.pick(order, listOf(entry(1, 1, positionMs = 100_000, watched = true)))!!
        assertThat(target).isEqualTo(SeriesResume.Target(EpisodeKey(1, 2), resume = false, startOverUseful = true))
    }

    @Test
    fun `finishing the last episode starts the show again`() {
        val target = SeriesResume.pick(order, listOf(entry(1, 3, positionMs = 100_000, watched = true)))!!
        assertThat(target).isEqualTo(SeriesResume.Target(EpisodeKey(1, 1), resume = false, startOverUseful = false))
    }

    @Test
    fun `the newest entry decides and unknown episodes are ignored`() {
        val entries = listOf(entry(9, 9, positionMs = 50_000), entry(1, 2, positionMs = 50_000), entry(1, 1, positionMs = 100_000, watched = true))
        assertThat(SeriesResume.pick(order, entries)!!.key).isEqualTo(EpisodeKey(1, 2))
    }
}
