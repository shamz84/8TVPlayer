package app.playlistplayer.core.network.source

import app.playlistplayer.core.model.SourceReference
import app.playlistplayer.core.model.XtreamAccount
import app.playlistplayer.core.network.xtream.XtreamCategory
import app.playlistplayer.core.network.xtream.XtreamClient
import app.playlistplayer.core.network.xtream.XtreamException
import app.playlistplayer.core.network.xtream.XtreamLiveStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/**
 * The live channel list of an Xtream login (U24), read from `player_api.php`
 * (`get_live_categories` + `get_live_streams`) and rendered as an M3U for the normal parser, so
 * the playlist sync is shared with the Drive and M3U URL sources. `get.php` is not used: many
 * providers block or throttle it.
 *
 * The login is checked first (`player_api.php` without an action): a rejected or inactive account
 * is [SourceError.Unauthorized]. The fingerprint is a hash of the rendered M3U, so an unchanged
 * list returns [SourceFetchResult.Unchanged] without re-parsing.
 *
 * The rendered text holds credentials in every stream URL: it is never logged or persisted.
 */
class XtreamApiSource(
    private val client: XtreamClient,
    private val reference: SourceReference.Xtream,
) : PlaylistSource {

    override suspend fun <T> fetch(previous: SourceVersion?, consume: suspend (InputStream) -> T): SourceFetchResult<T> {
        val account = reference.account
        val bytes = try {
            val info = client.accountInfo(account)
            if (!info.isActive) return SourceFetchResult.Failed(SourceError.Unauthorized("The Xtream account was rejected or is not active"))
            val categories = client.liveCategories(account)
            val streams = ArrayList<XtreamLiveStream>()
            client.streamLiveStreams(account) { streams.addAll(it) }
            render(account, categories, streams)
        } catch (e: XtreamException) {
            return SourceFetchResult.Failed(errorOf(e))
        } catch (e: IOException) {
            return SourceFetchResult.Failed(SourceError.Network("Could not reach the Xtream server", e))
        }
        val md5 = HASH_PREFIX + MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
        val version = SourceVersion(md5 = md5, size = bytes.size.toLong())
        if (previous?.md5 == md5) return SourceFetchResult.Unchanged(version)
        val value = try {
            consume(ByteArrayInputStream(bytes))
        } catch (e: SourceConsumerException) {
            return SourceFetchResult.Failed(e.error)
        }
        return SourceFetchResult.Fetched(value, version)
    }

    override fun toString(): String = "XtreamApiSource(***)"

    companion object {
        private const val HASH_PREFIX = "sha256:"
        const val UNCATEGORISED = "Uncategorised"

        private fun errorOf(e: XtreamException): SourceError = when (e) {
            is XtreamException.AuthFailed -> SourceError.Unauthorized("The Xtream account was rejected")
            is XtreamException.Http -> when (e.code) {
                401, 403 -> SourceError.Unauthorized("The Xtream server refused the login (HTTP ${e.code})")
                404, 410 -> SourceError.NotFoundOrNotShared("The Xtream server has no player API (HTTP ${e.code})")
                429 -> SourceError.QuotaExceeded("The Xtream server is rate limiting (HTTP 429)")
                else -> SourceError.Other("Xtream API HTTP ${e.code}", e.code)
            }
            is XtreamException.Network -> SourceError.Network(e.message.orEmpty(), e)
            is XtreamException.Malformed -> SourceError.NotAPlaylist("The server did not answer as an Xtream panel")
        }

        /**
         * Renders the live list as M3U: groups in the provider's category order, channels in list
         * order within each group (`num` first when present). Internal for tests.
         */
        internal fun render(account: XtreamAccount, categories: List<XtreamCategory>, streams: List<XtreamLiveStream>): ByteArray {
            val names = LinkedHashMap<String, String>()
            categories.forEach { c -> c.categoryId?.let { id -> names.putIfAbsent(id, c.categoryName?.trim().orEmpty().ifEmpty { UNCATEGORISED }) } }
            val order = names.keys.withIndex().associate { (i, id) -> id to i }
            val sorted = streams.withIndex()
                .filter { it.value.streamId != null }
                .sortedWith(compareBy({ order[it.value.categoryId] ?: Int.MAX_VALUE }, { it.value.num ?: Int.MAX_VALUE }, { it.index }))
                .map { it.value }
            val base = account.baseUrl + "/live/" + encode(account.username) + "/" + encode(account.password) + "/"
            val out = ByteArrayOutputStream(sorted.size * 200 + 16)
            out.write("#EXTM3U\n".toByteArray(StandardCharsets.UTF_8))
            val line = StringBuilder()
            for (s in sorted) {
                line.setLength(0)
                val name = s.name?.trim().orEmpty().ifEmpty { "Channel ${s.streamId}" }
                line.append("#EXTINF:-1")
                attr(line, "tvg-id", s.epgChannelId)
                attr(line, "tvg-name", name)
                attr(line, "tvg-logo", s.streamIcon)
                attr(line, "group-title", names[s.categoryId] ?: UNCATEGORISED)
                if (s.archiveDays > 0) {
                    attr(line, "catchup", "xc")
                    attr(line, "catchup-days", s.archiveDays.toString())
                }
                line.append(',').append(name.replace('\n', ' ')).append('\n')
                line.append(base).append(s.streamId).append(".ts\n")
                out.write(line.toString().toByteArray(StandardCharsets.UTF_8))
            }
            return out.toByteArray()
        }

        private fun attr(sb: StringBuilder, key: String, value: String?) {
            val v = value?.trim()?.replace('"', '\'')?.replace('\n', ' ')
            if (v.isNullOrEmpty()) return
            sb.append(' ').append(key).append("=\"").append(v).append('"')
        }

        private fun encode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")
    }
}
