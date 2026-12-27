package app.playlistplayer.core.player.timeshift

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.util.concurrent.atomic.AtomicLong

class TimeshiftTest {
    private val dir: File = Files.createTempDirectory("timeshift-test").toFile()
    private val now = AtomicLong(1_000_000)
    private val clock: () -> Long = { now.get() }
    private val toClose = mutableListOf<AutoCloseable>()

    @After
    fun cleanUp() {
        toClose.forEach { runCatching { it.close() } }
        dir.deleteRecursively()
    }

    private fun buffer(capacity: Long = 1L shl 20, memory: Int = 256 * 1024): TimeshiftBuffer {
        val file = File(dir, "ring-${toClose.size}.bin")
        return TimeshiftBuffer(
            capacityBytes = capacity,
            openChannel = {
                FileChannel.open(file.toPath(), StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE)
            },
            memoryLimit = memory,
            clock = clock,
        ).also { toClose += it }
    }

    private fun bytes(from: Int, count: Int) = ByteArray(count) { ((from + it) % 251).toByte() }

    private fun TimeshiftBuffer.readFully(from: Long, count: Int): ByteArray {
        val out = ByteArray(count)
        var pos = from
        var got = 0
        while (got < count) {
            val n = read(pos, out, got, count - got)
            assertTrue("read returned $n", n > 0)
            got += n
            pos += n
        }
        return out
    }

    @Test
    fun `bytes come back in order from memory`() {
        val b = buffer()
        val data = bytes(0, 100_000)
        assertTrue(b.write(data, 0, data.size))
        assertArrayEquals(data, b.readFully(0, data.size))
        assertEquals(data.size.toLong(), b.consumerPosition)
    }

    @Test
    fun `the writer waits for the reader while not recording`() {
        val b = buffer(memory = 128 * 1024)
        val wrote = AtomicLong()
        val thread = Thread {
            repeat(10) { b.write(bytes(it, 64 * 1024), 0, 64 * 1024); wrote.addAndGet(64 * 1024) }
        }.apply { isDaemon = true; start() }
        Thread.sleep(300)
        // Two chunks fill the 128 KB window; the writer is blocked on the third.
        assertTrue("writer should be held back, wrote ${wrote.get()}", wrote.get() <= 3 * 64 * 1024)
        // Reading releases it: all ten chunks arrive in order.
        for (i in 0 until 10) assertArrayEquals(bytes(i, 64 * 1024), b.readFully(i * 64L * 1024, 64 * 1024))
        thread.join(3_000)
        assertEquals(640L * 1024, wrote.get())
    }

    @Test
    fun `starting to record releases a writer held back by a stopped reader`() {
        val b = buffer(capacity = 4L shl 20, memory = 128 * 1024)
        val wrote = AtomicLong()
        val thread = Thread {
            repeat(10) { b.write(bytes(it, 64 * 1024), 0, 64 * 1024); wrote.addAndGet(64 * 1024) }
        }.apply { isDaemon = true; start() }
        Thread.sleep(300)
        assertTrue("writer should be blocked, wrote ${wrote.get()}", wrote.get() <= 2 * 64 * 1024)
        // The reader never moves (paused); recording must let the writer carry on by itself.
        assertTrue(b.startRecording())
        thread.join(3_000)
        assertEquals(640L * 1024, wrote.get())
    }

    @Test
    fun `recording keeps reading while the reader is stopped and serves earlier bytes`() {
        val b = buffer(capacity = 4L shl 20, memory = 128 * 1024)
        val first = bytes(0, 64 * 1024)
        b.write(first, 0, first.size)
        assertTrue(b.startRecording())
        val more = bytes(7, 1_000_000)
        assertTrue(b.write(more, 0, more.size))
        assertEquals((first.size + more.size).toLong(), b.headPosition)
        // The memory window has moved far past the start; these reads come from the file.
        assertArrayEquals(first, b.readFully(0, first.size))
        assertArrayEquals(more.copyOfRange(0, 5_000), b.readFully(first.size.toLong(), 5_000))
        assertEquals(0L, b.oldestPosition())
    }

    @Test
    fun `a reader parked between packets right at the recording start is still served`() {
        val b = buffer(capacity = 4L shl 20, memory = 256 * 1024)
        // 100 000 is not a multiple of 188: the recording starts mid-packet.
        b.write(bytes(0, 100_000), 0, 100_000)
        assertEquals(40_000, b.readFully(0, 40_000).size)
        val pos = b.consumerPosition
        b.startRecording()
        b.write(bytes(5, 200_000), 0, 200_000)
        val out = ByteArray(100)
        assertTrue(b.read(pos, out, 0, 100) > 0)
        assertTrue(b.oldestPosition() <= pos)
    }

    @Test
    fun `a reader that falls a whole ring behind is told it was overrun`() {
        val b = buffer(capacity = 256 * 1024, memory = 64 * 1024)
        b.startRecording()
        val chunk = bytes(0, 64 * 1024)
        repeat(12) { b.write(chunk, 0, chunk.size) }
        val out = ByteArray(1024)
        assertEquals(TimeshiftBuffer.OVERRUN, b.read(0, out, 0, out.size))
        assertTrue(b.oldestPosition() >= 12L * 64 * 1024 - 256 * 1024)
        // Reading from the oldest valid position works and returns the right bytes.
        val oldest = b.oldestPosition()
        val n = b.read(oldest, out, 0, out.size)
        assertEquals(out.size, n)
        assertEquals(((oldest) % (64 * 1024)).let { chunk[it.toInt()] }, out[0])
    }

    @Test
    fun `the end of the stream is delivered after the buffered bytes`() {
        val b = buffer()
        b.write(bytes(0, 10), 0, 10)
        b.finish(null)
        val out = ByteArray(32)
        assertEquals(10, b.read(0, out, 0, 32))
        assertEquals(TimeshiftBuffer.END, b.read(10, out, 0, 32))
    }

    @Test
    fun `a failure is thrown once the bytes before it are read`() {
        val b = buffer()
        b.write(bytes(0, 10), 0, 10)
        b.finish(IOException("boom"))
        val out = ByteArray(32)
        assertEquals(10, b.read(0, out, 0, 32))
        try {
            b.read(10, out, 0, 32)
            throw AssertionError("expected failure")
        } catch (e: IOException) {
            assertEquals("boom", e.message)
        }
    }

    @Test
    fun `time index maps positions and times both ways`() {
        val b = buffer(capacity = 8L shl 20, memory = 8L.toInt() shl 20)
        b.startRecording()
        repeat(10) {
            b.write(bytes(0, 50_000), 0, 50_000)
            now.addAndGet(1_000)
        }
        val start = 1_000_000L
        assertEquals(start, b.timeAt(0))
        assertEquals(start + 5_000, b.timeAt(250_000))
        assertEquals(start, b.oldestTime())
        val pos = b.positionAt(start + 5_000)
        assertEquals(0L, pos % TS_PACKET_BYTES)
        assertEquals(250_000L - 250_000L % TS_PACKET_BYTES, pos)
    }

    @Test
    fun `alignHead pads to a packet boundary`() {
        val b = buffer()
        b.write(bytes(0, 200), 0, 200)
        b.alignHead()
        assertEquals(376L, b.headPosition)
    }

    // ---- Session ---------------------------------------------------------------------------

    private inner class FakeUpstream(private val script: List<Any>, private val paced: Boolean = false) : TimeshiftUpstream {
        private var index = 0
        private var offset = 0
        private val t0 = now.get()

        @Volatile private var closed = false
        override val uri: String = "http://host/final.ts"

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            while (true) {
                if (closed) throw IOException("closed")
                if (index >= script.size) {
                    Thread.sleep(10)
                    continue
                }
                when (val step = script[index]) {
                    is Long -> {
                        Thread.sleep(step)
                        index++
                    }
                    is ByteArray -> {
                        // A paced provider only delivers second k once the simulated clock reaches it.
                        if (paced && now.get() < t0 + (index + 1) * 1_000L) {
                            Thread.sleep(2)
                            continue
                        }
                        val n = minOf(length, step.size - this.offset)
                        System.arraycopy(step, this.offset, buffer, offset, n)
                        this.offset += n
                        if (this.offset == step.size) {
                            index++
                            this.offset = 0
                        }
                        return n
                    }
                    is IOException -> {
                        index++
                        throw step
                    }
                    else -> {
                        index++
                        return -1
                    }
                }
            }
        }

        override fun close() {
            closed = true
        }
    }

    private fun session(
        opener: TimeshiftUpstreamOpener,
        retryable: (IOException) -> Boolean = { true },
        maxReconnects: Int = 3,
        buffer: TimeshiftBuffer = buffer(),
    ) = TimeshiftSession("k", buffer, opener, retryable, maxReconnects, reconnectDelayMs = 5).also { toClose += it }

    @Test
    fun `a session reads the provider into the buffer and reports the resolved uri`() {
        val data = bytes(0, 5_000)
        val s = session({ FakeUpstream(listOf(data, Unit)) })
        s.start()
        assertEquals("http://host/final.ts", s.awaitOpened())
        val reader = s.reader(0)
        val out = ByteArray(5_000)
        var got = 0
        while (got < out.size) got += reader.read(out, got, out.size - got)
        assertArrayEquals(data, out)
        assertEquals(-1, reader.read(ByteArray(8), 0, 8))
    }

    @Test
    fun `an open failure keeps its original type`() {
        val s = session({ throw IOException("no route") })
        s.start()
        try {
            s.awaitOpened()
            throw AssertionError("expected failure")
        } catch (e: IOException) {
            assertEquals("no route", e.message)
        }
    }

    @Test
    fun `a dropped connection is handed to the player while not recording`() {
        val s = session({ FakeUpstream(listOf(bytes(0, 100), IOException("reset"))) })
        s.start()
        s.awaitOpened()
        val reader = s.reader(0)
        val out = ByteArray(100)
        assertEquals(100, reader.read(out, 0, 100))
        try {
            reader.read(out, 0, 100)
            throw AssertionError("expected failure")
        } catch (e: IOException) {
            assertEquals("reset", e.message)
        }
    }

    @Test
    fun `while recording the session reconnects and pads to a packet`() {
        var opens = 0
        val b = buffer(capacity = 4L shl 20)
        val s = session({
            opens++
            if (opens == 1) FakeUpstream(listOf(bytes(0, 200), 300L, IOException("reset")))
            else FakeUpstream(listOf(bytes(1, 376)))
        }, buffer = b)
        s.start()
        s.awaitOpened()
        assertTrue(b.startRecording())
        val deadline = System.currentTimeMillis() + 3_000
        while (b.headPosition < 200 + 176 + 376 && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertEquals(2, opens)
        // 200 bytes, 176 bytes of padding, then the new stream starts on a packet boundary.
        assertEquals((200 + 176 + 376).toLong(), b.headPosition)
        val out = b.readFully(376, 4)
        assertArrayEquals(bytes(1, 4), out)
    }

    @Test
    fun `an http status error is not retried while recording`() {
        var opens = 0
        val b = buffer(capacity = 4L shl 20)
        val s = session({
            opens++
            if (opens == 1) FakeUpstream(listOf(bytes(0, 100), 300L, IOException("status 403"))) else throw IOException("unexpected")
        }, retryable = { false }, buffer = b)
        s.start()
        s.awaitOpened()
        b.startRecording()
        val deadline = System.currentTimeMillis() + 3_000
        while (!b.isFinished && System.currentTimeMillis() < deadline) Thread.sleep(10)
        assertTrue(b.isFinished)
        assertEquals("status 403", b.finishFailure?.message)
        assertEquals(1, opens)
    }

    // ---- Controller ------------------------------------------------------------------------

    private fun controller(capacity: Long = 4L shl 20, minFree: Long = 0): TimeshiftController {
        val cfg = TimeshiftConfig(enabled = true, capacityBytes = capacity, directory = dir, minFreeBytes = minFree, minCapacityBytes = 1L shl 20)
        return TimeshiftController(clock, cfg, TimeshiftController.SessionFactory { key, cap, file, opener, retryable, clk ->
            val buf = TimeshiftBuffer(
                capacityBytes = cap,
                openChannel = {
                    FileChannel.open(file!!.toPath(), StandardOpenOption.CREATE, StandardOpenOption.READ, StandardOpenOption.WRITE)
                },
                memoryLimit = 256 * 1024,
                clock = clk,
            )
            TimeshiftSession(key, buf, opener, retryable, 3, 5)
        }).also { c -> toClose += AutoCloseable { c.release() } }
    }

    /** A provider that sends [perSecond] bytes per simulated second for [seconds] seconds, then idles. */
    private fun feed(c: TimeshiftController, url: String, seconds: Int, perSecond: Int = 100_000): TimeshiftReader {
        val script = mutableListOf<Any>()
        repeat(seconds) { script += bytes(it, perSecond) }
        val reader = c.attach(url, { FakeUpstream(script, paced = true) }, { true })!!
        reader.awaitOpened()
        return reader
    }

    /** Reads [count] bytes, advancing the simulated clock one second per [perSecond] bytes read. */
    private fun TimeshiftReader.play(seconds: Int, perSecond: Int = 100_000) {
        val out = ByteArray(perSecond)
        repeat(seconds) {
            now.addAndGet(1_000)
            var got = 0
            while (got < perSecond) got += read(out, got, perSecond - got)
        }
    }

    @Test
    fun `an unarmed url is read directly`() {
        val c = controller()
        assertNull(c.attach("http://a/1.ts", { FakeUpstream(emptyList()) }, { true }))
    }

    @Test
    fun `behind live grows with the paused time and skips are planned from the picture`() {
        val c = controller()
        c.arm("u")
        val reader = feed(c, "u", seconds = 60)
        reader.play(10)
        // Picture is the reader's position; the player holds 2 s ahead of the picture.
        assertTrue(c.startRecording(bufferedAheadMs = 2_000))
        c.refresh(2_000)
        assertEquals(0L, c.state.value.behindLiveMs)
        assertTrue(c.state.value.recording)

        now.addAndGet(30_000)
        c.refresh(2_000)
        assertEquals(30_000L, c.state.value.behindLiveMs)

        // Rewinding is limited to where recording started: the picture is 2 s before the recording start.
        assertNull(c.planSkip(-10_000, 2_000))
        // Forward within 3 s of live goes live; further forward seeks.
        assertEquals(SkipPlan.GoLive, c.planSkip(+29_000, 2_000))
        assertNotNull(c.planSkip(+10_000, 2_000) as? SkipPlan.Seek)
    }

    @Test
    fun `after more is recorded the picture can rewind up to the recording start`() {
        val c = controller()
        c.arm("u")
        val reader = feed(c, "u", seconds = 60)
        reader.play(5)
        assertTrue(c.startRecording(0))
        reader.play(20)
        c.refresh(0)
        val back = c.state.value.canSkipBackMs
        assertTrue("canSkipBack was $back", back in 18_000..24_000)
        val plan = c.planSkip(-10_000, 0)
        assertTrue(plan is SkipPlan.Seek)
        val oldest = c.planSkip(-60_000, 0) as SkipPlan.Seek
        assertTrue(oldest.position <= (plan as SkipPlan.Seek).position)
    }

    @Test
    fun `a session is only kept for the same url while recording or when a seek is pending`() {
        val c = controller()
        c.arm("u")
        feed(c, "u", 5)
        assertFalse(c.keepsSessionFor("u"))
        c.startRecording(0)
        assertTrue(c.keepsSessionFor("u"))
        assertFalse(c.keepsSessionFor("other"))
        c.release()
        assertFalse(c.keepsSessionFor("u"))
    }

    @Test
    fun `a pending cursor starts the next attach there and expires`() {
        val c = controller()
        c.arm("u")
        val first = feed(c, "u", 20)
        first.play(5)
        c.startRecording(0)
        c.requestAttach(3 * 188L)
        assertEquals(3 * 188L, c.attach("u", { FakeUpstream(emptyList()) }, { true })!!.position)
        c.requestAttach(5 * 188L)
        now.addAndGet(11_000)
        // Expired: continue from where the previous reader stopped.
        assertTrue(c.attach("u", { FakeUpstream(emptyList()) }, { true })!!.position >= 500_000)
    }

    @Test
    fun `too little storage makes pausing unavailable`() {
        val c = controller(capacity = 4L shl 20, minFree = Long.MAX_VALUE / 2)
        c.arm("u")
        feed(c, "u", 2)
        assertFalse(c.startRecording(0))
        assertEquals(TimeshiftUnavailable.LOW_STORAGE, c.state.value.unavailable)
    }

    @Test
    fun `release deletes the ring file`() {
        val c = controller()
        c.arm("u")
        val r = feed(c, "u", 3)
        r.play(1)
        assertTrue(c.startRecording(0))
        assertTrue(dir.listFiles { f -> f.name.startsWith("timeshift-") }!!.isNotEmpty())
        c.release()
        assertTrue(dir.listFiles { f -> f.name.startsWith("timeshift-") }!!.isEmpty())
        assertFalse(c.state.value.recording)
    }
}
