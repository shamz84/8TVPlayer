package app.playlistplayer.core.network.household

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class HouseholdSyncClientTest {
    private lateinit var server: MockWebServer
    private val key = "k".repeat(43)

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun client() = HouseholdSyncClient(OkHttpClient())

    private fun config() = HouseholdSyncConfig.unchecked(server.url("/macros/s/abc/exec").toString(), key)

    private fun json(body: String) = MockResponse.Builder().code(200).setHeader("Content-Type", "application/json").body(body).build()

    @Test
    fun onlyAnHttpsAppsScriptRelayAndALongKeyAreAccepted() {
        val url = "https://script.google.com/macros/s/AKfy123/exec"
        assertThat(HouseholdSyncConfig.of(url, key)).isNotNull()
        assertThat(HouseholdSyncConfig.of("http://script.google.com/macros/s/AKfy123/exec", key)).isNull()
        assertThat(HouseholdSyncConfig.of("https://example.invalid/macros/s/AKfy123/exec", key)).isNull()
        assertThat(HouseholdSyncConfig.of("https://script.google.com/macros/s/AKfy123/dev", key)).isNull()
        assertThat(HouseholdSyncConfig.of("$url?x=1", key)).isNull()
        assertThat(HouseholdSyncConfig.of(url, "short")).isNull()
        assertThat(HouseholdSyncConfig.of(url, "k".repeat(40) + "!@")).isNull()
        assertThat(HouseholdSyncConfig.of(url, key).toString()).doesNotContain(key)
    }

    @Test
    fun theConfigIsReadFromPlaylistHeaderAttributes() {
        val attributes = mapOf("url-tvg" to "x", "X-8TV-Sync-Url" to "https://script.google.com/macros/s/A/exec", "x-8tv-sync-key" to key)
        assertThat(HouseholdSyncConfig.fromHeader(attributes)?.key).isEqualTo(key)
        assertThat(HouseholdSyncConfig.fromHeader(mapOf("url-tvg" to "x"))).isNull()
    }

    @Test
    fun postsTheKeyAndItemsAndFollowsTheAppsScriptRedirect() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(302).setHeader("Location", server.url("/echo?user_content_key=x")).build())
        server.enqueue(json("""{"ok":true,"v":1,"items":[{"t":"pick","k":"m:dune","u":7,"versionId":"v2"}]}"""))

        val items = client().exchange(config(), listOf(HouseholdItem(t = "fav", k = "MOVIE|m:dune", u = 5)))

        assertThat(items).containsExactly(HouseholdItem(t = "pick", k = "m:dune", u = 7, versionId = "v2"))
        val post = server.takeRequest()
        assertThat(post.method).isEqualTo("POST")
        val body = post.body!!.utf8()
        assertThat(body).contains("\"key\":\"$key\"")
        assertThat(body).contains("\"k\":\"MOVIE|m:dune\"")
        assertThat(body).doesNotContain("null")
        assertThat(server.takeRequest().method).isEqualTo("GET")
    }

    @Test
    fun anUnknownHouseholdIsReportedWithoutTheKeyOrUrl() = runBlocking<Unit> {
        server.enqueue(json("""{"ok":false,"error":"unknown_household"}"""))
        val e = assertThrows(HouseholdSyncException::class.java) { runBlocking { client().exchange(config(), emptyList()) } }
        assertThat(e.reason).isEqualTo(HouseholdSyncException.Reason.UNKNOWN_HOUSEHOLD)
        assertThat(e.message).doesNotContain(key)
        assertThat(e.message).doesNotContain("macros")
    }

    @Test
    fun anHtmlErrorPageIsAnUnreadableResponse() = runBlocking<Unit> {
        server.enqueue(MockResponse.Builder().code(200).body("<html>Script error</html>").build())
        val e = assertThrows(HouseholdSyncException::class.java) { runBlocking { client().exchange(config(), emptyList()) } }
        assertThat(e.reason).isEqualTo(HouseholdSyncException.Reason.BAD_RESPONSE)
    }
}
