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
import app.playlistplayer.core.network.google.GoogleAuthException
import app.playlistplayer.core.network.household.AppDataFile
import app.playlistplayer.core.network.household.DriveAppDataClient
import app.playlistplayer.core.network.household.HouseholdDoc
import app.playlistplayer.core.network.household.HouseholdItem
import app.playlistplayer.core.network.household.HouseholdSyncException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Where the shared lists live. */
interface HouseholdRemote {
    suspend fun read(name: String): AppDataFile?

    suspend fun write(existing: AppDataFile?, name: String, doc: HouseholdDoc)
}

/** The signed-in account's hidden Drive app folder; renews the access token once if Drive rejects it. */
class DriveHouseholdRemote(private val session: GoogleSession, private val drive: DriveAppDataClient) : HouseholdRemote {
    override suspend fun read(name: String): AppDataFile? = withToken { drive.read(it, name) }

    override suspend fun write(existing: AppDataFile?, name: String, doc: HouseholdDoc) = withToken { drive.write(it, existing, name, doc) }

    private suspend fun <T> withToken(block: suspend (String) -> T): T {
        val token = session.accessToken() ?: throw notSignedIn()
        return try {
            block(token)
        } catch (e: HouseholdSyncException) {
            if (e.reason != HouseholdSyncException.Reason.AUTH) throw e
            session.invalidate()
            block(session.accessToken() ?: throw notSignedIn())
        }
    }

    private fun notSignedIn() = HouseholdSyncException("Watch sync: not signed in to Google", HouseholdSyncException.Reason.NOT_SIGNED_IN)
}

/**
 * Household watch sync (docs/brainstorms/2026-11-30-household-watch-sync-requirements.md): every TV
 * signed in to the same Google account shares one list per playlist, kept in that account's hidden
 * Drive app folder. Each sync reads the list, merges this TV's film/show favourites, progress,
 * version picks and removals into it (newest change per item wins), writes it back when it changed,
 * and applies the merged list locally. Sending the full local state every time means a list
 * overwritten by another TV at the same moment heals on the next sync.
 *
 * Channels, last channel and recent channels are never sent. Items carry only title keys,
 * positions, flags and timestamps. Failures are recorded for Settings and never thrown.
 */
class HouseholdSyncer(
    private val userData: UserDataStore,
    private val remote: HouseholdRemote,
    /** The list's file name for a playlist (stable across devices), or null when it cannot sync. */
    private val fileName: suspend (playlistId: Long) -> String?,
    private val isSignedIn: suspend () -> Boolean,
    private val logger: RedactingLogger = RedactingLogger.NONE,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutex = Mutex()

    sealed interface Outcome {
        /** Not signed in, or the playlist has no stable identity. */
        data object NotConfigured : Outcome

        data class Synced(val sent: Int, val applied: Int) : Outcome

        data class Failed(val reason: HouseholdSyncException.Reason, val message: String) : Outcome
    }

    /** Syncs [playlistIds] one after another. */
    suspend fun syncAll(playlistIds: List<Long>): Map<Long, Outcome> = playlistIds.associateWith { sync(it) }

    suspend fun sync(playlistId: Long): Outcome = mutex.withLock {
        if (!isSignedIn()) return@withLock Outcome.NotConfigured
        val name = fileName(playlistId) ?: return@withLock Outcome.NotConfigured
        val state = userData.householdSyncState(playlistId) ?: HouseholdSyncStateEntity(playlistId)
        val startedAt = clock()
        val local = toItems(userData.syncChangesSince(playlistId, Long.MIN_VALUE))
        try {
            val file = remote.read(name)
            val before = file?.doc?.items.orEmpty()
            val merged = merge(before, local, startedAt)
            val sent = changedBy(before, merged)
            if (file == null || sent > 0 || merged.size != before.size) remote.write(file, name, HouseholdDoc(items = merged))
            val applied = userData.applySyncSnapshot(playlistId, fromItems(merged))
            userData.pruneTombstones(startedAt - TOMBSTONE_TTL_MS)
            userData.putHouseholdSyncState(
                state.copy(pushedUpTo = startedAt, lastSuccessAt = clock(), lastFailureAt = null, lastFailure = null),
            )
            logger.i("Watch sync for playlist $playlistId: ${merged.size} items, sent $sent, applied $applied")
            Outcome.Synced(sent, applied)
        } catch (e: HouseholdSyncException) {
            val message = e.message ?: "Watch sync failed"
            userData.putHouseholdSyncState(state.copy(lastFailureAt = clock(), lastFailure = message))
            logger.w("Watch sync for playlist $playlistId failed: $message")
            Outcome.Failed(e.reason, message)
        } catch (e: GoogleAuthException) {
            val message = e.message ?: "Google sign-in failed"
            userData.putHouseholdSyncState(state.copy(lastFailureAt = clock(), lastFailure = message))
            logger.w("Watch sync for playlist $playlistId failed: $message")
            Outcome.Failed(HouseholdSyncException.Reason.AUTH, message)
        }
    }

    companion object {
        /** How often the app syncs while open. */
        const val CHECK_INTERVAL_MS: Long = 5 * 60_000L

        /** Upper bound per list; the oldest items drop off first. */
        const val MAX_ITEMS: Int = 20_000

        /**
         * Newest change per (type, key) wins. Removals older than [TOMBSTONE_TTL_MS] are dropped and
         * the list is capped at [MAX_ITEMS]. Sorted by key so equal lists compare equal.
         */
        internal fun merge(remote: List<HouseholdItem>, local: List<HouseholdItem>, now: Long): List<HouseholdItem> {
            val byId = LinkedHashMap<String, HouseholdItem>()
            for (item in remote + local) {
                val id = item.t + "|" + item.k
                val current = byId[id]
                if (current == null || item.u > current.u) byId[id] = item
            }
            val cutoff = now - TOMBSTONE_TTL_MS
            return byId.entries.asSequence()
                .filter { !(it.value.d && it.value.u < cutoff) }
                .sortedByDescending { it.value.u }
                .take(MAX_ITEMS)
                .sortedBy { it.key }
                .map { it.value }
                .toList()
        }

        /** How many items in [merged] are new or differ from [before]. */
        internal fun changedBy(before: List<HouseholdItem>, merged: List<HouseholdItem>): Int {
            val old = before.associateBy { it.t + "|" + it.k }
            return merged.count { old[it.t + "|" + it.k] != it }
        }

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
