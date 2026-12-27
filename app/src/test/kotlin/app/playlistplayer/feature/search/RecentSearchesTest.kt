package app.playlistplayer.feature.search

import app.playlistplayer.feature.settings.InMemorySecretSlotStore
import app.playlistplayer.feature.settings.PreferencesRepository
import app.playlistplayer.feature.settings.SecretSlotPreferencesStorage
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test

class RecentSearchesTest {

    @Test
    fun `newest first, duplicates collapse ignoring case, capped`() {
        var list = emptyList<String>()
        for (q in listOf("news", "sport", "News ", "film")) list = RecentSearchList.add(list, q, max = 3)
        assertThat(list).containsExactly("film", "News", "sport").inOrder()
        list = RecentSearchList.add(list, "kids", max = 3)
        assertThat(list).containsExactly("kids", "film", "News").inOrder()
    }

    @Test
    fun `a blank query changes nothing`() {
        assertThat(RecentSearchList.add(listOf("a"), "   ", max = 8)).containsExactly("a")
    }

    @Test
    fun `preferences store records, persists across instances and clears`() = runTest {
        val slots = InMemorySecretSlotStore()
        val first = PreferencesRecentSearchStore(PreferencesRepository(SecretSlotPreferencesStorage(slots)))
        first.record("harbour")
        first.record("Pitch side")
        val reopened = PreferencesRecentSearchStore(PreferencesRepository(SecretSlotPreferencesStorage(slots)))
        assertThat(reopened.recents.first()).containsExactly("Pitch side", "harbour").inOrder()
        reopened.clear()
        assertThat(reopened.recents.first()).isEmpty()
    }

    @Test
    fun `at most eight are kept`() = runTest {
        val store = PreferencesRecentSearchStore(PreferencesRepository(SecretSlotPreferencesStorage(InMemorySecretSlotStore())))
        for (i in 1..12) store.record("query $i")
        val recents = store.recents.first()
        assertThat(recents).hasSize(8)
        assertThat(recents.first()).isEqualTo("query 12")
    }
}
