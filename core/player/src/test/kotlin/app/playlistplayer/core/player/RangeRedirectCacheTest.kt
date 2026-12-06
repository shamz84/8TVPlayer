package app.playlistplayer.core.player

import com.google.common.truth.Truth.assertThat
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.After
import org.junit.Test

class RangeRedirectCacheTest {

    private val server = MockWebServer().apply { start() }
    private var now = 0L
    private val client = OkHttpClient.Builder().addInterceptor(RangeRedirectCache(ttlMs = 1_000, clock = { now })).build()

    @After
    fun tearDown() = server.close()

    private fun redirect() = MockResponse.Builder().code(302).addHeader("Location", server.url("/token/1.ts")).build()

    private fun partial() = MockResponse.Builder().code(206).body("ts").build()

    private fun get(range: String? = null): Int {
        val request = Request.Builder().url(server.url("/timeshift/1.ts")).apply { range?.let { header("Range", it) } }.build()
        return client.newCall(request).execute().use { it.code }
    }

    private fun paths(n: Int) = List(n) { server.takeRequest().url.encodedPath }

    @Test
    fun midFileRange_reusesRedirectTarget() {
        server.enqueue(redirect()); server.enqueue(MockResponse.Builder().code(200).body("ts").build())
        server.enqueue(partial())
        assertThat(get()).isEqualTo(200)
        assertThat(get("bytes=1000-")).isEqualTo(206)
        assertThat(paths(3)).containsExactly("/timeshift/1.ts", "/token/1.ts", "/token/1.ts").inOrder()
    }

    @Test
    fun noRangeOrRangeFromZero_alwaysGoesToOriginal() {
        repeat(3) { server.enqueue(redirect()); server.enqueue(partial()) }
        get(); get(); get("bytes=0-")
        assertThat(paths(6).filter { it == "/timeshift/1.ts" }).hasSize(3)
    }

    @Test
    fun failingCachedTarget_isDroppedAndOriginalRetried() {
        server.enqueue(redirect()); server.enqueue(partial())
        server.enqueue(MockResponse.Builder().code(403).build())
        server.enqueue(redirect()); server.enqueue(partial())
        get()
        assertThat(get("bytes=5000-")).isEqualTo(206)
        assertThat(paths(5)).containsExactly(
            "/timeshift/1.ts", "/token/1.ts", "/token/1.ts", "/timeshift/1.ts", "/token/1.ts",
        ).inOrder()
    }

    @Test
    fun expiredEntry_isNotUsed() {
        server.enqueue(redirect()); server.enqueue(partial())
        server.enqueue(redirect()); server.enqueue(partial())
        get()
        now = 1_000
        get("bytes=5000-")
        assertThat(paths(4)[2]).isEqualTo("/timeshift/1.ts")
    }

    @Test
    fun rangeParsing() {
        assertThat(RangeRedirectCache.isMidFileRange("bytes=188-")).isTrue()
        assertThat(RangeRedirectCache.isMidFileRange("bytes=188-999")).isTrue()
        assertThat(RangeRedirectCache.isMidFileRange("bytes=0-")).isFalse()
        assertThat(RangeRedirectCache.isMidFileRange("bytes=-500")).isFalse()
        assertThat(RangeRedirectCache.isMidFileRange(null)).isFalse()
    }
}
