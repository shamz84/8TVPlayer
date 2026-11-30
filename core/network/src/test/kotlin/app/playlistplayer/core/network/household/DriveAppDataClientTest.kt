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

class DriveAppDataClientTest {
    private lateinit var server: MockWebServer
    private val token = "access-token-123"

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun client() = DriveAppDataClient(OkHttpClient(), apiBaseUrl = server.url("/drive/v3/"), uploadBaseUrl = server.url("/upload/drive/v3/"))

    private fun json(body: String, code: Int = 200) = MockResponse.Builder().code(code).setHeader("Content-Type", "application/json").body(body).build()

    @Test
    fun readFindsTheFileInTheAppFolderAndDownloadsIt() = runBlocking<Unit> {
        server.enqueue(json("""{"files":[{"id":"f1"}]}"""))
        server.enqueue(json("""{"v":1,"items":[{"t":"pick","k":"m:dune","u":7,"versionId":"v2"}]}"""))

        val file = client().read(token, "watch-abc.json")!!

        assertThat(file.id).isEqualTo("f1")
        assertThat(file.doc.items).containsExactly(HouseholdItem(t = "pick", k = "m:dune", u = 7, versionId = "v2"))
        val list = server.takeRequest()
        assertThat(list.url.queryParameter("spaces")).isEqualTo("appDataFolder")
        assertThat(list.url.queryParameter("q")).isEqualTo("name = 'watch-abc.json' and trashed = false")
        assertThat(list.headers["Authorization"]).isEqualTo("Bearer $token")
        assertThat(server.takeRequest().url.queryParameter("alt")).isEqualTo("media")
    }

    @Test
    fun readReturnsNullWhenThereIsNoFileYet() = runBlocking<Unit> {
        server.enqueue(json("""{"files":[]}"""))
        assertThat(client().read(token, "watch-abc.json")).isNull()
    }

    @Test
    fun aNewFileIsCreatedInTheAppFolderAndAnExistingOneIsOverwritten() = runBlocking<Unit> {
        server.enqueue(json("""{"id":"f2"}"""))
        server.enqueue(json("""{"id":"f1"}"""))
        val doc = HouseholdDoc(items = listOf(HouseholdItem(t = "fav", k = "MOVIE|m:dune", u = 5)))

        client().write(token, null, "watch-abc.json", doc)
        client().write(token, AppDataFile("f1", HouseholdDoc()), "watch-abc.json", doc)

        val create = server.takeRequest()
        assertThat(create.method).isEqualTo("POST")
        assertThat(create.url.queryParameter("uploadType")).isEqualTo("multipart")
        val createBody = create.body!!.utf8()
        assertThat(createBody).contains("\"parents\":[\"appDataFolder\"]")
        assertThat(createBody).contains("\"name\":\"watch-abc.json\"")
        assertThat(createBody).contains("\"k\":\"MOVIE|m:dune\"")
        val update = server.takeRequest()
        assertThat(update.method).isEqualTo("PATCH")
        assertThat(update.url.encodedPath).isEqualTo("/upload/drive/v3/files/f1")
        assertThat(update.body!!.utf8()).doesNotContain("null")
    }

    @Test
    fun anExpiredTokenIsAnAuthFailureWithoutTheToken() = runBlocking<Unit> {
        server.enqueue(json("""{"error":{"code":401}}""", code = 401))
        val e = assertThrows(HouseholdSyncException::class.java) { runBlocking { client().read(token, "watch-abc.json") } }
        assertThat(e.reason).isEqualTo(HouseholdSyncException.Reason.AUTH)
        assertThat(e.message).doesNotContain(token)
    }

    @Test
    fun aCorruptFileIsAnUnreadableResponse() = runBlocking<Unit> {
        server.enqueue(json("""{"files":[{"id":"f1"}]}"""))
        server.enqueue(json("<html>oops</html>"))
        val e = assertThrows(HouseholdSyncException::class.java) { runBlocking { client().read(token, "watch-abc.json") } }
        assertThat(e.reason).isEqualTo(HouseholdSyncException.Reason.BAD_RESPONSE)
    }
}
