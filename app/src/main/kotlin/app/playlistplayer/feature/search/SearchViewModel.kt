package app.playlistplayer.feature.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Result sections, in display order. */
enum class SearchSectionKind { LIVE, MOVIES, SERIES }

/** One section (Live / Movies / Series) with its hits grouped under each playlist's name. */
sealed interface SearchSection {
    val kind: SearchSectionKind

    data class Live(val groups: List<PlaylistHits<LiveHit>>) : SearchSection {
        override val kind: SearchSectionKind get() = SearchSectionKind.LIVE
    }

    data class Titles(override val kind: SearchSectionKind, val groups: List<PlaylistHits<VodHit>>) : SearchSection
}

sealed interface SearchUiState {
    /** No query yet: show the input hint. */
    data object Idle : SearchUiState

    data class Searching(val query: String) : SearchUiState

    data class Results(val query: String, val sections: List<SearchSection>) : SearchUiState

    /**
     * Nothing visible matched. The same state whether or not locked content matched, so it never
     * reveals hidden groups.
     */
    data class NoResults(val query: String) : SearchUiState

    /** Search failed; the message is generic (exception text is never shown). */
    data class Error(val query: String) : SearchUiState
}

/** A brief message the screen shows after Menu (favourite) on a result. */
data class SearchNotice(val channelName: String, val change: Change) {
    enum class Change { ADDED, REMOVED, FAILED }
}

/**
 * Global search (U11). Typing updates [query] immediately; the search runs [debounceMillis]
 * after the last keystroke, cancelling an older one still in flight. Visibility changes
 * (parental unlock/lock) re-run the current query.
 */
@OptIn(FlowPreview::class, ExperimentalCoroutinesApi::class)
class SearchViewModel(
    private val repository: SearchEngine,
    visibilityChanges: Flow<Unit> = flowOf(Unit),
    private val debounceMillis: Long = DEFAULT_DEBOUNCE_MS,
    /** Recent searches; null hides that idle-state row. */
    private val recentStore: RecentSearchStore? = null,
    /** Catch-up / now playing / favourite for live results; null shows plain channel cards. */
    private val liveInfo: SearchLiveInfo? = null,
    /** "Trending now" poster row for the idle state; null hides it. */
    private val trendingSource: SearchTrendingSource? = null,
) : ViewModel() {
    private val mutableQuery = MutableStateFlow("")
    val query: StateFlow<String> = mutableQuery.asStateFlow()

    private val retries = MutableStateFlow(0)

    private val mutableExtras = MutableStateFlow<Map<String, LiveHitExtra>>(emptyMap())

    /** Per live hit ([extraKey]): catch-up, now playing, favourite. Fills in after the results appear. */
    val liveExtras: StateFlow<Map<String, LiveHitExtra>> = mutableExtras.asStateFlow()

    private val mutableNotice = MutableStateFlow<SearchNotice?>(null)
    val notice: StateFlow<SearchNotice?> = mutableNotice.asStateFlow()

    /** Recent searches, newest first (empty without a store). */
    val recents: StateFlow<List<String>> = (recentStore?.recents ?: flowOf(emptyList<String>()))
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val mutableTrending = MutableStateFlow<List<VodHit>>(emptyList())

    /** Trending titles for the idle state (empty when unavailable). */
    val trending: StateFlow<List<VodHit>> = mutableTrending.asStateFlow()

    init {
        trendingSource?.let { source ->
            viewModelScope.launch {
                mutableTrending.value = try {
                    source.trending()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    emptyList()
                }
            }
        }
    }

    val state: StateFlow<SearchUiState> = combine(
        mutableQuery.debounce { if (it.isBlank()) 0 else debounceMillis }.map { it.trim() }.distinctUntilChanged(),
        visibilityChanges.onStart { emit(Unit) },
        retries,
    ) { q, _, _ -> q }
        .transformLatest { q ->
            if (q.isEmpty()) {
                emit(SearchUiState.Idle)
                return@transformLatest
            }
            emit(SearchUiState.Searching(q))
            mutableExtras.value = emptyMap()
            val outcome = run(q)
            emit(outcome)
            if (outcome is SearchUiState.Results) loadExtras(outcome)
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, SearchUiState.Idle)

    fun onQueryChange(text: String) {
        mutableQuery.value = text.take(MAX_QUERY_LENGTH)
    }

    fun clear() {
        mutableQuery.value = ""
    }

    fun retry() {
        retries.value++
    }

    /** Saves the current query as a recent search; call when a result is opened. */
    fun recordRecent() {
        val store = recentStore ?: return
        val q = mutableQuery.value.trim()
        if (q.isEmpty()) return
        viewModelScope.launch { runCatchingNonCancel { store.record(q) } }
    }

    fun clearRecents() {
        val store = recentStore ?: return
        viewModelScope.launch { runCatchingNonCancel { store.clear() } }
    }

    /** Menu on a live result: flips the channel's favourite state and posts a [SearchNotice]. */
    fun toggleFavourite(hit: LiveHit) {
        val info = liveInfo ?: return
        viewModelScope.launch {
            val now = try {
                info.toggleFavourite(hit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            if (now == null) {
                mutableNotice.value = SearchNotice(hit.name, SearchNotice.Change.FAILED)
            } else {
                mutableExtras.update { it + (hit.extraKey() to (it[hit.extraKey()] ?: LiveHitExtra()).copy(favourite = now)) }
                mutableNotice.value = SearchNotice(hit.name, if (now) SearchNotice.Change.ADDED else SearchNotice.Change.REMOVED)
            }
        }
    }

    fun dismissNotice() {
        mutableNotice.value = null
    }

    /** Fills [liveExtras] for the first [MAX_ENRICHED_LIVE_HITS] live hits, in display order. */
    private suspend fun loadExtras(results: SearchUiState.Results) {
        val info = liveInfo ?: return
        val hits = results.sections.filterIsInstance<SearchSection.Live>()
            .flatMap { section -> section.groups.flatMap { it.hits } }
            .take(MAX_ENRICHED_LIVE_HITS)
        for (hit in hits) {
            val extra = try {
                info.info(hit)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                continue
            }
            mutableExtras.update { it + (hit.extraKey() to extra) }
        }
    }

    private inline fun runCatchingNonCancel(block: () -> Unit) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Best effort: recent searches are a convenience.
        }
    }

    private suspend fun run(q: String): SearchUiState = try {
        val results = repository.search(q)
        if (results.isEmpty) {
            SearchUiState.NoResults(q)
        } else {
            SearchUiState.Results(
                q,
                buildList {
                    if (results.live.isNotEmpty()) add(SearchSection.Live(results.live))
                    if (results.movies.isNotEmpty()) add(SearchSection.Titles(SearchSectionKind.MOVIES, results.movies))
                    if (results.series.isNotEmpty()) add(SearchSection.Titles(SearchSectionKind.SERIES, results.series))
                },
            )
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        SearchUiState.Error(q)
    }

    companion object {
        const val DEFAULT_DEBOUNCE_MS: Long = 250
        const val MAX_QUERY_LENGTH: Int = 80
        const val MAX_ENRICHED_LIVE_HITS: Int = 24
    }
}
