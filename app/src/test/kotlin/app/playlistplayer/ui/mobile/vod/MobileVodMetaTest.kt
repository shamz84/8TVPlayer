package app.playlistplayer.ui.mobile.vod

import app.playlistplayer.core.consolidation.VodKind
import app.playlistplayer.feature.vod.SeasonTab
import app.playlistplayer.feature.vod.VodCard
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MobileVodMetaTest {

    private fun card(
        year: Int? = 2019,
        genre: String? = "Drama",
        watched: Boolean = false,
        progress: Float? = null,
    ) = VodCard(
        playlistId = 1,
        kind = VodKind.MOVIE,
        anchorId = "10",
        titleKey = "k",
        title = "Film",
        year = year,
        posterUrl = null,
        bestQuality = null,
        versionCount = 1,
        watched = watched,
        progressFraction = progress,
        genre = genre,
    )

    @Test
    fun `join leaves out null and blank parts`() {
        assertThat(MobileVodMeta.join(listOf("2019", null, " ", "Drama"))).isEqualTo("2019 · Drama")
        assertThat(MobileVodMeta.join(listOf(null, ""))).isEmpty()
    }

    @Test
    fun `card subtitle lists year, genre, minutes and versions when present`() {
        assertThat(MobileVodMeta.cardSubtitle(card(), "118 min", "3 versions")).isEqualTo("2019 · Drama · 118 min · 3 versions")
        assertThat(MobileVodMeta.cardSubtitle(card(genre = null), null, "2 versions")).isEqualTo("2019 · 2 versions")
        assertThat(MobileVodMeta.cardSubtitle(card(year = null, genre = null), null, null)).isNull()
    }

    @Test
    fun `season count skips the specials tab`() {
        val seasons = listOf(SeasonTab(1, null, true), SeasonTab(2, null, false), SeasonTab(0, "Specials", false))
        assertThat(MobileVodMeta.seasonCount(seasons)).isEqualTo(2)
        assertThat(MobileVodMeta.seasonCount(listOf(SeasonTab(0, null, true)))).isEqualTo(0)
    }

    @Test
    fun `trending tag only on unwatched cards of the trending row`() {
        assertThat(MobileVodMeta.showTrendingTag(true, card())).isTrue()
        assertThat(MobileVodMeta.showTrendingTag(true, card(watched = true))).isFalse()
        assertThat(MobileVodMeta.showTrendingTag(false, card())).isFalse()
    }

    @Test
    fun `progress bar needs unfinished saved progress`() {
        assertThat(MobileVodMeta.progressBar(card(progress = 0.4f))).isEqualTo(0.4f)
        assertThat(MobileVodMeta.progressBar(card(progress = 0.4f, watched = true))).isNull()
        assertThat(MobileVodMeta.progressBar(card(progress = 0f))).isNull()
        assertThat(MobileVodMeta.progressBar(card())).isNull()
    }
}
