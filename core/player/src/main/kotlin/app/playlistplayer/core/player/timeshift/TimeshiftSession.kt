package app.playlistplayer.core.player.timeshift

import java.io.Closeable
import java.io.IOException
import java.util.concurrent.CountDownLatch

/** One open provider connection. [read] returns -1 at end of stream. */
interface TimeshiftUpstream : Closeable {
    /** The resolved (post-redirect) URI, when known. */
    val uri: String?

    @Throws(IOException::class)
    fun read(buffer: ByteArray, offset: Int, length: Int): Int
}

fun interface TimeshiftUpstreamOpener {
    @Throws(IOException::class)
    fun open(): TimeshiftUpstream
}

/**
 * Owns the provider connection of one live channel for as long as the user may pause it. A pump
 * thread is the only reader of the connection and feeds [buffer]; the player reads the buffer through
 * [TimeshiftReader]s. At most one connection is ever open (providers often allow just one): a
 * reconnect closes the old one first.
 *
 * Reconnecting only happens while [TimeshiftBuffer.isRecording]: otherwise the end of the stream or an
 * error is handed to the player unchanged, so the normal retry / failover logic sees what it saw before
 * this feature. While recording, the player is usually paused and cannot react, so the pump retries
 * with a bounded budget; the stretch of missing stream is padded to a packet boundary.
 */
class TimeshiftSession(
    val key: String,
    val buffer: TimeshiftBuffer,
    private val opener: TimeshiftUpstreamOpener,
    private val isRetryable: (IOException) -> Boolean = { true },
    private val maxReconnects: Int = 5,
    private val reconnectDelayMs: Long = 1_000,
) : Closeable {

    private val opened = CountDownLatch(1)

    @Volatile private var openFailure: IOException? = null

    @Volatile private var resolvedUri: String? = null

    @Volatile private var closed = false

    @Volatile private var skipped = false

    @Volatile private var upstream: TimeshiftUpstream? = null

    private val thread = Thread(::pump, "timeshift-pump").apply { isDaemon = true }

    fun start() = thread.start()

    /** True when the buffer was moved forward because the player fell a whole ring behind. */
    var skippedAhead: Boolean
        get() = skipped
        internal set(value) {
            skipped = value
        }

    /** Waits for the first connection; rethrows its failure with the original type (HTTP errors stay classifiable). */
    @Throws(IOException::class)
    fun awaitOpened(): String? {
        try {
            opened.await()
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            throw java.io.InterruptedIOException("interrupted while opening")
        }
        openFailure?.let { throw it }
        return resolvedUri
    }

    /** True when the stream ended or failed and nothing more will arrive. */
    val isDead: Boolean get() = closed || buffer.isFinished

    fun reader(startPosition: Long): TimeshiftReader = TimeshiftReader(this, startPosition)

    private fun pump() {
        val chunk = ByteArray(PUMP_READ_BYTES)
        try {
            var current: TimeshiftUpstream
            try {
                current = opener.open()
            } catch (e: IOException) {
                openFailure = e
                buffer.finish(e)
                return
            } finally {
                opened.countDown()
            }
            upstream = current
            resolvedUri = current.uri
            var reconnects = 0
            while (!closed) {
                var error: IOException? = null
                val n = try {
                    current.read(chunk, 0, chunk.size)
                } catch (e: IOException) {
                    error = e
                    -1
                }
                if (n > 0) {
                    reconnects = 0
                    if (!buffer.write(chunk, 0, n)) return
                    continue
                }
                if (n == 0) continue
                // End of stream or error.
                if (closed) return
                if (!buffer.isRecording || (error != null && !isRetryable(error))) {
                    buffer.finish(error)
                    return
                }
                val next = reconnect(current, reconnects) ?: run {
                    buffer.finish(error ?: IOException("live stream ended"))
                    return
                }
                reconnects = next.second
                current = next.first
                upstream = current
            }
        } finally {
            runCatching { upstream?.close() }
        }
    }

    /** Closes [old] and opens a new connection, backing off between tries; null once the budget is spent. */
    private fun reconnect(old: TimeshiftUpstream, used: Int): Pair<TimeshiftUpstream, Int>? {
        runCatching { old.close() }
        var attempts = used
        while (!closed && attempts < maxReconnects) {
            attempts++
            try {
                Thread.sleep(reconnectDelayMs * attempts)
            } catch (_: InterruptedException) {
                return null
            }
            if (closed) return null
            try {
                val fresh = opener.open()
                buffer.alignHead()
                return fresh to attempts
            } catch (e: IOException) {
                if (!isRetryable(e)) return null
            }
        }
        return null
    }

    override fun close() {
        if (closed) return
        closed = true
        thread.interrupt()
        buffer.close()
        runCatching { upstream?.close() }
        opened.countDown()
    }

    private companion object {
        const val PUMP_READ_BYTES = 32 * 1024
    }
}

/** The player-side cursor over a [TimeshiftSession]: sequential reads; a lapped cursor jumps forward. */
class TimeshiftReader internal constructor(
    private val session: TimeshiftSession,
    startPosition: Long,
) {
    var position: Long = startPosition
        private set

    /** Waits for the provider's first response; see [TimeshiftSession.awaitOpened]. */
    @Throws(IOException::class)
    fun awaitOpened(): String? = session.awaitOpened()

    /** Returns the byte count, or -1 at end of stream. */
    @Throws(IOException::class)
    fun read(dst: ByteArray, off: Int, len: Int): Int {
        while (true) {
            val n = session.buffer.read(position, dst, off, len)
            when {
                n > 0 -> {
                    position += n
                    return n
                }
                n == TimeshiftBuffer.END -> return -1
                n == TimeshiftBuffer.OVERRUN -> {
                    // Fell a whole ring behind: continue from the oldest data that is safe from the writer.
                    val oldest = session.buffer.oldestPosition()
                    position = TimeshiftBuffer.alignUp(oldest + session.buffer.capacityBytes / 8)
                        .coerceAtMost(session.buffer.headPosition)
                    session.skippedAhead = true
                }
            }
        }
    }
}
