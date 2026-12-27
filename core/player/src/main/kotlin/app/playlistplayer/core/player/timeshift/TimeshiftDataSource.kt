@file:OptIn(UnstableApi::class)

package app.playlistplayer.core.player.timeshift

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException

/**
 * [DataSource] for live TS items. When the controller has the item's URL armed, bytes come from the
 * [TimeshiftSession] buffer (the pump thread owns the provider connection); otherwise every call
 * passes straight to a plain [upstreamFactory] data source, so unwrapped playback is unchanged.
 *
 * Opening waits for the provider's first response, so connect failures and HTTP status errors reach
 * the player at `open` with their original types, exactly as with a direct connection.
 */
class TimeshiftDataSource(
    private val upstreamFactory: DataSource.Factory,
    private val controller: TimeshiftController,
) : DataSource {

    private val listeners = ArrayList<TransferListener>()
    private var direct: DataSource? = null
    private var reader: TimeshiftReader? = null
    private var openSpec: DataSpec? = null
    private var uri: Uri? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners.add(transferListener)
        direct?.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        val url = dataSpec.uri.toString()
        val attached = controller.attach(url, { openUpstream(dataSpec) }, ::isRetryable)
        if (attached == null) {
            val source = upstreamFactory.createDataSource()
            listeners.forEach(source::addTransferListener)
            direct = source
            return source.open(dataSpec)
        }
        listeners.forEach { it.onTransferInitializing(this, dataSpec, true) }
        reader = attached
        openSpec = dataSpec
        try {
            uri = attached.awaitOpened()?.let(Uri::parse) ?: dataSpec.uri
        } catch (e: IOException) {
            reader = null
            throw e
        }
        listeners.forEach { it.onTransferStart(this, dataSpec, true) }
        return C.LENGTH_UNSET.toLong()
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        direct?.let { return it.read(buffer, offset, length) }
        if (length == 0) return 0
        val source = reader ?: throw IOException("timeshift data source is not open")
        val n = source.read(buffer, offset, length)
        if (n < 0) return C.RESULT_END_OF_INPUT
        val spec = openSpec
        if (spec != null) listeners.forEach { it.onBytesTransferred(this, spec, true, n) }
        return n
    }

    override fun getUri(): Uri? = direct?.uri ?: uri

    override fun getResponseHeaders(): Map<String, List<String>> = direct?.responseHeaders ?: emptyMap()

    override fun close() {
        val source = direct
        if (source != null) {
            direct = null
            source.close()
            return
        }
        if (reader != null) {
            reader = null
            uri = null
            openSpec?.let { spec -> listeners.forEach { it.onTransferEnd(this, spec, true) } }
            openSpec = null
        }
    }

    private fun openUpstream(dataSpec: DataSpec): TimeshiftUpstream {
        val source = upstreamFactory.createDataSource()
        source.open(dataSpec)
        return object : TimeshiftUpstream {
            override val uri: String? get() = source.uri?.toString()

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                val n = source.read(buffer, offset, length)
                return if (n == C.RESULT_END_OF_INPUT) -1 else n
            }

            override fun close() = source.close()
        }
    }

    /** HTTP status errors will not fix themselves: hand them to the player's failover logic. */
    private fun isRetryable(e: IOException): Boolean = e !is HttpDataSource.InvalidResponseCodeException

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val controller: TimeshiftController,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = TimeshiftDataSource(upstreamFactory, controller)
    }
}
