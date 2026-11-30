package app.playlistplayer.core.sync.household

import app.playlistplayer.core.network.google.DeviceCode
import app.playlistplayer.core.network.google.GoogleDeviceAuth
import app.playlistplayer.core.sync.SyncHarness
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class GoogleSessionTest {
    @get:Rule
    val temp = TemporaryFolder()

    private lateinit var h: SyncHarness
    private lateinit var server: MockWebServer
    private var now = 1_000_000L

    @Before
    fun setUp() {
        h = SyncHarness(temp.root)
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.close()
        h.close()
    }

    private fun session(clientId: String = "client-id") = GoogleSession(
        h.secureStore,
        GoogleDeviceAuth(OkHttpClient(), clientId, "client-secret", oauthBaseUrl = server.url("/"), userInfoUrl = server.url("/userinfo")),
        clock = { now },
    )

    private fun json(body: String, code: Int = 200) = MockResponse.Builder().code(code).setHeader("Content-Type", "application/json").body(body).build()

    private val code = DeviceCode("dc", "ABCD-EFGH", "https://www.google.com/device", 600, 0)

    @Test
    fun approvingOnThePhoneSignsInStoresTheAccountAndReusesTheToken() = runBlocking<Unit> {
        server.enqueue(json("""{"error":"authorization_pending"}""", code = 428))
        server.enqueue(json("""{"access_token":"at1","expires_in":3600,"refresh_token":"rt"}"""))
        server.enqueue(json("""{"email":"someone@example.invalid"}"""))
        val s = session()

        assertThat(s.completeSignIn(code)).isEqualTo(GoogleSession.SignInResult.SignedIn("someone@example.invalid"))
        assertThat(s.state.value).isEqualTo(GoogleSession.State.SignedIn("someone@example.invalid"))
        assertThat(h.secureStore.googleAccount()?.refreshToken).isEqualTo("rt")
        assertThat(s.accessToken()).isEqualTo("at1")
        assertThat(server.requestCount).isEqualTo(3)

        // A new process: the stored account is loaded and a fresh access token is fetched.
        server.enqueue(json("""{"access_token":"at2","expires_in":3600}"""))
        val restarted = session()
        restarted.load()
        assertThat(restarted.state.value).isEqualTo(GoogleSession.State.SignedIn("someone@example.invalid"))
        assertThat(restarted.accessToken()).isEqualTo("at2")
    }

    @Test
    fun declineIsReportedAndNothingIsStored() = runBlocking<Unit> {
        server.enqueue(json("""{"error":"access_denied"}""", code = 403))
        assertThat(session().completeSignIn(code)).isEqualTo(GoogleSession.SignInResult.Denied)
        assertThat(h.secureStore.googleAccount()).isNull()
    }

    @Test
    fun aRevokedSignInSignsOutInsteadOfFailingForever() = runBlocking<Unit> {
        h.secureStore.putGoogleAccount(app.playlistplayer.core.sync.secure.GoogleAccount("rt", null))
        server.enqueue(json("""{"error":"invalid_grant"}""", code = 400))
        val s = session()
        s.load()

        assertThat(s.accessToken()).isNull()
        assertThat(s.state.value).isEqualTo(GoogleSession.State.SignedOut)
        assertThat(h.secureStore.googleAccount()).isNull()
    }

    @Test
    fun signingOutForgetsTheAccountAndABuildWithoutAClientIsUnavailable() = runBlocking<Unit> {
        h.secureStore.putGoogleAccount(app.playlistplayer.core.sync.secure.GoogleAccount("rt", "a@example.invalid"))
        val s = session()
        s.load()
        s.signOut()
        assertThat(s.isSignedIn()).isFalse()
        assertThat(s.state.value).isEqualTo(GoogleSession.State.SignedOut)
        assertThat(session(clientId = "").state.value).isEqualTo(GoogleSession.State.Unavailable)
    }
}
