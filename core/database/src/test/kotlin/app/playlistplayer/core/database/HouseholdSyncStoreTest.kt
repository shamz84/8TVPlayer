package app.playlistplayer.core.database

import androidx.test.core.app.ApplicationProvider
import app.playlistplayer.core.database.entity.FavouriteEntity
import app.playlistplayer.core.database.entity.HouseholdSyncStateEntity
import app.playlistplayer.core.database.entity.PlaybackProgressEntity
import app.playlistplayer.core.database.entity.SyncTombstoneEntity
import app.playlistplayer.core.database.entity.TitlePickEntity
import app.playlistplayer.core.model.PlaylistSourceType
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Household sync bookkeeping in [UserDataStore]: removal records, changes since, newest-wins merge. */
@RunWith(RobolectricTestRunner::class)
class HouseholdSyncStoreTest {
    private lateinit var db: AppDatabase
    private lateinit var store: UserDataStore
    private var playlistId = 0L

    @Before
    fun setUp() = runBlocking {
        db = AppDatabase.createInMemory(ApplicationProvider.getApplicationContext())
        store = UserDataStore(db)
        playlistId = PlaylistStore(db).createPlaylist("P", PlaylistSourceType.DRIVE, true, 1)
    }

    @After
    fun tearDown() = db.close()

    private fun progress(titleKey: String, at: Long, position: Long = 1_000, watched: Boolean = false) = PlaybackProgressEntity(
        id = "", titleKey = titleKey, season = null, episode = null, playlistId = playlistId, kind = "MOVIE", label = "Dune",
        versionId = "v1", positionMs = position, durationMs = 10_000, updatedAt = at, watched = watched,
    )

    @Test
    fun removingTitleFavouritesProgressAndPicksLeavesTombstonesButChannelsDoNot() = runBlocking<Unit> {
        store.setFavourite("MOVIE", playlistId, "m:dune", favourite = true, now = 10)
        store.setFavourite("CHANNEL", playlistId, "s:1", favourite = true, now = 10)
        store.putProgress(progress("m:dune", at = 10))
        store.setPick(TitlePickEntity("m:dune", playlistId, "v2", 10))

        store.setFavourite("MOVIE", playlistId, "m:dune", favourite = false, now = 20)
        store.setFavourite("CHANNEL", playlistId, "s:1", favourite = false, now = 20)
        store.removeProgress("m:dune", null, null, now = 20)
        store.clearPick("m:dune", now = 20)

        val changes = store.syncChangesSince(playlistId, 15)
        assertThat(changes.tombstones.map { it.type to it.itemKey }).containsExactly(
            SyncTypes.FAVOURITE to "MOVIE|m:dune",
            SyncTypes.PROGRESS to PlaybackProgressEntity.idOf("m:dune", null, null),
            SyncTypes.PICK to "m:dune",
        )
    }

    @Test
    fun changesSinceOnlyIncludeTitleFavouritesAndNewerRows() = runBlocking<Unit> {
        store.setFavourite("SERIES", playlistId, "s:show", favourite = true, now = 5)
        store.setFavourite("MOVIE", playlistId, "m:new", favourite = true, now = 50)
        store.setFavourite("CHANNEL", playlistId, "s:9", favourite = true, now = 50)
        store.putProgress(progress("m:old", at = 5))
        store.putProgress(progress("m:new", at = 50))

        val changes = store.syncChangesSince(playlistId, 10)
        assertThat(changes.favourites.map { it.itemKey }).containsExactly("m:new")
        assertThat(changes.progress.map { it.titleKey }).containsExactly("m:new")
    }

    @Test
    fun newerRemoteProgressWinsAndOlderIsIgnored() = runBlocking<Unit> {
        store.putProgress(progress("m:dune", at = 100, position = 1_000))

        store.applySyncSnapshot(playlistId, SyncSnapshot(progress = listOf(progress("m:dune", at = 50, position = 9_000))))
        assertThat(store.progress("m:dune", null, null)?.positionMs).isEqualTo(1_000)

        val applied = store.applySyncSnapshot(playlistId, SyncSnapshot(progress = listOf(progress("m:dune", at = 200, position = 9_000, watched = true))))
        assertThat(applied).isEqualTo(1)
        val row = store.progress("m:dune", null, null)!!
        assertThat(row.positionMs).isEqualTo(9_000)
        assertThat(row.watched).isTrue()
        assertThat(row.updatedAt).isEqualTo(200)
    }

    @Test
    fun aRemoteRemovalDeletesOlderRowsAndIsNotUndoneByAnOlderCopy() = runBlocking<Unit> {
        store.setFavourite("MOVIE", playlistId, "m:dune", favourite = true, now = 10)
        store.putProgress(progress("m:dune", at = 10))

        val removal = SyncSnapshot(
            tombstones = listOf(
                SyncTombstoneEntity(SyncTypes.FAVOURITE, 0, "MOVIE|m:dune", 20),
                SyncTombstoneEntity(SyncTypes.PROGRESS, 0, PlaybackProgressEntity.idOf("m:dune", null, null), 20),
            ),
        )
        assertThat(store.applySyncSnapshot(playlistId, removal)).isEqualTo(2)
        assertThat(store.isFavourite("MOVIE", playlistId, "m:dune")).isFalse()
        assertThat(store.progress("m:dune", null, null)).isNull()

        // A TV that has not heard of the removal sends its older copy: it stays removed.
        val stale = SyncSnapshot(favourites = listOf(FavouriteEntity("MOVIE", 0, "m:dune", 10)), progress = listOf(progress("m:dune", at = 15)))
        assertThat(store.applySyncSnapshot(playlistId, stale)).isEqualTo(0)
        assertThat(store.isFavourite("MOVIE", playlistId, "m:dune")).isFalse()

        // Adding it again later wins over the removal.
        store.applySyncSnapshot(playlistId, SyncSnapshot(favourites = listOf(FavouriteEntity("MOVIE", 0, "m:dune", 30))))
        assertThat(store.isFavourite("MOVIE", playlistId, "m:dune")).isTrue()
    }

    @Test
    fun aLocalChangeNewerThanARemoteRemovalIsKept() = runBlocking<Unit> {
        store.putProgress(progress("m:dune", at = 100))
        store.applySyncSnapshot(
            playlistId,
            SyncSnapshot(tombstones = listOf(SyncTombstoneEntity(SyncTypes.PROGRESS, 0, PlaybackProgressEntity.idOf("m:dune", null, null), 50))),
        )
        assertThat(store.progress("m:dune", null, null)).isNotNull()
    }

    @Test
    fun remoteChannelFavouritesAreIgnoredAndApplyingTwiceChangesNothing() = runBlocking<Unit> {
        val remote = SyncSnapshot(
            favourites = listOf(FavouriteEntity("CHANNEL", 0, "s:1", 10), FavouriteEntity("SERIES", 0, "s:show", 10)),
            picks = listOf(TitlePickEntity("s:show", 0, "v4k", 10)),
        )
        assertThat(store.applySyncSnapshot(playlistId, remote)).isEqualTo(2)
        assertThat(store.applySyncSnapshot(playlistId, remote)).isEqualTo(0)
        assertThat(store.isFavourite("CHANNEL", playlistId, "s:1")).isFalse()
        assertThat(store.pick("s:show")?.versionId).isEqualTo("v4k")
    }

    @Test
    fun removingAPlaylistClearsItsTombstonesAndSyncState() = runBlocking<Unit> {
        store.setFavourite("MOVIE", playlistId, "m:dune", favourite = true, now = 10)
        store.setFavourite("MOVIE", playlistId, "m:dune", favourite = false, now = 20)
        store.putHouseholdSyncState(HouseholdSyncStateEntity(playlistId, pushedUpTo = 20))

        store.clearPlaylist(playlistId)
        assertThat(store.syncChangesSince(playlistId, Long.MIN_VALUE).isEmpty).isTrue()
        assertThat(store.householdSyncState(playlistId)).isNull()
    }
}
