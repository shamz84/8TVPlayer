package app.playlistplayer.core.sync.household

import androidx.test.core.app.ApplicationProvider
import app.playlistplayer.core.database.AppDatabase
import app.playlistplayer.core.database.PlaylistStore
import app.playlistplayer.core.database.UserDataStore
import app.playlistplayer.core.database.entity.PlaybackProgressEntity
import app.playlistplayer.core.database.entity.TitlePickEntity
import app.playlistplayer.core.model.PlaylistSourceType
import app.playlistplayer.core.network.household.AppDataFile
import app.playlistplayer.core.network.household.HouseholdDoc
import app.playlistplayer.core.network.household.HouseholdItem
import app.playlistplayer.core.network.household.HouseholdSyncException
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Two TVs signed in to one Google account, sharing a list file in its app folder. */
@RunWith(RobolectricTestRunner::class)
class HouseholdSyncerTest {
    /** The account's app folder: one file per name. */
    private class FakeRemote : HouseholdRemote {
        val files = LinkedHashMap<String, HouseholdDoc>()
        var writes = 0
        var failWith: HouseholdSyncException? = null

        override suspend fun read(name: String): AppDataFile? {
            failWith?.let { throw it }
            return files[name]?.let { AppDataFile(name, it) }
        }

        override suspend fun write(existing: AppDataFile?, name: String, doc: HouseholdDoc) {
            failWith?.let { throw it }
            writes++
            files[name] = doc
        }

        fun items(): List<HouseholdItem> = files[FILE].let { it?.items.orEmpty() }
    }

    private class Tv(val db: AppDatabase, val store: UserDataStore, val playlistId: Long, val syncer: HouseholdSyncer, var now: Long)

    private val remote = FakeRemote()
    private val tvs = mutableListOf<Tv>()

    private fun tv(signedIn: Boolean = true): Tv = runBlocking {
        val db = AppDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        val store = UserDataStore(db)
        val id = PlaylistStore(db).createPlaylist("P", PlaylistSourceType.DRIVE, true, 1)
        lateinit var tv: Tv
        val syncer = HouseholdSyncer(store, remote, fileName = { FILE }, isSignedIn = { signedIn }, clock = { tv.now })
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
        assertThat(remote.items().none { it.k.contains("CHANNEL") }).isTrue()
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
    fun aListOverwrittenByAnotherTvAtTheSameMomentHealsOnTheNextSync() = runBlocking<Unit> {
        val lounge = tv()
        lounge.watch("s:a", position = 10)
        lounge.syncer.sync(lounge.playlistId)
        // Another TV wrote an older copy over it at the same moment.
        remote.files[FILE] = HouseholdDoc()

        lounge.now += 1_000
        lounge.syncer.sync(lounge.playlistId)
        assertThat(remote.items().map { it.titleKey }).containsExactly("s:a")
    }

    @Test
    fun anUnchangedListIsNotWrittenAgain() = runBlocking<Unit> {
        val lounge = tv()
        lounge.watch("s:a", position = 10)
        lounge.syncer.sync(lounge.playlistId)
        val writes = remote.writes
        lounge.now += 1_000
        assertThat(lounge.syncer.sync(lounge.playlistId)).isEqualTo(HouseholdSyncer.Outcome.Synced(sent = 0, applied = 0))
        assertThat(remote.writes).isEqualTo(writes)
    }

    @Test
    fun mergeKeepsTheNewestChangeAndDropsOldRemovals() {
        val now = HouseholdSyncer.TOMBSTONE_TTL_MS * 2
        val merged = HouseholdSyncer.merge(
            remote = listOf(HouseholdItem(t = "pick", k = "a", u = 10, versionId = "old"), HouseholdItem(t = "fav", k = "MOVIE|x", u = 1, d = true)),
            local = listOf(HouseholdItem(t = "pick", k = "a", u = 20, versionId = "new"), HouseholdItem(t = "pick", k = "b", u = 5, versionId = "v")),
            now = now,
        )
        assertThat(merged.map { it.k to it.versionId }).containsExactly("a" to "new", "b" to "v")
    }

    @Test
    fun aFailureIsRecordedAndNothingIsLost() = runBlocking<Unit> {
        val lounge = tv()
        lounge.watch("s:a", position = 10)
        remote.failWith = HouseholdSyncException("Watch sync failed: network error (IOException)", HouseholdSyncException.Reason.NETWORK)

        val failed = lounge.syncer.sync(lounge.playlistId)
        assertThat(failed).isInstanceOf(HouseholdSyncer.Outcome.Failed::class.java)
        val state = lounge.store.householdSyncState(lounge.playlistId)!!
        assertThat(state.lastFailureAt).isEqualTo(lounge.now)
        assertThat(state.lastSuccessAt).isNull()

        remote.failWith = null
        lounge.now += 1_000
        lounge.syncer.sync(lounge.playlistId)
        assertThat(remote.items().map { it.t + "|" + it.k }).containsExactly("progress|" + PlaybackProgressEntity.idOf("s:a", 1, 2))
        assertThat(lounge.store.householdSyncState(lounge.playlistId)?.lastSuccessAt).isEqualTo(lounge.now)
    }

    @Test
    fun nothingSyncsWhenSignedOut() = runBlocking<Unit> {
        val lounge = tv(signedIn = false)
        lounge.watch("s:a", position = 10)
        assertThat(lounge.syncer.sync(lounge.playlistId)).isEqualTo(HouseholdSyncer.Outcome.NotConfigured)
        assertThat(remote.writes).isEqualTo(0)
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

    private companion object {
        const val FILE = "watch-test.json"
    }
}
