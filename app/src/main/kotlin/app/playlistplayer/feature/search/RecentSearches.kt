package app.playlistplayer.feature.search

import app.playlistplayer.feature.settings.PreferencesRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** Pure list rules for recent searches. */
object RecentSearchList {
    /** [query] first, any earlier copy (ignoring case) removed, at most [max] entries. A blank query changes nothing. */
    fun add(current: List<String>, query: String, max: Int): List<String> {
        val q = query.trim()
        if (q.isEmpty()) return current
        return (listOf(q) + current.filterNot { it.equals(q, ignoreCase = true) }).take(max)
    }
}

/** Where recent searches are kept between launches. */
interface RecentSearchStore {
    /** Newest first. */
    val recents: Flow<List<String>>

    suspend fun record(query: String)

    suspend fun clear()
}

/** [RecentSearchStore] over the app preferences (`AppPreferences.recentSearches`). */
class PreferencesRecentSearchStore(private val preferences: PreferencesRepository) : RecentSearchStore {
    override val recents: Flow<List<String>> = preferences.preferences.map { it.recentSearches }.distinctUntilChanged()

    override suspend fun record(query: String) {
        preferences.addRecentSearch(query)
    }

    override suspend fun clear() {
        preferences.clearRecentSearches()
    }
}
