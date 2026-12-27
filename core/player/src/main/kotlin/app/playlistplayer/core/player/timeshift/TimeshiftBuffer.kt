package app.playlistplayer.core.player.timeshift

import java.io.Closeable
import java.io.IOException
import java.io.InterruptedIOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock

/** MPEG-TS packet size; cursors and reconnect padding are aligned to it. */
internal const val TS_PACKET_BYTES = 188

/** Unit of memory chunks and file writes. */
internal const val BUFFER_CHUNK_BYTES = 64 * 1024

/**
 * Byte store between the provider connection (the writer: [TimeshiftSession]'s pump thread) and the
 * player's loader (the reader). Positions are logical byte offsets from the start of the session.
 *
 * Two modes (R44, R45):
 * - Not recording (normal live viewing): only a small in-memory window is kept. The writer waits
 *   whenever it is [memoryLimit] bytes ahead of the reader, so the provider connection is read at
 *   the player's pace, as it was without the buffer, and nothing touches the disk.
 * - Recording (after [startRecording], i.e. the user paused): every byte goes to a ring file of
 *   [capacityBytes] as well, so the connection keeps being read while the player is paused and the
 *   player can later read, or be repositioned to, any byte still inside the ring. The memory window
 *   is persisted at that moment, so the earliest rewind point is where recording began.
 *
 * Reads served from the file happen outside the lock; they are validated afterwards against the
 * writer's progress, so a reader that falls a whole ring behind gets [OVERRUN] instead of stale bytes.
 * All file writes happen under the lock (so a read never sees a half-persisted chunk boundary).
 */
class TimeshiftBuffer(
    val capacityBytes: Long,
    private val openChannel: () -> FileChannel,
    private val memoryLimit: Int = DEFAULT_MEMORY_LIMIT_BYTES,
    private val clock: () -> Long,
) : Closeable {

    private class Chunk(val start: Long, val data: ByteArray) {
        val end: Long get() = start + data.size
    }

    private class Mark(val pos: Long, val timeMs: Long)

    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

    private val chunks = ArrayDeque<Chunk>()
    private val marks = ArrayList<Mark>()

    private var head = 0L
    private var memStart = 0L
    private var consumer = 0L
    private var recording = false
    private var fileStart = 0L
    private var channel: FileChannel? = null
    private var finished = false
    private var failure: IOException? = null
    private var closed = false

    /** Bytes written so far (the live edge as far as this session has seen). */
    val headPosition: Long get() = lock.withLock { head }

    /** Position after the last byte handed to the reader. */
    val consumerPosition: Long get() = lock.withLock { consumer }

    val isRecording: Boolean get() = lock.withLock { recording }

    val isFinished: Boolean get() = lock.withLock { finished }

    /** The reader's failure once the writer ended with one and everything before it was read. */
    val finishFailure: IOException? get() = lock.withLock { failure }

    /** Earliest byte a reader can still be given (the recording start, moved up as the ring wraps); not packet-aligned. */
    fun oldestPosition(): Long = lock.withLock { oldestLocked() }

    private fun oldestLocked(): Long {
        if (!recording) return memStart
        val ringFloor = (head - capacityBytes).coerceAtLeast(0)
        // Not packet-aligned: a reader parked at a byte offset between packets must still be served.
        return maxOf(fileStart, ringFloor)
    }

    /** Wall-clock time (per the injected clock) at which the byte at [pos] arrived, or null before any data. */
    fun timeAt(pos: Long): Long? = lock.withLock {
        if (marks.isEmpty()) return null
        val i = floorIndex { it.pos <= pos }
        marks[if (i < 0) 0 else i].timeMs
    }

    /** Position of the data that arrived at [timeMs], aligned down to a TS packet; clamped to the known range. */
    fun positionAt(timeMs: Long): Long = lock.withLock {
        if (marks.isEmpty()) return head
        val i = floorIndex { it.timeMs <= timeMs }
        val pos = marks[if (i < 0) 0 else i].pos
        alignDown(pos.coerceIn(alignUp(oldestLocked()).coerceAtMost(head), head))
    }

    /** Arrival time of the oldest byte a reader can still get. */
    fun oldestTime(): Long? = lock.withLock {
        if (marks.isEmpty()) return null
        val oldest = oldestLocked()
        val i = floorIndex { it.pos <= oldest }
        marks[if (i < 0) 0 else i].timeMs
    }

    // ---- Writer -----------------------------------------------------------------------------

    /** Appends [len] bytes. Returns false once the buffer is closed. Blocks while the reader is too far behind. */
    fun write(src: ByteArray, off: Int, len: Int): Boolean {
        var o = off
        var left = len
        while (left > 0) {
            val n = minOf(left, BUFFER_CHUNK_BYTES)
            lock.withLock {
                try {
                    while (!closed && !recording && head - consumer >= memoryLimit) changed.await()
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    return false
                }
                if (closed) return false
                val data = src.copyOfRange(o, o + n)
                if (recording) {
                    try {
                        writeFile(head, data)
                    } catch (e: IOException) {
                        failLocked(e)
                        return false
                    }
                }
                appendLocked(data)
            }
            o += n
            left -= n
        }
        return true
    }

    /** Pads with zero bytes up to the next TS packet boundary (after a reconnect, so a new stream starts aligned). */
    fun alignHead() {
        val pad = ((TS_PACKET_BYTES - head % TS_PACKET_BYTES) % TS_PACKET_BYTES).toInt()
        if (pad > 0) write(ByteArray(pad), 0, pad)
    }

    /** Ends the stream: readers get the remaining bytes, then end of stream or [failure]. */
    fun finish(failure: IOException?) {
        lock.withLock {
            finished = true
            this.failure = failure
            changed.signalAll()
        }
    }

    private fun failLocked(e: IOException) {
        finished = true
        failure = e
        changed.signalAll()
    }

    private fun appendLocked(data: ByteArray) {
        val now = clock()
        if (marks.isEmpty() || now - marks.last().timeMs >= MARK_INTERVAL_MS) marks.add(Mark(head, now))
        chunks.addLast(Chunk(head, data))
        head += data.size
        trimLocked()
        changed.signalAll()
    }

    private fun trimLocked() {
        while (chunks.size > 1) {
            val first = chunks.first()
            val remainingAfter = head - first.end
            if (remainingAfter >= memoryLimit && (recording || first.end <= consumer)) {
                chunks.removeFirst()
                memStart = first.end
            } else {
                break
            }
        }
        // Forget index marks that are no longer reachable.
        if (marks.size > 2) {
            val oldest = oldestLocked()
            var drop = 0
            while (drop + 1 < marks.size && marks[drop + 1].pos <= oldest) drop++
            if (drop > 0) marks.subList(0, drop).clear()
        }
    }

    /**
     * Starts persisting to the ring file, beginning with the bytes still held in memory. Returns
     * false when the file cannot be created or written (the buffer then stays memory-only).
     */
    fun startRecording(): Boolean = lock.withLock {
        if (closed) return false
        if (recording) return true
        if (capacityBytes <= 0) return false
        try {
            channel = openChannel()
            for (chunk in chunks) writeFile(chunk.start, chunk.data)
            fileStart = memStart
            recording = true
            // Wakes a writer that was held back by the not-recording backpressure.
            changed.signalAll()
            true
        } catch (_: IOException) {
            runCatching { channel?.close() }
            channel = null
            false
        }
    }

    // ---- Reader -----------------------------------------------------------------------------

    /**
     * Reads up to [len] bytes at [pos], waiting for data when [pos] is at the head. Returns the byte
     * count, [END] at a clean end of stream, or [OVERRUN] when [pos] fell out of the ring. Throws the
     * writer's failure once everything before it has been read, and [InterruptedIOException] when
     * interrupted or closed.
     */
    fun read(pos: Long, dst: ByteArray, off: Int, len: Int): Int {
        while (true) {
            var filePos = -1L
            var fileLen = 0
            lock.withLock {
                try {
                    while (true) {
                        if (closed) throw InterruptedIOException("timeshift buffer closed")
                        if (pos < head) break
                        if (finished) {
                            failure?.let { throw it }
                            return END
                        }
                        changed.await()
                    }
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException("interrupted")
                }
                if (pos >= memStart) {
                    val n = copyFromMemory(pos, dst, off, len)
                    consumer = pos + n
                    changed.signalAll()
                    return n
                }
                if (!recording || pos < oldestLocked()) return OVERRUN
                filePos = pos
                fileLen = minOf(len.toLong(), memStart - pos, BUFFER_CHUNK_BYTES.toLong()).toInt()
            }
            val n = readFile(filePos, dst, off, fileLen)
            lock.withLock {
                // The writer may have lapped this read while it was in flight.
                if (filePos < oldestLocked()) return OVERRUN
                if (n <= 0) throw IOException("timeshift file read returned $n")
                consumer = filePos + n
                changed.signalAll()
                return n
            }
        }
    }

    private fun copyFromMemory(pos: Long, dst: ByteArray, off: Int, len: Int): Int {
        val chunk = chunks.first { pos >= it.start && pos < it.end }
        val from = (pos - chunk.start).toInt()
        val n = minOf(len, chunk.data.size - from)
        System.arraycopy(chunk.data, from, dst, off, n)
        return n
    }

    // ---- File ring --------------------------------------------------------------------------

    private fun writeFile(logicalStart: Long, data: ByteArray) {
        val ch = channel ?: throw IOException("no timeshift file")
        var written = 0
        while (written < data.size) {
            val physical = (logicalStart + written) % capacityBytes
            val n = minOf((data.size - written).toLong(), capacityBytes - physical).toInt()
            val buf = ByteBuffer.wrap(data, written, n)
            var at = physical
            while (buf.hasRemaining()) at += ch.write(buf, at)
            written += n
        }
    }

    private fun readFile(logicalStart: Long, dst: ByteArray, off: Int, len: Int): Int {
        val ch = lock.withLock { channel } ?: throw IOException("no timeshift file")
        val physical = logicalStart % capacityBytes
        val n = minOf(len.toLong(), capacityBytes - physical).toInt()
        val buf = ByteBuffer.wrap(dst, off, n)
        var total = 0
        var at = physical
        while (buf.hasRemaining()) {
            val r = ch.read(buf, at)
            if (r < 0) break
            total += r
            at += r
        }
        return total
    }

    override fun close() {
        lock.withLock {
            closed = true
            chunks.clear()
            marks.clear()
            runCatching { channel?.close() }
            channel = null
            changed.signalAll()
        }
    }

    // ---- Helpers ----------------------------------------------------------------------------

    private inline fun floorIndex(predicate: (Mark) -> Boolean): Int {
        var lo = 0
        var hi = marks.size - 1
        var found = -1
        while (lo <= hi) {
            val mid = (lo + hi) ushr 1
            if (predicate(marks[mid])) {
                found = mid
                lo = mid + 1
            } else {
                hi = mid - 1
            }
        }
        return found
    }

    companion object {
        const val END = -1
        const val OVERRUN = -2
        const val DEFAULT_MEMORY_LIMIT_BYTES = 2 * 1024 * 1024
        private const val MARK_INTERVAL_MS = 1_000L

        fun alignDown(pos: Long): Long = pos - pos % TS_PACKET_BYTES
        fun alignUp(pos: Long): Long = alignDown(pos + TS_PACKET_BYTES - 1)
    }
}
