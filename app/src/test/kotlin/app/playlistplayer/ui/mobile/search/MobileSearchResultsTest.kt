package app.playlistplayer.ui.mobile.search

import app.playlistplayer.core.consolidation.VodKind
import app.playlistplayer.feature.search.LiveHit
import app.playlistplayer.feature.search.PlaylistHits
import app.playlistplayer.feature.search.SearchPlaylist
import app.playlistplayer.feature.search.SearchSection
import app.playlistplayer.feature.search.SearchSectionKind
import app.playlistplayer.feature.search.VodHit
import com.google.common.truth.Truth.assertThat
import org.junit.Test

class MobileSearchResultsTest {

    private val main = SearchPlaylist(1, "Main")
    private val backup = SearchPlaylist(2, "Backup")

    private fun vod(playlistId: Long, key: String, year: Int? = 2020) =
        VodHit(playlistId, VodKind.MOVIE, key, "a$key", "Title $key", year, null, 1)

    private fun live(playlistId: Long, ordinal: Int) = LiveHit(playlistId, ordinal, 0, "News", "Channel $ordinal", null, "s$ordinal")

    private val movies = SearchSection.Titles(
        SearchSectionKind.MOVIES,
        listOf(PlaylistHits(main, listOf(vod(1, "a"), vod(1, "b"))), PlaylistHits(backup, listOf(vod(2, "a")))),
    )
    private val channels = SearchSection.Live(listOf(PlaylistHits(main, listOf(live(1, 0), live(1, 1)))))

    @Test
    fun `count adds every hit of every section`() {
        assertThat(MobileSearchResults.count(listOf(channels, movies))).isEqualTo(5)
        assertThat(MobileSearchResults.count(emptyList())).isEqualTo(0)
    }

    @Test
    fun `titles flatten across playlists in order, each with its playlist name`() {
        val flat = MobileSearchResults.titles(movies)
        assertThat(flat.map { it.playlistName }).containsExactly("Main", "Main", "Backup").inOrder()
        assertThat(flat.map { it.hit.titleKey }).containsExactly("a", "b", "a").inOrder()
    }

    @Test
    fun `live hits flatten with their playlist names`() {
        assertThat(MobileSearchResults.live(channels).map { it.playlistName }).containsExactly("Main", "Main")
    }

    @Test
    fun `subtitles carry the playlist suffix and drop a missing year`() {
        assertThat(MobileSearchResults.titleSubtitle(2020, "Main")).isEqualTo("2020 · Main")
        assertThat(MobileSearchResults.titleSubtitle(null, "Main")).isEqualTo("Main")
        assertThat(MobileSearchResults.liveSubtitle("News", "Backup")).isEqualTo("News · Backup")
    }

    @Test
    fun `a hit becomes a card keeping its identity`() {
        with(MobileSearchResults) {
            val card = vod(2, "z", year = 1999).toCard()
            assertThat(card.playlistId).isEqualTo(2)
            assertThat(card.titleKey).isEqualTo("z")
            assertThat(card.anchorId).isEqualTo("az")
            assertThat(card.year).isEqualTo(1999)
        }
    }
}
