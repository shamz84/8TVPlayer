package app.playlistplayer.feature.search

import app.playlistplayer.core.consolidation.VodKind
import app.playlistplayer.feature.live.FavouritesRepository
import app.playlistplayer.feature.live.LiveChannelSource
import app.playlistplayer.feature.live.NowNextSource
import app.playlistplayer.feature.vod.TrendingProvider
import app.playlistplayer.feature.vod.VodCatalogRepository
import kotlin.coroutines.cancellation.CancellationException

/** Stable key of a live hit within one result set. */
fun LiveHit.extraKey(): String = "$playlistId:$ordinal"

/** What a live result card adds to the indexed row: catch-up, a favourite star, the programme on now. */
data class LiveHitExtra(
    val catchup: Boolean = false,
    val nowPlaying: String? = null,
    val favourite: Boolean = false,
)

/** Looks up [LiveHitExtra] for a live hit and toggles its favourite state. */
interface SearchLiveInfo {
    suspend fun info(hit: LiveHit): LiveHitExtra

    /** The new favourite state, or null when the channel can't be favourited. */
    suspend fun toggleFavourite(hit: LiveHit): Boolean?
}

/**
 * [SearchLiveInfo] over the live channel source (archive window), now/next and
 * [FavouritesRepository]. Failures degrade to "no extra info" and never break the results.
 */
class ChannelSearchLiveInfo(
    private val channels: LiveChannelSource,
    private val nowNext: NowNextSource,
    private val favourites: FavouritesRepository,
) : SearchLiveInfo {
    override suspend fun info(hit: LiveHit): LiveHitExtra {
        val catchup = safe { (channels.channel(hit.playlistId, hit.ordinal)?.archiveDays ?: 0) > 0 } ?: false
        val now = safe { nowNext.nowNext(hit.playlistId, hit.ordinal).now?.title?.trim()?.takeIf { it.isNotEmpty() } }
        val favourite = safe { favourites.isChannelFavourite(hit.playlistId, hit.ordinal) } ?: false
        return LiveHitExtra(catchup = catchup, nowPlaying = now, favourite = favourite)
    }

    override suspend fun toggleFavourite(hit: LiveHit): Boolean? {
        val exists = safe { channels.channel(hit.playlistId, hit.ordinal) != null } ?: false
        if (!exists) return null
        return safe { favourites.toggleChannelFavourite(hit.playlistId, hit.ordinal) }
    }

    private suspend fun <T> safe(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }
}

/** Idle-state "Trending now" titles (TMDB weekly trending matched to the catalogs). */
fun interface SearchTrendingSource {
    suspend fun trending(): List<VodHit>
}

/**
 * Trending movies that exist in the playlists' catalogs, in TMDB rank order, across playlists in
 * their listed order. Empty (row hidden) without a TMDB key, a failed fetch or a catalog still indexing.
 */
class CatalogTrendingSource(
    private val provider: TrendingProvider,
    private val repository: VodCatalogRepository,
    private val playlists: suspend () -> List<SearchPlaylist>,
    private val limit: Int = DEFAULT_LIMIT,
) : SearchTrendingSource {
    override suspend fun trending(): List<VodHit> {
        val entries = try {
            provider.trending(VodKind.MOVIE)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }.orEmpty()
        if (entries.isEmpty()) return emptyList()
        val out = ArrayList<VodHit>()
        for (playlist in playlists()) {
            if (out.size >= limit) break
            try {
                if (repository.isIndexPending(playlist.id)) continue
                val hidden = repository.hiddenCategories(playlist.id, VodKind.MOVIE)
                repository.trending(playlist.id, VodKind.MOVIE, entries, hidden, limit - out.size).forEach { card ->
                    out += VodHit(card.playlistId, card.kind, card.titleKey, card.anchorId, card.title, card.year, card.posterUrl, card.versionCount)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // One playlist failing never hides the others.
            }
        }
        return out
    }

    companion object {
        const val DEFAULT_LIMIT: Int = 12
    }
}
