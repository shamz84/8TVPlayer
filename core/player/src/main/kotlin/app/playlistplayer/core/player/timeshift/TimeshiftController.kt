package app.playlistplayer.core.player.timeshift

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/**
 * Pause / rewind settings for live TV (R44-R47).
 *
 * @property enabled false disables the feature entirely: live playback then bypasses the buffer.
 * @property capacityBytes size of the ring file; about 8 minutes of a typical HD stream per 512 MB.
 * @property minFreeBytes storage that must stay free after the ring is allocated.
 * @property minCapacityBytes below this much usable ring the feature reports low storage instead.
 */
data class TimeshiftConfig(
    val enabled: Boolean = false,
    val capacityBytes: Long = DEFAULT_CAPACITY_BYTES,
    val directory: File? = null,
    val minFreeBytes: Long = DEFAULT_MIN_FREE_BYTES,
    val minCapacityBytes: Long = MIN_CAPACITY_BYTES,
) {
    companion object {
        const val DEFAULT_CAPACITY_BYTES = 512L * 1024 * 1024
        const val DEFAULT_MIN_FREE_BYTES = 256L * 1024 * 1024

        /** Smallest ring worth creating. */
        const val MIN_CAPACITY_BYTES = 64L * 1024 * 1024
    }
}

enum class TimeshiftUnavailable { LOW_STORAGE, DISK_ERROR }

/**
 * @property enabled the feature is switched on and the current item can use it.
 * @property recording the user paused: the stream is being kept, so the picture is behind live.
 * @property behindLiveMs how far the picture is behind live (0 at live).
 * @property canSkipBackMs how far back from the picture the kept stream reaches.
 * @property skippedAhead the ring wrapped past the picture, so playback jumped forward.
 */
data class TimeshiftState(
    val enabled: Boolean = false,
    val recording: Boolean = false,
    val behindLiveMs: Long = 0,
    val canSkipBackMs: Long = 0,
    val skippedAhead: Boolean = false,
    val unavailable: TimeshiftUnavailable? = null,
) {
    val canSkipBack: Boolean get() = canSkipBackMs >= TimeshiftController.MIN_SKIP_MS
    val isBehindLive: Boolean get() = behindLiveMs >= TimeshiftController.LIVE_SNAP_MS
}

/** What a skip should do. */
sealed interface SkipPlan {
    /** Restart the live stream (the target is at, or within a few seconds of, the live edge). */
    data object GoLive : SkipPlan

    /** Re-open the kept stream at [position]. */
    data class Seek(val position: Long) : SkipPlan
}

/**
 * Decides when a live channel's stream is wrapped by a [TimeshiftSession] and keeps the picture's
 * position relative to live.
 *
 * Position model: every byte has an arrival time ([TimeshiftBuffer.timeAt]). The picture shows the
 * byte the player's loader had reached, minus what the player still holds ahead of the picture
 * (its buffered duration), so `pictureTime = timeAt(consumerPosition) - bufferedAheadMs`. When the user
 * pauses, `now - pictureTime` is the normal live latency; that value is remembered as the baseline, so
 * [TimeshiftState.behindLiveMs] reads 0 until time passes with the picture frozen.
 *
 * Threading: [arm]/[disarm]/[release]/[startRecording]/[refresh]/[planSkip]/[requestAttach] are called
 * on the player thread; [attach] runs on the player's loader thread. Shared fields sit behind [lock].
 */
class TimeshiftController(
    private val clock: () -> Long,
    config: TimeshiftConfig = TimeshiftConfig(),
    private val sessionFactory: SessionFactory = SessionFactory.Default,
) {
    /** Builds sessions; replaced in tests. */
    fun interface SessionFactory {
        fun create(key: String, capacityBytes: Long, file: File?, opener: TimeshiftUpstreamOpener, retryable: (java.io.IOException) -> Boolean, clock: () -> Long): TimeshiftSession

        companion object {
            val Default = SessionFactory { key, capacity, file, opener, retryable, clock ->
                val buffer = TimeshiftBuffer(
                    capacityBytes = capacity,
                    // RandomAccessFile: java.nio.file (File.toPath, FileChannel.open) needs API 26; minSdk is 25.
                    openChannel = { java.io.RandomAccessFile(file!!, "rw").apply { setLength(0) }.channel },
                    clock = clock,
                )
                TimeshiftSession(key, buffer, opener, retryable)
            }
        }
    }

    private val lock = Any()
    private val mutableState = MutableStateFlow(TimeshiftState())
    val state: StateFlow<TimeshiftState> = mutableState.asStateFlow()

    private var config: TimeshiftConfig = config
    private var armedUrl: String? = null
    private var session: TimeshiftSession? = null
    private var sessionFile: File? = null
    private var unavailable: TimeshiftUnavailable? = null
    private var baselineLatencyMs = 0L
    private var pendingCursor: Long? = null
    private var pendingExpiresAt = 0L
    private var sessionCounter = 0

    init {
        config.directory?.let(::deleteStaleFiles)
    }

    val enabled: Boolean get() = synchronized(lock) { config.enabled }

    /** True while a channel is armed or a session exists. */
    val isActive: Boolean get() = synchronized(lock) { armedUrl != null || session != null }

    fun updateConfig(newConfig: TimeshiftConfig) {
        val release = synchronized(lock) {
            val off = !newConfig.enabled
            config = newConfig
            off
        }
        if (release) release()
        publish()
    }

    /** True when [url] is wrapped (live, not HLS, feature on). Called when a live item is prepared. */
    fun arm(url: String) {
        synchronized(lock) {
            armedUrl = if (config.enabled) url else null
        }
        publish()
    }

    /** The current item is not a plain live TS stream (VOD, HLS, catch-up): no wrapping. */
    fun disarm() {
        release()
    }

    /**
     * Whether a prepare of [url] should keep the existing session (a reconnect or a rewind), rather
     * than start from the live edge: the same channel while recording, or an attach was requested.
     */
    fun keepsSessionFor(url: String): Boolean = synchronized(lock) {
        val s = session ?: return false
        s.key == url && (s.buffer.isRecording || hasFreshPending())
    }

    /**
     * Called by the data source on the loader thread when the player opens [url]. Returns null when
     * the stream should be read directly (not armed); otherwise a reader over the session, started at
     * the requested cursor, the last read position (recording), or the live edge.
     */
    fun attach(url: String, opener: TimeshiftUpstreamOpener, retryable: (java.io.IOException) -> Boolean): TimeshiftReader? {
        val created: TimeshiftSession?
        val reader: TimeshiftReader?
        synchronized(lock) {
            if (armedUrl != url) return null
            val existing = session
            if (existing != null && existing.key == url && !(existing.isDead && !existing.buffer.isRecording)) {
                val start = when {
                    hasFreshPending() -> pendingCursor!!
                    existing.buffer.isRecording -> existing.buffer.consumerPosition
                    else -> existing.buffer.headPosition
                }
                pendingCursor = null
                reader = existing.reader(start)
                created = null
            } else {
                existing?.let { dropSessionLocked(it) }
                val dir = config.directory
                val capacity = effectiveCapacity(dir)
                unavailable = if (capacity < config.minCapacityBytes) TimeshiftUnavailable.LOW_STORAGE else null
                val file = dir?.let { File(it, "timeshift-${++sessionCounter}.bin") }
                val fresh = sessionFactory.create(url, if (unavailable == null) capacity else 0, file, opener, retryable, clock)
                session = fresh
                sessionFile = file
                baselineLatencyMs = 0
                pendingCursor = null
                created = fresh
                reader = fresh.reader(0)
            }
        }
        created?.start()
        publish()
        return reader
    }

    /** Starts keeping the stream (the user paused). Returns false when it cannot (no session, storage). */
    fun startRecording(bufferedAheadMs: Long): Boolean {
        val s = synchronized(lock) { session } ?: return false
        if (s.buffer.capacityBytes <= 0) {
            synchronized(lock) { unavailable = unavailable ?: TimeshiftUnavailable.LOW_STORAGE }
            publish(bufferedAheadMs)
            return false
        }
        if (s.buffer.isRecording) return true
        val pictureTime = pictureTime(s, bufferedAheadMs)
        val ok = s.buffer.startRecording()
        synchronized(lock) {
            if (ok) {
                baselineLatencyMs = if (pictureTime != null) (clock() - pictureTime).coerceAtLeast(0) else 0
            } else {
                unavailable = TimeshiftUnavailable.DISK_ERROR
            }
        }
        publish(bufferedAheadMs)
        return ok
    }

    /** One line of position facts for the playback diagnostics log; null when nothing is being kept. */
    fun debugLine(bufferedAheadMs: Long): String? {
        val s = synchronized(lock) { session } ?: return null
        if (!s.buffer.isRecording) return null
        val consumer = s.buffer.consumerPosition
        val now = clock()
        val consumerTime = s.buffer.timeAt(consumer)
        return "timeshift consumer=$consumer head=${s.buffer.headPosition} oldest=${s.buffer.oldestPosition()} " +
            "consumerAgeMs=${consumerTime?.let { now - it }} bufferedAheadMs=$bufferedAheadMs " +
            "baselineMs=${synchronized(lock) { baselineLatencyMs }} behindMs=${state.value.behindLiveMs}"
    }

    /** Recomputes [state]; call about twice a second while a live item plays. */
    fun refresh(bufferedAheadMs: Long) = publish(bufferedAheadMs)

    /** Where a skip of [deltaMs] (negative = back) from the picture would land, or null if it cannot. */
    fun planSkip(deltaMs: Long, bufferedAheadMs: Long): SkipPlan? {
        val s = synchronized(lock) { session } ?: return null
        if (!s.buffer.isRecording) return null
        val picture = pictureTime(s, bufferedAheadMs) ?: return null
        val oldest = s.buffer.oldestTime() ?: return null
        val baseline = synchronized(lock) { baselineLatencyMs }
        val liveEdge = clock() - baseline
        var target = picture + deltaMs
        if (deltaMs > 0) {
            return if (target >= liveEdge - LIVE_SNAP_MS) SkipPlan.GoLive else SkipPlan.Seek(s.buffer.positionAt(target))
        }
        if (target < oldest) {
            if (picture - oldest < MIN_SKIP_MS) return null
            target = oldest
        }
        return SkipPlan.Seek(s.buffer.positionAt(target))
    }

    /** The next [attach] of the current session starts at [position] (a rewind re-opens the stream there). */
    fun requestAttach(position: Long) {
        synchronized(lock) {
            pendingCursor = position
            pendingExpiresAt = clock() + PENDING_TTL_MS
        }
    }

    /** Drops the session and its file; the next prepare starts at the live edge. */
    fun release() {
        synchronized(lock) {
            session?.let { dropSessionLocked(it) }
            armedUrl = null
            unavailable = null
            pendingCursor = null
        }
        publish()
    }

    // ---- Internals --------------------------------------------------------------------------

    private fun hasFreshPending(): Boolean = pendingCursor != null && clock() <= pendingExpiresAt

    private fun dropSessionLocked(s: TimeshiftSession) {
        s.close()
        sessionFile?.let { runCatching { it.delete() } }
        session = null
        sessionFile = null
        baselineLatencyMs = 0
    }

    private fun pictureTime(s: TimeshiftSession, bufferedAheadMs: Long): Long? =
        s.buffer.timeAt(s.buffer.consumerPosition)?.minus(bufferedAheadMs.coerceAtLeast(0))

    private fun effectiveCapacity(dir: File?): Long {
        if (dir == null) return 0
        dir.mkdirs()
        val usable = runCatching { dir.usableSpace }.getOrDefault(0L)
        return minOf(config.capacityBytes, usable - config.minFreeBytes).coerceAtLeast(0)
    }

    private fun deleteStaleFiles(dir: File) {
        dir.listFiles { f -> f.name.startsWith("timeshift-") && f.name.endsWith(".bin") }?.forEach { runCatching { it.delete() } }
    }

    private fun publish(bufferedAheadMs: Long = 0) {
        val snapshot = synchronized(lock) {
            val s = session
            val on = config.enabled && armedUrl != null
            if (s == null || !s.buffer.isRecording) {
                TimeshiftState(enabled = on, unavailable = unavailable, skippedAhead = s?.skippedAhead ?: false)
            } else {
                val picture = pictureTime(s, bufferedAheadMs)
                val oldest = s.buffer.oldestTime()
                val behind = if (picture == null) 0 else (clock() - picture - baselineLatencyMs).coerceAtLeast(0)
                val back = if (picture == null || oldest == null) 0 else (picture - oldest).coerceAtLeast(0)
                TimeshiftState(
                    enabled = on,
                    recording = true,
                    behindLiveMs = if (behind < LIVE_SNAP_MS) 0 else behind,
                    canSkipBackMs = back,
                    skippedAhead = s.skippedAhead,
                    unavailable = unavailable,
                )
            }
        }
        mutableState.value = snapshot
    }

    companion object {
        /** Within this of the live edge counts as live. */
        const val LIVE_SNAP_MS = 3_000L

        /** Skips smaller than this are not worth a re-open. */
        const val MIN_SKIP_MS = 1_000L

        private const val PENDING_TTL_MS = 10_000L
    }
}
