package app.playlistplayer.core.network.household

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * Where a household's shared watch list lives: an owner-hosted Google Apps Script web app
 * ([relayUrl]) and the household's secret [key]. Both come from the personalised playlist's
 * `#EXTM3U` header ([ATTR_URL], [ATTR_KEY]) and are kept in SecureStore. Never log either.
 */
class HouseholdSyncConfig private constructor(val relayUrl: String, val key: String) {
    override fun equals(other: Any?): Boolean = other is HouseholdSyncConfig && other.relayUrl == relayUrl && other.key == key

    override fun hashCode(): Int = relayUrl.hashCode() * 31 + key.hashCode()

    override fun toString(): String = "HouseholdSyncConfig(<redacted>)"

    companion object {
        const val ATTR_URL = "x-8tv-sync-url"
        const val ATTR_KEY = "x-8tv-sync-key"

        private val KEY_PATTERN = Regex("[A-Za-z0-9_-]{32,128}")

        /**
         * A valid config, or null. Only an `https://script.google.com/macros/s/.../exec` relay is
         * accepted, so the key is never sent anywhere else or over plain HTTP.
         */
        fun of(relayUrl: String?, key: String?): HouseholdSyncConfig? {
            val url = relayUrl?.trim()?.toHttpUrlOrNull() ?: return null
            val k = key?.trim() ?: return null
            if (url.scheme != "https" || url.host != "script.google.com") return null
            val path = url.encodedPath
            if (!path.startsWith("/macros/s/") || !path.endsWith("/exec")) return null
            if (url.query != null || url.fragment != null) return null
            if (!KEY_PATTERN.matches(k)) return null
            return HouseholdSyncConfig(url.toString(), k)
        }

        /** From the playlist header attributes (names compared case-insensitively). */
        fun fromHeader(attributes: Map<String, String>): HouseholdSyncConfig? {
            fun attr(name: String) = attributes.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.value
            return of(attr(ATTR_URL), attr(ATTR_KEY))
        }

        /** For tests against a local server: skips the host check. */
        internal fun unchecked(relayUrl: String, key: String) = HouseholdSyncConfig(relayUrl, key)
    }
}

/**
 * One shared item, account-neutral (R15). [t] type (`fav`, `progress`, `pick`), [k] key,
 * [u] last change (epoch ms), [d] removed. Progress and pick fields are null for other types.
 * Contains no URLs, credentials or file ids (R14).
 */
@Serializable
data class HouseholdItem(
    val t: String,
    val k: String,
    val u: Long,
    val d: Boolean = false,
    val titleKey: String? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val kind: String? = null,
    val label: String? = null,
    val versionId: String? = null,
    val positionMs: Long? = null,
    val durationMs: Long? = null,
    val watched: Boolean? = null,
)

@Serializable
internal data class ExchangeRequest(val v: Int, val key: String, val items: List<HouseholdItem>)

@Serializable
internal data class ExchangeResponse(val ok: Boolean = false, val error: String? = null, val items: List<HouseholdItem> = emptyList())

/** A failed exchange; the message never contains the relay URL or the key. */
class HouseholdSyncException(message: String, val reason: Reason) : Exception(message) {
    enum class Reason { NETWORK, HTTP, UNKNOWN_HOUSEHOLD, BUSY, BAD_RESPONSE }
}

fun interface HouseholdRelay {
    /** Sends [items] (local changes) and returns the household's full shared list. */
    suspend fun exchange(config: HouseholdSyncConfig, items: List<HouseholdItem>): List<HouseholdItem>
}

/**
 * Talks to the Apps Script relay: one POST per exchange. Apps Script answers a POST with a 302 to
 * a `script.googleusercontent.com` echo URL, which OkHttp follows as a GET (redirects must stay on).
 */
class HouseholdSyncClient(
    private val httpClient: OkHttpClient,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : HouseholdRelay {

    override suspend fun exchange(config: HouseholdSyncConfig, items: List<HouseholdItem>): List<HouseholdItem> =
        withContext(ioDispatcher) {
            val body = json.encodeToString(ExchangeRequest.serializer(), ExchangeRequest(PROTOCOL_VERSION, config.key, items))
            // text/plain avoids a CORS-style preflight path in Apps Script; the body is still JSON.
            val request = Request.Builder().url(config.relayUrl)
                .post(body.toRequestBody("text/plain; charset=utf-8".toMediaType()))
                .header("Accept", "application/json")
                .build()
            try {
                httpClient.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw HouseholdSyncException("Household sync failed: HTTP ${response.code}", HouseholdSyncException.Reason.HTTP)
                    }
                    val parsed = json.decodeFromString(ExchangeResponse.serializer(), response.body.string())
                    if (!parsed.ok) {
                        val reason = when (parsed.error) {
                            "unknown_household" -> HouseholdSyncException.Reason.UNKNOWN_HOUSEHOLD
                            "busy" -> HouseholdSyncException.Reason.BUSY
                            else -> HouseholdSyncException.Reason.BAD_RESPONSE
                        }
                        throw HouseholdSyncException("Household sync refused: ${reason.name.lowercase()}", reason)
                    }
                    parsed.items
                }
            } catch (e: HouseholdSyncException) {
                throw e
            } catch (e: IOException) {
                throw HouseholdSyncException("Household sync failed: network error (${e.javaClass.simpleName})", HouseholdSyncException.Reason.NETWORK)
            } catch (e: SerializationException) {
                throw HouseholdSyncException("Household sync failed: unreadable response", HouseholdSyncException.Reason.BAD_RESPONSE)
            } catch (e: IllegalArgumentException) {
                throw HouseholdSyncException("Household sync failed: unreadable response", HouseholdSyncException.Reason.BAD_RESPONSE)
            }
        }

    companion object {
        const val PROTOCOL_VERSION = 1

        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
    }
}
