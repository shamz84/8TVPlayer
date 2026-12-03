package app.playlistplayer.core.network.google

import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test

class GoogleDeviceAuthTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() = server.close()

    private fun auth(clientId: String = "client-id", clientSecret: String = "client-secret") = GoogleDeviceAuth(
        OkHttpClient(), clientId, clientSecret, oauthBaseUrl = server.url("/"), userInfoUrl = server.url("/userinfo"),
    )

    private fun json(body: String, code: Int = 200) = MockResponse.Builder().code(code).setHeader("Content-Type", "application/json").body(body).build()

    private val code = DeviceCode("device-secret", "ABCD-EFGH", "https://www.google.com/device", 1800, 5)

    @Test
    fun startRequestsTheDriveFileScopeAndReturnsTheCodeToShow() = runBlocking<Unit> {
        server.enqueue(json("""{"device_code":"dc","user_code":"ABCD-EFGH","verification_url":"https://www.google.com/device","expires_in":1800,"interval":5}"""))

        val started = auth().start()

        assertThat(started.userCode).isEqualTo("ABCD-EFGH")
        assertThat(started.verificationUrl).isEqualTo("https://www.google.com/device")
        assertThat(started.toString()).doesNotContain("dc")
        val request = server.takeRequest()
        assertThat(request.url.encodedPath).isEqualTo("/device/code")
        val body = request.body!!.utf8()
        assertThat(body).contains("client_id=client-id")
        assertThat(body).contains("drive.file")
        assertThat(body).doesNotContain("drive.appdata")
        assertThat(body).doesNotContain("client-secret")
    }

    @Test
    fun pollingMapsPendingSlowDownDeniedExpiredAndSuccess() = runBlocking<Unit> {
        server.enqueue(json("""{"error":"authorization_pending"}""", code = 428))
        server.enqueue(json("""{"error":"slow_down"}""", code = 403))
        server.enqueue(json("""{"error":"access_denied"}""", code = 403))
        server.enqueue(json("""{"error":"expired_token"}""", code = 400))
        server.enqueue(json("""{"access_token":"at","expires_in":3599,"refresh_token":"rt"}"""))

        val a = auth()
        assertThat(a.poll(code)).isEqualTo(DevicePoll.Pending)
        assertThat(a.poll(code)).isEqualTo(DevicePoll.SlowDown)
        assertThat(a.poll(code)).isEqualTo(DevicePoll.Denied)
        assertThat(a.poll(code)).isEqualTo(DevicePoll.Expired)
        val ok = a.poll(code) as DevicePoll.Authorized
        assertThat(ok.tokens.refreshToken).isEqualTo("rt")
        assertThat(ok.tokens.toString()).doesNotContain("rt")
        assertThat(server.takeRequest().body!!.utf8()).contains("grant_type=urn%3Aietf%3Aparams%3Aoauth%3Agrant-type%3Adevice_code")
    }

    @Test
    fun aRevokedRefreshTokenMeansSignedOut() = runBlocking<Unit> {
        server.enqueue(json("""{"error":"invalid_grant"}""", code = 400))
        val e = assertThrows(GoogleAuthException::class.java) { runBlocking { auth().refresh("rt") } }
        assertThat(e.reason).isEqualTo(GoogleAuthException.Reason.SIGNED_OUT)
        assertThat(e.message).doesNotContain("rt")
    }

    @Test
    fun theAccountEmailIsReadWithTheAccessToken() = runBlocking<Unit> {
        server.enqueue(json("""{"email":"someone@example.invalid"}"""))
        assertThat(auth().email("at")).isEqualTo("someone@example.invalid")
        assertThat(server.takeRequest().headers["Authorization"]).isEqualTo("Bearer at")
    }

    @Test
    fun withoutAClientIdTheFeatureIsUnavailable() {
        assertThat(auth(clientId = "").isConfigured).isFalse()
        assertThat(auth().isConfigured).isTrue()
    }
}
