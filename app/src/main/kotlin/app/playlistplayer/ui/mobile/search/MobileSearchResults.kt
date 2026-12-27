package app.playlistplayer.ui.mobile.search

import app.playlistplayer.feature.search.LiveHit
import app.playlistplayer.feature.search.SearchSection
import app.playlistplayer.feature.search.VodHit
import app.playlistplayer.feature.vod.VodCard

/** A title hit with the name of the playlist it came from. */
internal data class FlatTitle(val hit: VodHit, val playlistName: String)

/** A live hit with the name of the playlist it came from. */
internal data class FlatLive(val hit: LiveHit, val playlistName: String)

/** Pure shaping of search results for the phone's flat result grid (unit tested). */
internal object MobileSearchResults {

    private const val SEPARATOR = " · "

    /** Every hit of every section: the "N results" figure. */
    fun count(sections: List<SearchSection>): Int = sections.sumOf { section ->
        when (section) {
            is SearchSection.Live -> section.groups.sumOf { it.hits.size }
            is SearchSection.Titles -> section.groups.sumOf { it.hits.size }
        }
    }

    /** The section's hits as one list, playlists in their configured order (never mixed up by name). */
    fun titles(section: SearchSection.Titles): List<FlatTitle> =
        section.groups.flatMap { group -> group.hits.map { FlatTitle(it, group.playlist.name) } }

    fun live(section: SearchSection.Live): List<FlatLive> =
        section.groups.flatMap { group -> group.hits.map { FlatLive(it, group.playlist.name) } }

    /** "year · playlist" (a missing year is left out). */
    fun titleSubtitle(year: Int?, playlistName: String): String = join(year?.toString(), playlistName)

    /** "channel group · playlist". */
    fun liveSubtitle(groupName: String, playlistName: String): String = join(groupName, playlistName)

    private fun join(vararg parts: String?): String = parts.filter { !it.isNullOrBlank() }.joinToString(SEPARATOR)

    /** The hit as a library card (artwork, title, versions); search shows no watched or favourite state. */
    fun VodHit.toCard(): VodCard = VodCard(
        playlistId = playlistId,
        kind = kind,
        anchorId = anchorId,
        titleKey = titleKey,
        title = title,
        year = year,
        posterUrl = posterUrl,
        bestQuality = null,
        versionCount = versionCount,
    )
}
