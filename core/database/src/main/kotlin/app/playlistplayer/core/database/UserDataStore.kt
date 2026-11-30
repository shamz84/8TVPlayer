package app.playlistplayer.core.database

import androidx.room3.withWriteTransaction
import app.playlistplayer.core.database.entity.ChannelWithGroup
import app.playlistplayer.core.database.entity.FavouriteEntity
import app.playlistplayer.core.database.entity.LastChannelEntity
import app.playlistplayer.core.database.entity.PlaybackProgressEntity
import app.playlistplayer.core.database.entity.RecentChannelEntity
import app.playlistplayer.core.database.entity.ResolvedChannel
import app.playlistplayer.core.database.entity.StreamKeys
import app.playlistplayer.core.database.entity.TitleOverrideEntity
import app.playlistplayer.core.database.entity.TitlePickEntity
import app.playlistplayer.core.database.entity.HouseholdSyncStateEntity
import app.playlistplayer.core.database.entity.SyncTombstoneEntity
import kotlinx.coroutines.flow.Flow

/**
 * Personal data persistence (U11): favourites, recent and last channels, playback progress,
 * title picks and VOD grouping overrides. The app adapts it to the feature interfaces
 * (`FavouritesStore`, `PlaybackProgressStore`, `TitlePickStore`, `LastChannelStore`, ...).
 *
 * Rows are keyed by stable identities and are never rewritten by a sync; channel rows are
 * resolved against the active generation at read time ([observeFavouriteChannels],
 * [observeRecentChannels], [resolveLastChannel]).
 */
class UserDataStore(private val db: AppDatabase) {
    private val dao = db.userDataDao()
    private val channelDao = db.channelDao()

    // ---- favourites ----

    fun observeFavourites(): Flow<List<FavouriteEntity>> = dao.observeFavourites()

    suspend fun favourites(): List<FavouriteEntity> = dao.favourites()

    suspend fun isFavourite(kind: String, playlistId: Long, key: String): Boolean = dao.isFavourite(kind, playlistId, key)

    /**
     * Adding keeps the original `addedAt` when the favourite already exists. Removing a film or
     * show favourite leaves a tombstone so household sync propagates the removal.
     */
    suspend fun setFavourite(kind: String, playlistId: Long, key: String, favourite: Boolean, now: Long) = db.withWriteTransaction {
        val syncKey = SyncTypes.favouriteKey(kind, key)
        if (!favourite) {
            val existed = dao.isFavourite(kind, playlistId, key)
            dao.deleteFavourite(kind, playlistId, key)
            if (existed && kind in SyncTypes.SYNCED_FAVOURITE_KINDS) {
                dao.upsertTombstone(SyncTombstoneEntity(SyncTypes.FAVOURITE, playlistId, syncKey, now))
            }
        } else if (!dao.isFavourite(kind, playlistId, key)) {
            dao.upsertFavourite(FavouriteEntity(kind, playlistId, key, now))
            dao.deleteTombstone(SyncTypes.FAVOURITE, playlistId, syncKey)
        }
    }

    /** Favourite channels present in the active generation, newest favourite first. */
    fun observeFavouriteChannels(): Flow<List<ResolvedChannel>> = dao.observeFavouriteChannels()

    // ---- recent channels ----

    /** Records a watch and keeps only the newest [RecentChannelEntity.RECENT_CHANNEL_LIMIT] rows. */
    suspend fun recordRecent(playlistId: Long, streamKey: String, now: Long, keep: Int = RecentChannelEntity.RECENT_CHANNEL_LIMIT) =
        db.withWriteTransaction {
            dao.upsertRecent(RecentChannelEntity(playlistId, streamKey, now))
            dao.trimRecent(keep)
        }

    suspend fun recentRows(): List<RecentChannelEntity> = dao.recentRows()

    suspend fun removeRecent(playlistId: Long, streamKey: String) = dao.deleteRecent(playlistId, streamKey)

    /** Recent channels present in the active generation, most recent first. */
    fun observeRecentChannels(): Flow<List<ResolvedChannel>> = dao.observeRecentChannels()

    // ---- last channel ----

    suspend fun lastChannelRow(playlistId: Long): LastChannelEntity? = dao.lastChannel(playlistId)

    suspend fun setLastChannel(playlistId: Long, ordinal: Int, groupOrdinal: Int, streamKey: String, now: Long) =
        dao.upsertLastChannel(LastChannelEntity(playlistId, ordinal, groupOrdinal, streamKey, now))

    /**
     * The last channel in the active generation: by stream id for `s:` keys (survives
     * renumbering), else by ordinal. Null when it no longer exists.
     */
    suspend fun resolveLastChannel(playlistId: Long): ChannelWithGroup? {
        val row = dao.lastChannel(playlistId) ?: return null
        return resolveChannel(playlistId, row.streamKey)
    }

    /** The active, non-header channel a [StreamKeys] key refers to, or null. */
    suspend fun resolveChannel(playlistId: Long, streamKey: String): ChannelWithGroup? {
        val channel = StreamKeys.streamId(streamKey)?.let { dao.activeChannelByStreamId(playlistId, it) }
            ?: StreamKeys.ordinal(streamKey)?.let { channelDao.channel(playlistId, it) }
        return channel?.takeUnless { it.isHeader }
    }

    /** The active channel at [ordinal] (to derive its stream key), or null. */
    suspend fun activeChannel(playlistId: Long, ordinal: Int): ChannelWithGroup? = channelDao.channel(playlistId, ordinal)

    // ---- playback progress ----

    suspend fun progress(titleKey: String, season: Int?, episode: Int?): PlaybackProgressEntity? =
        dao.progress(PlaybackProgressEntity.idOf(titleKey, season, episode))

    suspend fun putProgress(row: PlaybackProgressEntity) = db.withWriteTransaction {
        val id = PlaybackProgressEntity.idOf(row.titleKey, row.season, row.episode)
        dao.upsertProgress(row.copy(id = id))
        dao.deleteTombstone(SyncTypes.PROGRESS, row.playlistId, id)
    }

    /** Removes saved progress, leaving a tombstone (newer than the row) for household sync. */
    suspend fun removeProgress(titleKey: String, season: Int?, episode: Int?, now: Long = System.currentTimeMillis()) =
        db.withWriteTransaction {
            val id = PlaybackProgressEntity.idOf(titleKey, season, episode)
            val existing = dao.progress(id)
            if (existing != null) {
                dao.deleteProgress(id)
                dao.upsertTombstone(SyncTombstoneEntity(SyncTypes.PROGRESS, existing.playlistId, id, maxOf(now, existing.updatedAt + 1)))
            }
        }

    suspend fun recentProgress(limit: Int): List<PlaybackProgressEntity> = dao.recentProgress(limit)

    fun observeRecentProgress(limit: Int): Flow<List<PlaybackProgressEntity>> = dao.observeRecentProgress(limit)

    // ---- title picks ----

    suspend fun pick(titleKey: String): TitlePickEntity? = dao.pick(titleKey)

    suspend fun setPick(row: TitlePickEntity) = db.withWriteTransaction {
        dao.upsertPick(row)
        dao.deleteTombstone(SyncTypes.PICK, row.playlistId, row.titleKey)
    }

    suspend fun clearPick(titleKey: String, now: Long = System.currentTimeMillis()) = db.withWriteTransaction {
        val existing = dao.pick(titleKey)
        if (existing != null) {
            dao.deletePick(titleKey)
            dao.upsertTombstone(SyncTombstoneEntity(SyncTypes.PICK, existing.playlistId, titleKey, maxOf(now, existing.updatedAt + 1)))
        }
    }

    // ---- title overrides ----

    suspend fun overrides(playlistId: Long): List<TitleOverrideEntity> = dao.overrides(playlistId)

    fun observeOverrides(playlistId: Long): Flow<List<TitleOverrideEntity>> = dao.observeOverrides(playlistId)

    suspend fun override(id: Long): TitleOverrideEntity? = dao.override(id)

    suspend fun addOverride(row: TitleOverrideEntity): Long = dao.insertOverride(row.copy(id = 0))

    suspend fun removeOverride(id: Long) = dao.deleteOverride(id)

    // ---- scoped delete ----

    /** Removes every personal row of [playlistId] (also part of [PlaylistStore.deletePlaylist]). */
    suspend fun clearPlaylist(playlistId: Long) = db.withWriteTransaction { deleteAllForPlaylist(playlistId) }

    suspend fun rowCount(playlistId: Long): Int = dao.countAllFor(playlistId)

    internal suspend fun deleteAllForPlaylist(playlistId: Long) {
        dao.deleteFavourites(playlistId)
        dao.deleteProgressFor(playlistId)
        dao.deletePicks(playlistId)
        dao.deleteLastChannel(playlistId)
        dao.deleteRecents(playlistId)
        dao.deleteOverrides(playlistId)
        dao.deleteTombstones(playlistId)
        dao.deleteHouseholdSyncState(playlistId)
    }

    // ---- household sync ----

    /** Film/show favourites, progress, picks and removals of [playlistId] changed after [since]. */
    suspend fun syncChangesSince(playlistId: Long, since: Long): SyncSnapshot = db.withWriteTransaction {
        SyncSnapshot(
            favourites = dao.titleFavouritesSince(playlistId, since),
            progress = dao.progressSince(playlistId, since),
            picks = dao.picksSince(playlistId, since),
            tombstones = dao.tombstonesSince(playlistId, since),
        )
    }

    /**
     * Merges the household's shared state into [playlistId]: for each item the newest change wins,
     * whether it is an update or a removal. Remote timestamps are kept, so applying the same state
     * twice changes nothing. Returns how many local rows changed.
     */
    suspend fun applySyncSnapshot(playlistId: Long, remote: SyncSnapshot): Int = db.withWriteTransaction {
        var changed = 0
        for (fav in remote.favourites) {
            if (fav.kind !in SyncTypes.SYNCED_FAVOURITE_KINDS) continue
            val key = SyncTypes.favouriteKey(fav.kind, fav.itemKey)
            if (dao.favourite(fav.kind, playlistId, fav.itemKey) != null) continue
            val removed = dao.tombstone(SyncTypes.FAVOURITE, playlistId, key)
            if (removed != null && removed.deletedAt >= fav.addedAt) continue
            dao.upsertFavourite(fav.copy(playlistId = playlistId))
            dao.deleteTombstone(SyncTypes.FAVOURITE, playlistId, key)
            changed++
        }
        for (row in remote.progress) {
            val id = PlaybackProgressEntity.idOf(row.titleKey, row.season, row.episode)
            val local = dao.progress(id)
            if (local != null && local.updatedAt >= row.updatedAt) continue
            val removed = dao.tombstone(SyncTypes.PROGRESS, playlistId, id)
            if (removed != null && removed.deletedAt >= row.updatedAt) continue
            dao.upsertProgress(row.copy(id = id, playlistId = playlistId))
            dao.deleteTombstone(SyncTypes.PROGRESS, playlistId, id)
            changed++
        }
        for (pick in remote.picks) {
            val local = dao.pick(pick.titleKey)
            if (local != null && local.updatedAt >= pick.updatedAt) continue
            val removed = dao.tombstone(SyncTypes.PICK, playlistId, pick.titleKey)
            if (removed != null && removed.deletedAt >= pick.updatedAt) continue
            dao.upsertPick(pick.copy(playlistId = playlistId))
            dao.deleteTombstone(SyncTypes.PICK, playlistId, pick.titleKey)
            changed++
        }
        for (gone in remote.tombstones) {
            val known = dao.tombstone(gone.type, playlistId, gone.itemKey)
            if (known != null && known.deletedAt >= gone.deletedAt) continue
            val removedRow = when (gone.type) {
                SyncTypes.FAVOURITE -> {
                    val parts = SyncTypes.splitFavouriteKey(gone.itemKey) ?: continue
                    val local = dao.favourite(parts.first, playlistId, parts.second)
                    if (local != null && local.addedAt < gone.deletedAt) {
                        dao.deleteFavourite(parts.first, playlistId, parts.second)
                        true
                    } else {
                        false
                    }
                }
                SyncTypes.PROGRESS -> {
                    val local = dao.progress(gone.itemKey)
                    if (local != null && local.updatedAt < gone.deletedAt) {
                        dao.deleteProgress(gone.itemKey)
                        true
                    } else {
                        false
                    }
                }
                SyncTypes.PICK -> {
                    val local = dao.pick(gone.itemKey)
                    if (local != null && local.updatedAt < gone.deletedAt) {
                        dao.deletePick(gone.itemKey)
                        true
                    } else {
                        false
                    }
                }
                else -> continue
            }
            dao.upsertTombstone(gone.copy(playlistId = playlistId))
            if (removedRow) changed++
        }
        changed
    }

    /** Drops removal records older than [before]; the household file prunes on the same horizon. */
    suspend fun pruneTombstones(before: Long) = dao.pruneTombstones(before)

    suspend fun householdSyncState(playlistId: Long): HouseholdSyncStateEntity? = dao.householdSyncState(playlistId)

    fun observeHouseholdSyncStates(): Flow<List<HouseholdSyncStateEntity>> = dao.observeHouseholdSyncStates()

    suspend fun putHouseholdSyncState(row: HouseholdSyncStateEntity) = dao.upsertHouseholdSyncState(row)
}

/** Household sync payload: rows keyed exactly as stored locally (see [SyncTypes] for removal keys). */
data class SyncSnapshot(
    val favourites: List<FavouriteEntity> = emptyList(),
    val progress: List<PlaybackProgressEntity> = emptyList(),
    val picks: List<TitlePickEntity> = emptyList(),
    val tombstones: List<SyncTombstoneEntity> = emptyList(),
) {
    val isEmpty: Boolean get() = favourites.isEmpty() && progress.isEmpty() && picks.isEmpty() && tombstones.isEmpty()
}

/** Item types and keys shared by the local removal records and the household file. */
object SyncTypes {
    const val FAVOURITE = "fav"
    const val PROGRESS = "progress"
    const val PICK = "pick"

    /** Channel favourites stay on each TV. */
    val SYNCED_FAVOURITE_KINDS: Set<String> = setOf("MOVIE", "SERIES")

    fun favouriteKey(kind: String, itemKey: String): String = kind + "|" + itemKey

    fun splitFavouriteKey(key: String): Pair<String, String>? {
        val bar = key.indexOf('|')
        if (bar <= 0 || bar == key.length - 1) return null
        return key.substring(0, bar) to key.substring(bar + 1)
    }
}

