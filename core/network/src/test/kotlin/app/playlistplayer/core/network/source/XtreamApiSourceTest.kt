package app.playlistplayer.core.network.source

import app.playlistplayer.core.model.SourceReference
import app.playlistplayer.core.model.XtreamAccount
import app.playlistplayer.core.network.xtream.XtreamCategory
import app.playlistplayer.core.network.xtream.XtreamClient
import app.playlistplayer.core.network.xtream.XtreamLiveStream
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

class XtreamApiSourceTest {
    private lateinit var server: MockWebServer
    private lateinit var account: XtreamAccount
    private val http = OkHttpClient.Builder().readTimeout(10, TimeUnit.SECONDS).build()

    private val active = """{"user_info":{"username":"alice","password":"s3cret","auth":1,"status":"Active","exp_date":"1893456000"},"server_info":{}}"""
    private val categories = """[{"category_id":"2","category_name":"UK | News"},{"category_id":"1","category_name":"UK | Entertainment"}]"""
    private val streams = """[
        {"num":5,"name":"BBC One","stream_id":101,"stream_icon":"http://logo.test/bbc1.png","epg_channel_id":"bbc1.uk","category_id":"1","tv_archive":1,"tv_archive_duration":7},
        {"num":1,"name":"Sky News","stream_id":202,"category_id":"2","tv_archive":0},
        {"num":2,"name":"Mystery","stream_id":303,"category_id":"99"},
        {"num":3,"name":"No id"}
    ]"""

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        account = XtreamAccount("http", server.hostName, server.port, "alice", "s3 cret")
    }

    @After
    fun tearDown() = server.close()

    private fun json(body: String, code: Int = 200) =
        MockResponse.Builder().code(code).setHeader("Content-Type", "application/json").body(body).build()

    private fun source() = XtreamApiSource(XtreamClient(http, Dispatchers.IO), SourceReference.Xtream(account))

    private fun fetchText(previous: SourceVersion? = null): SourceFetchResult<String> = runBlocking {
        source().fetch(previous) { it.readBytes().toString(Charsets.UTF_8) }
    }

    @Test
    fun `renders the live list as M3U in category order with catch-up attributes`() {
        server.enqueue(json(active))
        server.enqueue(json(categories))
        server.enqueue(json(streams))
        val result = fetchText() as SourceFetchResult.Fetched
        val lines = result.value.lines().filter { it.isNotBlank() }
        assertThat(lines.first()).isEqualTo("#EXTM3U")
        // News (category 2) first, then Entertainment, then the unknown category; the entry without an id is dropped.
        assertThat(lines.filter { it.startsWith("#EXTINF") }.map { it.substringAfterLast(',') })
            .containsExactly("Sky News", "BBC One", "Mystery").inOrder()
        val bbc = lines.first { it.endsWith(",BBC One") }
        assertThat(bbc).contains("""tvg-id="bbc1.uk"""")
        assertThat(bbc).contains("""tvg-logo="http://logo.test/bbc1.png"""")
        assertThat(bbc).contains("""group-title="UK | Entertainment"""")
        assertThat(bbc).contains("""catchup-days="7"""")
        assertThat(lines.first { it.endsWith(",Sky News") }).doesNotContain("catchup")
        assertThat(lines.first { it.endsWith(",Mystery") }).contains("""group-title="${XtreamApiSource.UNCATEGORISED}"""")
        assertThat(lines).contains("http://${server.hostName}:${server.port}/live/alice/s3%20cret/101.ts")
        assertThat(result.version.md5).startsWith("sha256:")
    }

    @Test
    fun `an unchanged list is reported unchanged`() {
        repeat(2) {
            server.enqueue(json(active))
            server.enqueue(json(categories))
            server.enqueue(json(streams))
        }
        val first = fetchText() as SourceFetchResult.Fetched
        val second = fetchText(first.version)
        assertThat(second).isInstanceOf(SourceFetchResult.Unchanged::class.java)
    }

    @Test
    fun `a rejected or inactive login is unauthorized`() {
        server.enqueue(json("""{"user_info":{"auth":0}}"""))
        assertThat((fetchText() as SourceFetchResult.Failed).error.kind).isEqualTo(SourceError.KIND_UNAUTHORIZED)
        server.enqueue(json("""{"user_info":{"auth":1,"status":"Expired"}}"""))
        assertThat((fetchText() as SourceFetchResult.Failed).error.kind).isEqualTo(SourceError.KIND_UNAUTHORIZED)
        server.enqueue(json("", code = 401))
        assertThat((fetchText() as SourceFetchResult.Failed).error.kind).isEqualTo(SourceError.KIND_UNAUTHORIZED)
    }

    @Test
    fun `an unreachable server is a network error`() {
        server.close()
        assertThat((fetchText() as SourceFetchResult.Failed).error.kind).isEqualTo(SourceError.KIND_NETWORK)
    }

    @Test
    fun `render never needs the network and toString hides the account`() {
        val bytes = XtreamApiSource.render(
            XtreamAccount("https", "p.test", null, "u", "p"),
            listOf(XtreamCategory("1", "Films")),
            listOf(XtreamLiveStream(name = "A \"quoted\" name", streamId = 1, categoryId = "1")),
        ).toString(Charsets.UTF_8)
        assertThat(bytes).contains("""tvg-name="A 'quoted' name"""")
        assertThat(bytes).contains("https://p.test/live/u/p/1.ts")
        assertThat(source().toString()).isEqualTo("XtreamApiSource(***)")
        assertThat(SourceReference.Xtream(account).toString()).doesNotContain("alice")
    }
}
