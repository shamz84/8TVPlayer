package app.playlistplayer.feature.vod

import app.playlistplayer.core.consolidation.VodKind
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class VodUserStateTest {

    private fun progress(
        titleKey: String,
        positionMs: Long,
        durationMs: Long,
        season: Int? = null,
        episode: Int? = null,
        kind: VodKind = VodKind.MOVIE,
        markedWatched: Boolean = false,
        playlistId: Long = 1,
    ) = PlaybackProgress(
        key = ProgressKey(titleKey, season, episode),
        playlistId = playlistId,
        kind = kind,
        label = titleKey,
        versionId = "v",
        positionMs = positionMs,
        durationMs = durationMs,
        updatedAt = 0,
        markedWatched = markedWatched,
    )

    private fun card(titleKey: String = "a", playlistId: Long = 1) = VodCard(
        playlistId = playlistId,
        kind = VodKind.MOVIE,
        anchorId = "1",
        titleKey = titleKey,
        title = "A",
        year = 2020,
        posterUrl = null,
        bestQuality = null,
        versionCount = 1,
    )

    @Test
    fun `a movie in progress gets its fraction and length, not watched`() {
        val overlay = ProgressOverlay.from(listOf(progress("a", 30 * 60_000L, 120 * 60_000L)), VodKind.MOVIE)
        val entry = overlay[1, "a"]!!
        assertThat(entry.watched).isFalse()
        assertThat(entry.fraction).isEqualTo(0.25f)
        assertThat(entry.durationMinutes).isEqualTo(120)
    }

    @Test
    fun `a movie played to the end or marked by hand is watched without a fraction`() {
        val overlay = ProgressOverlay.from(
            listOf(
                progress("done", 115 * 60_000L, 120 * 60_000L),
                progress("hand", 1_000L, 1_000L, markedWatched = true),
            ),
            VodKind.MOVIE,
        )
        assertThat(overlay[1, "done"]!!.watched).isTrue()
        assertThat(overlay[1, "done"]!!.fraction).isNull()
        assertThat(overlay[1, "hand"]!!.watched).isTrue()
        // The marked-watched placeholder length (1 s) is not a real duration.
        assertThat(overlay[1, "hand"]!!.durationMinutes).isNull()
    }

    @Test
    fun `the newest entry per title wins and playlists stay apart`() {
        val overlay = ProgressOverlay.from(
            listOf(
                progress("a", 60 * 60_000L, 120 * 60_000L),
                progress("a", 119 * 60_000L, 120 * 60_000L),
                progress("a", 10 * 60_000L, 100 * 60_000L, playlistId = 2),
            ),
            VodKind.MOVIE,
        )
        assertThat(overlay[1, "a"]!!.fraction).isEqualTo(0.5f)
        assertThat(overlay[2, "a"]!!.durationMinutes).isEqualTo(100)
        assertThat(overlay[3, "a"]).isNull()
    }

    @Test
    fun `tv shows and episodes carry no overlay`() {
        val episode = progress("show", 10 * 60_000L, 40 * 60_000L, season = 1, episode = 2, kind = VodKind.SERIES)
        assertThat(ProgressOverlay.from(listOf(episode), VodKind.SERIES)[1, "show"]).isNull()
        assertThat(ProgressOverlay.from(listOf(episode), VodKind.MOVIE)[1, "show"]).isNull()
    }

    @Test
    fun `withUserState applies watched, heart, fraction and length, and returns the same card when unchanged`() {
        val base = card()
        val entry = ProgressOverlay.from(listOf(progress("a", 30 * 60_000L, 120 * 60_000L)), VodKind.MOVIE)[1, "a"]
        val shown = base.withUserState(entry, favourite = true)
        assertThat(shown.favourite).isTrue()
        assertThat(shown.progressFraction).isEqualTo(0.25f)
        assertThat(shown.durationMinutes).isEqualTo(120)
        assertThat(base.withUserState(null, favourite = false)).isSameInstanceAs(base)
        // Progress cleared: the card drops its fraction but remembers the length it learned.
        val cleared = shown.withUserState(null, favourite = true)
        assertThat(cleared.progressFraction).isNull()
        assertThat(cleared.durationMinutes).isEqualTo(120)
    }

    @Test
    fun `minutes left rounds the remaining share and is null when unknown or finished`() {
        assertThat(VodProgressMath.minutesLeft(120, 0.42f)).isEqualTo(70)
        assertThat(VodProgressMath.minutesLeft(null, 0.5f)).isNull()
        assertThat(VodProgressMath.minutesLeft(120, null)).isNull()
        assertThat(VodProgressMath.minutesLeft(120, 1f)).isNull()
        assertThat(VodProgressMath.percent(0.425f)).isEqualTo(42)
    }
}
