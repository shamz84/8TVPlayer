package app.playlistplayer.core.sync.household

import androidx.test.core.app.ApplicationProvider
import app.playlistplayer.core.database.AppDatabase
import app.playlistplayer.core.database.PlaylistStore
import app.playlistplayer.core.database.UserDataStore
import app.playlistplayer.core.database.entity.PlaybackProgressEntity
import app.playlistplayer.core.database.entity.TitlePickEntity
import app.playlistplayer.core.model.PlaylistSourceType
import app.playlistplayer.core.network.household.HouseholdItem
import app.playlistplayer.core.network.household.HouseholdRelay
import app.playlistplayer.core.network.household.HouseholdSyncConfig
import app.playlistplayer.core.network.household.HouseholdSyncException
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Two TVs sharing one household list through a relay that merges like `tools/household-sync/Code.gs`. */
@RunWith(RobolectricTestRunner::class)
class HouseholdSyncerTest {
    private val config = HouseholdSyncConfig.of("https://script.google.com/macros/s/test/exec", "k".repeat(43))!!

    /** Newest change per (type, key) wins; returns the full list. */
    private class FakeRelay : HouseholdRelay {
        val items = LinkedHashMap<String, HouseholdItem>()
        val sent = mutableListOf<List<HouseholdItem>>()
        var failWith: HouseholdSyncException? = null

        override suspend fun exchange(config: HouseholdSyncConfig, items: List<HouseholdItem>): List<HouseholdItem> {
            failWith?.let { throw it }
            sent += items
            for (item in items) {
                val id = item.t + "|" + item.k
                val current = this.items[id]
                if (current == null || item.u > current.u) this.items[id] = item
            }
            return this.items.values.toList()
        }
    }

    private class Tv(val db: AppDatabase, val store: UserDataStore, val playlistId: Long, val syncer: HouseholdSyncer, var now: Long)

    private val relay = FakeRelay()
    private val tvs = mutableListOf<Tv>()

    private fun tv(configured: Boolean = true): Tv = runBlocking {
        val db = AppDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        val store = UserDataStore(db)
        val id = PlaylistStore(db).createPlaylist("P", PlaylistSourceType.DRIVE, true, 1)
        lateinit var tv: Tv
        val syncer = HouseholdSyncer(store, config = { if (configured) config else null }, relay = relay, clock = { tv.now })
        tv = Tv(db, store, id, syncer, now = 1_000_000)
        tvs += tv
        tv
    }

    @After
    fun tearDown() = tvs.forEach { it.db.close() }

    private fun Tv.watch(titleKey: String, position: Long, watched: Boolean = false) = runBlocking {
        store.putProgress(
            PlaybackProgressEntity(
                id = "", titleKey = titleKey, season = 1, episode = 2, playlistId = playlistId, kind = "SERIES", label = "Show",
                versionId = "v1", positionMs = position, durationMs = 3_000_000, updatedAt = now, watched = watched,
            ),
        )
    }

    @Test
    fun progressFavouritesAndPicksReachTheOtherTv() = runBlocking<Unit> {
        val lounge = tv()
        val bedroom = tv()
        lounge.watch("s:show", position = 1_200_000)
        lounge.store.setFavourite("SERIES", lounge.playlistId, "s:show", favourite = true, now = lounge.now)
        lounge.store.setFavourite("CHANNEL", lounge.playlistId, "s:1", favourite = true, now = lounge.now)
        lounge.store.setPick(TitlePickEntity("s:show", lounge.playlistId, "v4k", lounge.now))

        assertThat(lounge.syncer.sync(lounge.playlistId)).isEqualTo(HouseholdSyncer.Outcome.Synced(sent = 3, applied = 0))
        val outcome = bedroom.syncer.sync(bedroom.playlistId)

        assertThat(outcome).isEqualTo(HouseholdSyncer.Outcome.Synced(sent = 0, applied = 3))
        assertThat(bedroom.store.progress("s:show", 1, 2)?.positionMs).isEqualTo(1_200_000)
        assertThat(bedroom.store.isFavourite("SERIES", bedroom.playlistId, "s:show")).isTrue()
        assertThat(bedroom.store.isFavourite("CHANNEL", bedroom.playlistId, "s:1")).isFalse()
        assertThat(bedroom.store.pick("s:show")?.versionId).isEqualTo("v4k")
        // Channel favourites never leave the TV.
        assertThat(relay.items.keys.none { it.contains("CHANNEL") }).isTrue()
    }

    @Test
    fun aRemovalOnOneTvRemovesItOnTheOther() = runBlocking<Unit> {
        val lounge = tv()
        val bedroom = tv()
        lounge.store.setFavourite("MOVIE", lounge.playlistId, "m:dune", favourite = true, now = lounge.now)
        lounge.syncer.sync(lounge.playlistId)
        bedroom.syncer.sync(bedroom.playlistId)
        assertThat(bedroom.store.isFavourite("MOVIE", bedroom.playlistId, "m:dune")).isTrue()

        bedroom.now += 60_000
        bedroom.store.setFavourite("MOVIE", bedroom.playlistId, "m:dune", favourite = false, now = bedroom.now)
        bedroom.syncer.sync(bedroom.playlistId)
        lounge.now += 120_000
        lounge.syncer.sync(lounge.playlistId)

        assertThat(lounge.store.isFavourite("MOVIE", lounge.playlistId, "m:dune")).isFalse()
    }

    @Test
    fun laterSyncsOnlySendWhatChanged() = runBlocking<Unit> {
        val lounge = tv()
        lounge.watch("s:a", position = 10)
        lounge.now += HouseholdSyncer.OVERLAP_MS * 3
        lounge.syncer.sync(lounge.playlistId)

        lounge.now += HouseholdSyncer.OVERLAP_MS * 3
        lounge.watch("s:b", position = 20)
        lounge.syncer.sync(lounge.playlistId)

        assertThat(relay.sent.last().map { it.titleKey }).containsExactly("s:b")
    }

    @Test
    fun aFailureIsRecordedAndNothingIsLost() = runBlocking<Unit> {
        val lounge = tv()
        lounge.watch("s:a", position = 10)
        relay.failWith = HouseholdSyncException("Household sync failed: network error (IOException)", HouseholdSyncException.Reason.NETWORK)

        val failed = lounge.syncer.sync(lounge.playlistId)
        assertThat(failed).isInstanceOf(HouseholdSyncer.Outcome.Failed::class.java)
        val state = lounge.store.householdSyncState(lounge.playlistId)!!
        assertThat(state.lastFailureAt).isEqualTo(lounge.now)
        assertThat(state.pushedUpTo).isEqualTo(0)

        relay.failWith = null
        lounge.now += 1_000
        lounge.syncer.sync(lounge.playlistId)
        assertThat(relay.items.keys).containsExactly("progress|" + PlaybackProgressEntity.idOf("s:a", 1, 2))
        assertThat(lounge.store.householdSyncState(lounge.playlistId)?.lastSuccessAt).isEqualTo(lounge.now)
    }

    @Test
    fun aPlaylistWithoutAKeyIsNotSynced() = runBlocking<Unit> {
        val lounge = tv(configured = false)
        lounge.watch("s:a", position = 10)
        assertThat(lounge.syncer.sync(lounge.playlistId)).isEqualTo(HouseholdSyncer.Outcome.NotConfigured)
        assertThat(relay.sent).isEmpty()
    }

    @Test
    fun malformedRemoteItemsAreSkipped() {
        val snapshot = HouseholdSyncer.fromItems(
            listOf(
                HouseholdItem(t = "progress", k = "wrong-id", u = 5, titleKey = "s:a", kind = "SERIES", label = "x", versionId = "v", positionMs = 1, durationMs = 2, watched = false),
                HouseholdItem(t = "progress", k = PlaybackProgressEntity.idOf("s:a", null, null), u = 5, titleKey = "s:a"),
                HouseholdItem(t = "fav", k = "CHANNEL|s:1", u = 5),
                HouseholdItem(t = "unknown", k = "x", u = 5),
                HouseholdItem(t = "pick", k = "m:dune", u = 0, versionId = "v"),
                HouseholdItem(t = "fav", k = "MOVIE|m:dune", u = 5),
            ),
        )
        assertThat(snapshot.progress).isEmpty()
        assertThat(snapshot.picks).isEmpty()
        assertThat(snapshot.favourites.map { it.itemKey }).containsExactly("m:dune")
    }
}
