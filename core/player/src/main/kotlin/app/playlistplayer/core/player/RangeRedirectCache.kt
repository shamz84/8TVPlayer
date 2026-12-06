package app.playlistplayer.core.player

import okhttp3.HttpUrl
import okhttp3.Interceptor
import okhttp3.Response

/**
 * Reuses the provider's redirect target for mid-file ranged reads of the same URL.
 *
 * The provider 302s every stream request to a tokenised URL on another host. Seeking in a long TS
 * (catch-up) is a timestamp search of several `Range: bytes=N-` requests, and the extra round
 * trip roughly doubles each one. Only GETs whose range starts after byte 0 use a cached target
 * (live and first reads never send one), entries expire after [ttlMs], and a cached target that
 * does not answer 2xx is dropped and the original URL retried. URLs carry credentials: never log
 * them.
 */
class RangeRedirectCache(
    private val ttlMs: Long = DEFAULT_TTL_MS,
    private val clock: () -> Long = System::currentTimeMillis,
) : Interceptor {

    private class Entry(val target: HttpUrl, val storedAt: Long)

    private val entries = object : LinkedHashMap<String, Entry>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?) = size > MAX_ENTRIES
    }

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val key = request.url.toString()
        if (request.method == "GET" && isMidFileRange(request.header("Range"))) {
            val cached = synchronized(entries) {
                entries[key]?.takeIf { clock() - it.storedAt < ttlMs }
            }
            if (cached != null) {
                val response = chain.proceed(request.newBuilder().url(cached.target).build())
                if (response.isSuccessful) return response
                response.close()
                synchronized(entries) { entries.remove(key) }
            }
        }
        val response = chain.proceed(request)
        val finalUrl = response.request.url
        if (response.isSuccessful && finalUrl != request.url) {
            synchronized(entries) { entries[key] = Entry(finalUrl, clock()) }
        }
        return response
    }

    companion object {
        const val DEFAULT_TTL_MS = 120_000L
        private const val MAX_ENTRIES = 8
        private val RANGE_START = Regex("""^\s*bytes=(\d+)-""")

        internal fun isMidFileRange(range: String?): Boolean =
            range?.let { RANGE_START.find(it)?.groupValues?.get(1)?.toLongOrNull() }?.let { it > 0 } == true
    }
}
