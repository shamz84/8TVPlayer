package app.playlistplayer.feature.vod

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.playlistplayer.core.consolidation.VodKind
import app.playlistplayer.core.sync.catalog.DetailResult
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

/**
 * A Continue watching card. For TV shows [season]/[episode] name the episode to watch: the one in
 * progress, or the next unwatched one ([upNext]). [fraction] is the saved progress, when any.
 */
data class ContinueCard(
    val card: VodCard,
    val season: Int? = null,
    val episode: Int? = null,
    val fraction: Float? = null,
    val upNext: Boolean = false,
    /** Length of the episode or movie in progress, when saved progress knows it. */
    val durationMs: Long? = null,
)

/** Genre and plot of a title for the info strip; either may be missing. */
data class CardDetails(val genre: String?, val plot: String?)

/**
 * One playlist section (header = playlist name, R25): Trending, Continue watching, Favourites, then
 * the full title list in [sort] order. [titles] is the shown page of [totalTitles]; while [query] is
 * not blank they are the titles whose name matches it (and [totalTitles] counts the matches).
 * [loading] stays true while the playlist's title index is still being built in the background
 * (first sync, upgrade).
 */
data class PlaylistSection(
    val playlist: VodPlaylist,
    val trending: List<VodCard> = emptyList(),
    val continueWatching: List<ContinueCard> = emptyList(),
    val favourites: List<VodCard> = emptyList(),
    val sort: VodSort = VodSort.RECENTLY_ADDED,
    val query: String = "",
    val titles: List<VodCard> = emptyList(),
    val totalTitles: Int = 0,
    val loading: Boolean = false,
    val failed: Boolean = false,
) {
    val hasMore: Boolean get() = titles.size < totalTitles
    val searching: Boolean get() = query.isNotBlank()
}

data class VodBrowseUiState(
    val kind: VodKind,
    val loading: Boolean = true,
    val sections: List<PlaylistSection> = emptyList(),
) {
    // A search with no matches leaves the section's title list empty; that is not an empty catalog.
    val isEmpty: Boolean get() = !loading && sections.all { !it.loading && it.totalTitles == 0 && !it.searching }

    /** TMDB's terms need a visible credit wherever its data shows. */
    val showTmdbCredit: Boolean get() = sections.any { it.trending.isNotEmpty() }
}

/**
 * Movies or TV Shows browse (R12, R25, R32, R33, R35). Per playlist section: Trending (TMDB weekly
 * trending matched to this playlist's catalog), Continue watching, Favourites, then every merged
 * title (parental-hidden ones excluded) in the section's persisted [VodSort], paged by [pageSize].
 * [setQuery] narrows that last list to titles whose name matches, after [searchDebounceMs].
 *
 * Every read is an indexed query on the precomputed title index ([VodCatalogRepository]); this
 * ViewModel never groups or sorts the catalog. [changes] (index rebuilt after a catalog sync)
 * reloads the screen. TV shows' "next episode" uses cached series info; a show in Continue
 * watching whose info was never cached on this device (progress synced from another TV) gets
 * it fetched once in the background, at most [MAX_NEXT_FETCHES] shows per load. The rest of
 * the catalog is never fetched while browsing.
 */
class VodBrowseViewModel(
    val kind: VodKind,
    private val repository: VodCatalogRepository,
    private val trending: TrendingProvider? = null,
    private val progress: PlaybackProgressRepository? = null,
    private val seriesInfo: SeriesInfoLoader? = null,
    private val sortStore: VodSortStore = InMemoryVodSortStore(),
    private val pageSize: Int = DEFAULT_PAGE_SIZE,
    private val rowLimit: Int = DEFAULT_ROW_LIMIT,
    private val favourites: FavouritesStore? = null,
    private val searchDebounceMs: Long = SEARCH_DEBOUNCE_MS,
    changes: Flow<Unit> = emptyFlow(),
) : ViewModel() {

    private val mutableState = MutableStateFlow(VodBrowseUiState(kind))
    val state: StateFlow<VodBrowseUiState> = mutableState.asStateFlow()

    /** A loaded section: its hidden categories and the cards shown so far for [sort] and [query]. */
    private class Loaded(val hidden: Set<String>, var sort: VodSort, var cards: List<VodCard>, var total: Int) {
        var paging: Job? = null

        /** The trimmed name filter the shown [cards] answer; empty = the whole catalog. */
        var query: String = ""
    }

    private val loaded = HashMap<Long, Loaded>()
    private var refreshJob: Job? = null
    private val continueJobs = HashMap<Long, Job>()
    private val searchJobs = HashMap<Long, Job>()
    private val favouriteJobs = HashMap<Long, Job>()

    /** The latest favourites of every kind and playlist; each section picks its own. */
    private var favouriteRefs: Set<FavouriteRef> = emptySet()

    /** The user's watched/progress state of the section's movies, laid over the cards. */
    private var overlay: ProgressOverlay = ProgressOverlay.EMPTY

    /** Genre and plot looked up for the info strip, by `playlistId:titleKey` (bounded). */
    private val detailCache = object : LinkedHashMap<String, CardDetails>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CardDetails>?): Boolean = size > DETAIL_CACHE_SIZE
    }

    /** True when watched state and progress can be changed (a progress repository is wired). */
    val canTrackProgress: Boolean get() = progress != null

    /** True when favourites can be changed (a favourites store is wired). */
    val canFavourite: Boolean get() = favourites != null

    /** Shows whose series info was fetched for an Up next card (once per screen). */
    private val nextInfoRequested = HashSet<Pair<Long, String>>()

    init {
        refresh()
        viewModelScope.launch { changes.collect { refresh() } }
        favourites?.let { store ->
            viewModelScope.launch {
                store.observe().collect { refs ->
                    favouriteRefs = refs
                    redecorateAll()
                    loaded.forEach { (playlistId, l) -> launchFavourites(playlistId, l.hidden) }
                }
            }
        }
    }

    fun refresh() {
        refreshJob?.cancel()
        continueJobs.values.forEach { it.cancel() }
        continueJobs.clear()
        searchJobs.values.forEach { it.cancel() }
        searchJobs.clear()
        favouriteJobs.values.forEach { it.cancel() }
        favouriteJobs.clear()
        loaded.values.forEach { it.paging?.cancel() }
        refreshJob = viewModelScope.launch {
            loaded.clear()
            mutableState.value = VodBrowseUiState(kind, loading = true)
            val playlists = repository.playlists()
            val sorts = playlists.associate { p -> p.id to (readSort(p.id) ?: VodSort.RECENTLY_ADDED) }
            mutableState.value = VodBrowseUiState(
                kind,
                loading = false,
                sections = playlists.map { PlaylistSection(it, sort = sorts.getValue(it.id), loading = true) },
            )
            val trendingList: Deferred<List<TrendingEntry>?> = async { loadTrending() }
            playlists.forEach { p -> launch { loadSection(p.id, trendingList) } }
        }
    }

    /** Re-reads Continue watching (e.g. when the screen shows again after playback). */
    fun refreshContinueWatching() {
        viewModelScope.launch {
            reloadOverlay()
            redecorateAll()
        }
        loaded.forEach { (playlistId, l) -> launchContinue(playlistId, l.hidden) }
    }

    /** Removes a title started by mistake from Continue watching (its unfinished progress). */
    fun removeFromContinue(playlistId: Long, titleKey: String) {
        val repo = progress ?: return
        viewModelScope.launch {
            repo.resetUnfinished(titleKey)
            afterProgressChange(playlistId)
        }
    }

    /** Marks a movie watched or unwatched by hand (TV shows are marked per episode on their page). */
    fun markWatched(card: VodCard, watched: Boolean) {
        val repo = progress ?: return
        if (card.kind != VodKind.MOVIE) return
        viewModelScope.launch {
            try {
                val key = ProgressKey(card.titleKey)
                if (watched) {
                    repo.markWatched(key, card.playlistId, card.kind, card.title, card.anchorId, (card.durationMinutes ?: 0) * 60_000L)
                } else {
                    repo.clear(key)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            afterProgressChange(card.playlistId)
        }
    }

    /** Forgets the saved progress of a title (a movie's position, or a show's unfinished episodes). */
    fun resetProgress(card: VodCard) {
        val repo = progress ?: return
        viewModelScope.launch {
            try {
                if (card.kind == VodKind.MOVIE) repo.clear(ProgressKey(card.titleKey)) else repo.resetUnfinished(card.titleKey)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            afterProgressChange(card.playlistId)
        }
    }

    /** Adds or removes the title from the favourites; the cards and the row follow the store. */
    fun toggleFavourite(card: VodCard) {
        val store = favourites ?: return
        viewModelScope.launch {
            try {
                store.setFavourite(favouriteRef(card), !isFavourite(card))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Unchanged; the card keeps its heart.
            }
        }
    }

    /**
     * Genre and plot of a TV show for the info strip (cached catalog rows, no network). Movies carry
     * neither in the catalog (they come from get_vod_info on the detail page), so they return null.
     */
    suspend fun cardDetails(card: VodCard): CardDetails? {
        if (card.kind != VodKind.SERIES) return null
        val slot = "${card.playlistId}:${card.titleKey}"
        detailCache[slot]?.let { return it.takeIf { d -> d.genre != null || d.plot != null } }
        val found = try {
            repository.title(card.playlistId, card.kind, card.anchorId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        val details = CardDetails(found?.genre, found?.plot)
        detailCache[slot] = details
        return details.takeIf { it.genre != null || it.plot != null }
    }

    private suspend fun afterProgressChange(playlistId: Long) {
        reloadOverlay()
        redecorateAll()
        loaded[playlistId]?.let { launchContinue(playlistId, it.hidden) }
    }

    private suspend fun reloadOverlay() {
        val repo = progress ?: return
        overlay = try {
            ProgressOverlay.from(repo.recent(OVERLAY_SCAN), kind)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
    }

    private fun favouriteRef(card: VodCard) =
        FavouriteRef(if (card.kind == VodKind.MOVIE) FavouriteKind.MOVIE else FavouriteKind.SERIES, card.playlistId, card.titleKey)

    private fun isFavourite(card: VodCard): Boolean = favouriteRef(card) in favouriteRefs

    private fun decorate(card: VodCard): VodCard = card.withUserState(overlay[card.playlistId, card.titleKey], isFavourite(card))

    private fun decorated(section: PlaylistSection): PlaylistSection {
        if (progress == null && favourites == null) return section
        return section.copy(
            trending = section.trending.map(::decorate),
            continueWatching = section.continueWatching.map { it.copy(card = decorate(it.card)) },
            favourites = section.favourites.map(::decorate),
            titles = section.titles.map(::decorate),
        )
    }

    private fun redecorateAll() {
        mutableState.update { s -> s.copy(sections = s.sections.map(::decorated)) }
    }

    /** Shows the next page of a section's full list. */
    fun loadMore(playlistId: Long) {
        val l = loaded[playlistId] ?: return
        if (l.cards.size >= l.total || l.paging?.isActive == true) return
        val sort = l.sort
        val query = l.query
        val offset = l.cards.size
        l.paging = viewModelScope.launch {
            val page = try {
                fetchPage(playlistId, l, sort, query, offset)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            if (l.sort != sort || l.query != query || l.cards.size != offset || loaded[playlistId] !== l) return@launch
            l.cards = l.cards + page
            // Fewer rows than counted (the index changed underneath): stop paging.
            if (page.size < pageSize) l.total = l.cards.size
            publishTitles(playlistId, l)
        }
    }

    /** Switches a section's sort; the choice persists per section. */
    fun setSort(playlistId: Long, sort: VodSort) {
        updateSection(playlistId) { it.copy(sort = sort) }
        viewModelScope.launch {
            try {
                sortStore.setSort(kind, playlistId, sort)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Not persisted; the in-session choice still applies.
            }
            reloadFirstPage(playlistId, sort)
        }
    }

    private suspend fun reloadFirstPage(playlistId: Long, sort: VodSort) {
        val l = loaded[playlistId] ?: return
        l.paging?.cancel()
        l.sort = sort
        val query = l.query
        val first = try {
            fetchPage(playlistId, l, sort, query, 0)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        if (l.sort != sort || l.query != query || loaded[playlistId] !== l) return
        l.cards = first
        publishTitles(playlistId, l)
    }

    /**
     * Filters a section's full list to titles whose name matches [query] (blank = every title). The
     * field's text shows at once; the list follows after [searchDebounceMs] of no typing.
     */
    fun setQuery(playlistId: Long, query: String) {
        updateSection(playlistId) { it.copy(query = query) }
        searchJobs[playlistId]?.cancel()
        searchJobs[playlistId] = viewModelScope.launch {
            if (searchDebounceMs > 0) delay(searchDebounceMs)
            applyQuery(playlistId, query.trim())
        }
    }

    private suspend fun applyQuery(playlistId: Long, query: String) {
        val l = loaded[playlistId] ?: return
        l.paging?.cancel()
        l.query = query
        val sort = l.sort
        val first: List<VodCard>
        val total: Int
        try {
            first = fetchPage(playlistId, l, sort, query, 0)
            total = if (query.isEmpty()) {
                repository.count(playlistId, kind, l.hidden)
            } else {
                repository.searchCount(playlistId, kind, query, l.hidden)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        if (l.query != query || l.sort != sort || loaded[playlistId] !== l) return
        l.cards = first
        l.total = total
        publishTitles(playlistId, l)
    }

    /** [pageSize] titles of the section's list from [offset]: the catalog, or the matches of [query]. */
    private suspend fun fetchPage(playlistId: Long, l: Loaded, sort: VodSort, query: String, offset: Int): List<VodCard> =
        if (query.isEmpty()) {
            repository.page(playlistId, kind, sort, l.hidden, offset, pageSize)
        } else {
            repository.search(playlistId, kind, query, sort, l.hidden, offset, pageSize)
        }

    private suspend fun readSort(playlistId: Long): VodSort? = try {
        sortStore.sort(kind, playlistId)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private suspend fun loadTrending(): List<TrendingEntry>? = try {
        trending?.trending(kind)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        null
    }

    private suspend fun loadSection(playlistId: Long, trendingList: Deferred<List<TrendingEntry>?>) {
        val l = try {
            // Still building in the background: stay "loading"; [changes] reloads once it is ready.
            if (repository.isIndexPending(playlistId)) return
            val hidden = repository.hiddenCategories(playlistId, kind)
            val sort = sectionSort(playlistId)
            val total = repository.count(playlistId, kind, hidden)
            val first = repository.page(playlistId, kind, sort, hidden, 0, pageSize)
            Loaded(hidden, sort, first, total).also { loaded[playlistId] = it }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            updateSection(playlistId) { it.copy(loading = false, failed = true) }
            return
        }
        reloadOverlay()
        updateSection(playlistId) { it.copy(loading = false, titles = l.cards, totalTitles = l.total) }
        // A sort chosen while the first page loaded wins.
        sectionSort(playlistId).takeIf { it != l.sort }?.let { reloadFirstPage(playlistId, it) }
        launchContinue(playlistId, l.hidden)
        launchFavourites(playlistId, l.hidden)
        val entries = trendingList.await() ?: return
        val cards = try {
            repository.trending(playlistId, kind, entries, l.hidden, rowLimit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return
        }
        updateSection(playlistId) { it.copy(trending = cards) }
    }

    /** Shows the section's favourited titles (still in the catalog, not parental-hidden), A–Z. */
    private fun launchFavourites(playlistId: Long, hidden: Set<String>) {
        if (favourites == null) return
        favouriteJobs[playlistId]?.cancel()
        favouriteJobs[playlistId] = viewModelScope.launch {
            val refKind = if (kind == VodKind.MOVIE) FavouriteKind.MOVIE else FavouriteKind.SERIES
            val keys = favouriteRefs.filter { it.kind == refKind && it.playlistId == playlistId }.map { it.key }
            val cards = try {
                repository.cards(playlistId, kind, keys, hidden).values.sortedBy { it.title.lowercase() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            updateSection(playlistId) { it.copy(favourites = cards) }
        }
    }

    private fun launchContinue(playlistId: Long, hidden: Set<String>) {
        val repo = progress ?: return
        continueJobs[playlistId]?.cancel()
        continueJobs[playlistId] = viewModelScope.launch {
            val missingInfo = ArrayList<String>()
            val cards = try {
                continueCards(repo, playlistId, hidden, missingInfo)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            updateSection(playlistId) { it.copy(continueWatching = cards) }

            // Finished shows without cached info (watched on another TV): fetch their info, then
            // rebuild the row so their Up next cards appear.
            val toFetch = missingInfo.distinct().filter { (playlistId to it) !in nextInfoRequested }.take(MAX_NEXT_FETCHES)
            toFetch.forEach { nextInfoRequested += playlistId to it }
            if (toFetch.isEmpty()) return@launch
            var fetched = false
            for (titleKey in toFetch) fetched = fetchSeriesInfo(playlistId, titleKey) || fetched
            if (!fetched) return@launch
            val again = try {
                continueCards(repo, playlistId, hidden, ArrayList())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                return@launch
            }
            updateSection(playlistId) { it.copy(continueWatching = again) }
        }
    }

    /** Loads (and caches) series info for [titleKey]'s first source series that loads. */
    private suspend fun fetchSeriesInfo(playlistId: Long, titleKey: String): Boolean {
        val loader = seriesInfo ?: return false
        for (itemId in repository.versionIds(playlistId, titleKey)) {
            val seriesId = itemId.toLongOrNull() ?: continue
            val result = try {
                loader.load(playlistId, seriesId, forceRefresh = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            if (result is DetailResult.Loaded) return true
        }
        return false
    }

    /** [missingInfo] collects finished shows whose next episode is unknown for want of cached info. */
    private suspend fun continueCards(
        repo: PlaybackProgressRepository,
        playlistId: Long,
        hidden: Set<String>,
        missingInfo: MutableList<String>,
    ): List<ContinueCard> {
        val candidates = repo.recent(RECENT_SCAN).filter { it.playlistId == playlistId && it.kind == kind }
        if (candidates.isEmpty()) return emptyList()
        // Only titles still in the catalog and not parental-hidden (one indexed lookup).
        val byKey = repository.cards(playlistId, kind, candidates.map { it.key.titleKey }.distinct(), hidden)
        val recent = candidates.filter { it.key.titleKey in byKey }
        return when (kind) {
            VodKind.MOVIE -> recent
                .filter { PlaybackProgressRepository.isResumable(it.positionMs, it.durationMs) && !it.isWatched }
                .distinctBy { it.key.titleKey }
                .take(rowLimit)
                .map { ContinueCard(byKey.getValue(it.key.titleKey), fraction = it.fraction.toFloat().coerceIn(0f, 1f), durationMs = it.durationMs.takeIf { d -> d > 0 }) }
            VodKind.SERIES -> {
                // The newest entry per show decides: unfinished → that episode; finished → the next one.
                val latest = recent.filter { it.key.season != null && it.key.episode != null }.distinctBy { it.key.titleKey }
                val out = ArrayList<ContinueCard>()
                for (p in latest) {
                    if (out.size >= rowLimit) break
                    val card = byKey.getValue(p.key.titleKey)
                    if (!p.isWatched) {
                        val fraction = p.fraction.toFloat().coerceIn(0f, 1f).takeIf { PlaybackProgressRepository.isResumable(p.positionMs, p.durationMs) }
                        out += ContinueCard(card, p.key.season, p.key.episode, fraction, durationMs = p.durationMs.takeIf { it > 0 })
                        continue
                    }
                    val lookup = nextEpisode(playlistId, card.titleKey, p.key.season!!, p.key.episode!!)
                    if (!lookup.infoCached) missingInfo += card.titleKey
                    val next = lookup.next ?: continue
                    if (repo.isWatched(ProgressKey(card.titleKey, next.first, next.second))) continue
                    out += ContinueCard(card, next.first, next.second, upNext = true)
                }
                out
            }
        }
    }

    /**
     * The episode after (season, episode) across the show's source series, from their **cached**
     * info only: get_series_info runs when a series is opened, never while browsing. A show
     * without cached info gets no "next" card.
     */
    private suspend fun nextEpisode(playlistId: Long, titleKey: String, season: Int, episode: Int): NextLookup {
        val loader = seriesInfo ?: return NextLookup(null, infoCached = true)
        val order = compareBy<Pair<Int, Int>>({ it.first }, { it.second })
        val current = season to episode
        var best: Pair<Int, Int>? = null
        var anyCached = false
        for (itemId in repository.versionIds(playlistId, titleKey)) {
            val seriesId = itemId.toLongOrNull() ?: continue
            val details = loader.cached(playlistId, seriesId) ?: continue
            anyCached = true
            // Same numbering as the series screen: a missing episode number is its position in the season.
            val positionInSeason = HashMap<Int, Int>()
            details.episodes.sortedBy { it.sortOrder }
                .map { e ->
                    val n = (positionInSeason[e.season] ?: 0) + 1
                    positionInSeason[e.season] = n
                    e.season to (e.episodeNum ?: n)
                }
                // Specials (season 0) are never "next".
                .filter { it.first > 0 && order.compare(it, current) > 0 }
                .minWithOrNull(order)
                ?.let { candidate -> if (best == null || order.compare(candidate, best!!) < 0) best = candidate }
            if (best != null) break
        }
        return NextLookup(best, anyCached)
    }

    /** The next episode, if known; [infoCached] is false when no source series had cached info. */
    private class NextLookup(val next: Pair<Int, Int>?, val infoCached: Boolean)

    private fun sectionSort(playlistId: Long): VodSort =
        state.value.sections.firstOrNull { it.playlist.id == playlistId }?.sort ?: VodSort.RECENTLY_ADDED

    private fun publishTitles(playlistId: Long, l: Loaded) {
        updateSection(playlistId) { it.copy(titles = l.cards, totalTitles = l.total) }
    }

    private fun updateSection(playlistId: Long, change: (PlaylistSection) -> PlaylistSection) {
        mutableState.update { s ->
            s.copy(sections = s.sections.map { if (it.playlist.id == playlistId) decorated(change(it)) else it })
        }
    }

    companion object {
        const val DEFAULT_PAGE_SIZE: Int = 60
        const val DEFAULT_ROW_LIMIT: Int = 20

        /** Typing pause before the list is re-queried. */
        const val SEARCH_DEBOUNCE_MS: Long = 250
        private const val RECENT_SCAN: Int = 500
        private const val OVERLAY_SCAN: Int = 5000
        private const val DETAIL_CACHE_SIZE: Int = 120

        /** Shows per load whose series info may be fetched for an Up next card. */
        const val MAX_NEXT_FETCHES: Int = 5
    }
}
