package app.playlistplayer.core.sync.household

import app.playlistplayer.core.database.SyncSnapshot
import app.playlistplayer.core.database.SyncTypes
import app.playlistplayer.core.database.UserDataStore
import app.playlistplayer.core.database.entity.FavouriteEntity
import app.playlistplayer.core.database.entity.HouseholdSyncStateEntity
import app.playlistplayer.core.database.entity.PlaybackProgressEntity
import app.playlistplayer.core.database.entity.SyncTombstoneEntity
import app.playlistplayer.core.database.entity.TitlePickEntity
import app.playlistplayer.core.network.RedactingLogger
import app.playlistplayer.core.network.household.HouseholdItem
import app.playlistplayer.core.network.household.HouseholdRelay
import app.playlistplayer.core.network.household.HouseholdSyncConfig
import app.playlistplayer.core.network.household.HouseholdSyncException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Household watch sync (docs/brainstorms/2026-11-30-household-watch-sync-requirements.md):
 * sends this TV's film/show favourites, progress, version picks and removals changed since the last
 * push, receives the household's full shared list, and merges it locally (newest change wins).
 *
 * Channels, last channel and recent channels are never sent (R5). Items carry only title keys,
 * positions, flags and timestamps (R14). Failures are recorded for Settings and never thrown.
 */
class HouseholdSyncer(
    private val userData: UserDataStore,
    private val config: suspend (playlistId: Long) -> HouseholdSyncConfig?,
    private val relay: HouseholdRelay,
    private val logger: RedactingLogger = RedactingLogger.NONE,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    sealed interface Outcome {
        /** The playlist has no household sync key. */
        data object NotConfigured : Outcome

        data class Synced(val sent: Int, val applied: Int) : Outcome

        data class Failed(val reason: HouseholdSyncException.Reason, val message: String) : Outcome
    }

    suspend fun isConfigured(playlistId: Long): Boolean = config(playlistId) != null

    /** Syncs [playlistIds] one after another; playlists without a key are skipped. */
    suspend fun syncAll(playlistIds: List<Long>): Map<Long, Outcome> = playlistIds.associateWith { sync(it) }

    suspend fun sync(playlistId: Long): Outcome = mutex.withLock {
        val cfg = config(playlistId) ?: return@withLock Outcome.NotConfigured
        val state = userData.householdSyncState(playlistId) ?: HouseholdSyncStateEntity(playlistId)
        val startedAt = clock()
        // First sync sends everything; later ones resend a small overlap in case a write raced the push.
        val since = if (state.pushedUpTo <= 0) Long.MIN_VALUE else state.pushedUpTo - OVERLAP_MS
        val items = toItems(userData.syncChangesSince(playlistId, since))
        try {
            val remote = relay.exchange(cfg, items)
            val applied = userData.applySyncSnapshot(playlistId, fromItems(remote))
            userData.pruneTombstones(startedAt - TOMBSTONE_TTL_MS)
            userData.putHouseholdSyncState(
                state.copy(pushedUpTo = startedAt, lastSuccessAt = clock(), lastFailureAt = null, lastFailure = null),
            )
            logger.i("Household sync for playlist $playlistId: sent ${items.size}, received ${remote.size}, applied $applied")
            Outcome.Synced(items.size, applied)
        } catch (e: HouseholdSyncException) {
            val message = e.message ?: "Household sync failed"
            userData.putHouseholdSyncState(state.copy(lastFailureAt = clock(), lastFailure = message))
            logger.w("Household sync for playlist $playlistId failed: $message")
            Outcome.Failed(e.reason, message)
        }
    }

    companion object {
        /** How often the app syncs while open. */
        const val CHECK_INTERVAL_MS: Long = 5 * 60_000L

        internal const val OVERLAP_MS: Long = 5 * 60_000L

        /** Removal records are kept this long, here and in the household file. */
        const val TOMBSTONE_TTL_MS: Long = 180L * 24 * 60 * 60_000L

        internal fun toItems(local: SyncSnapshot): List<HouseholdItem> = buildList {
            local.favourites.filter { it.kind in SyncTypes.SYNCED_FAVOURITE_KINDS }.forEach {
                add(HouseholdItem(t = SyncTypes.FAVOURITE, k = SyncTypes.favouriteKey(it.kind, it.itemKey), u = it.addedAt))
            }
            local.progress.forEach {
                add(
                    HouseholdItem(
                        t = SyncTypes.PROGRESS, k = it.id, u = it.updatedAt, titleKey = it.titleKey, season = it.season,
                        episode = it.episode, kind = it.kind, label = it.label, versionId = it.versionId,
                        positionMs = it.positionMs, durationMs = it.durationMs, watched = it.watched,
                    ),
                )
            }
            local.picks.forEach { add(HouseholdItem(t = SyncTypes.PICK, k = it.titleKey, u = it.updatedAt, versionId = it.versionId)) }
            local.tombstones.forEach { add(HouseholdItem(t = it.type, k = it.itemKey, u = it.deletedAt, d = true)) }
        }

        /** Remote items as local rows (playlist id 0; the store assigns it). Malformed items are skipped. */
        internal fun fromItems(remote: List<HouseholdItem>): SyncSnapshot {
            val favourites = ArrayList<FavouriteEntity>()
            val progress = ArrayList<PlaybackProgressEntity>()
            val picks = ArrayList<TitlePickEntity>()
            val tombstones = ArrayList<SyncTombstoneEntity>()
            for (item in remote) {
                if (item.k.isEmpty() || item.k.length > MAX_KEY_LENGTH || item.u <= 0) continue
                if (item.t !in TYPES) continue
                if (item.d) {
                    tombstones += SyncTombstoneEntity(item.t, 0, item.k, item.u)
                    continue
                }
                when (item.t) {
                    SyncTypes.FAVOURITE -> {
                        val (kind, key) = SyncTypes.splitFavouriteKey(item.k) ?: continue
                        if (kind in SyncTypes.SYNCED_FAVOURITE_KINDS) favourites += FavouriteEntity(kind, 0, key, item.u)
                    }
                    SyncTypes.PROGRESS -> {
                        val titleKey = item.titleKey ?: continue
                        if (PlaybackProgressEntity.idOf(titleKey, item.season, item.episode) != item.k) continue
                        progress += PlaybackProgressEntity(
                            id = item.k, titleKey = titleKey, season = item.season, episode = item.episode, playlistId = 0,
                            kind = item.kind ?: continue, label = item.label ?: continue, versionId = item.versionId ?: continue,
                            positionMs = item.positionMs?.coerceAtLeast(0) ?: continue,
                            durationMs = item.durationMs?.coerceAtLeast(0) ?: continue,
                            updatedAt = item.u, watched = item.watched ?: continue,
                        )
                    }
                    SyncTypes.PICK -> picks += TitlePickEntity(item.k, 0, item.versionId ?: continue, item.u)
                }
            }
            return SyncSnapshot(favourites, progress, picks, tombstones)
        }

        private const val MAX_KEY_LENGTH = 512
        private val TYPES = setOf(SyncTypes.FAVOURITE, SyncTypes.PROGRESS, SyncTypes.PICK)
    }
}
