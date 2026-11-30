package app.playlistplayer.core.sync.household

import app.playlistplayer.core.network.google.DeviceCode
import app.playlistplayer.core.network.google.DevicePoll
import app.playlistplayer.core.network.google.GoogleAuthException
import app.playlistplayer.core.network.google.GoogleDeviceAuth
import app.playlistplayer.core.sync.secure.GoogleAccount
import app.playlistplayer.core.sync.secure.SecureStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The Google account used for watch sync: TV-style sign-in (code on screen, approve on a phone),
 * the stored refresh token (SecureStore) and a cached access token. One account per device.
 */
class GoogleSession(
    private val secureStore: SecureStore,
    private val auth: GoogleDeviceAuth,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    sealed interface State {
        /** This build has no Google sign-in client configured. */
        data object Unavailable : State

        data object SignedOut : State

        data class SignedIn(val email: String?) : State
    }

    sealed interface SignInResult {
        data class SignedIn(val email: String?) : SignInResult

        data object Denied : SignInResult

        data object Expired : SignInResult
    }

    private val mutex = Mutex()
    private var accessToken: String? = null
    private var accessTokenExpiresAt = 0L

    private val _state = MutableStateFlow<State>(if (auth.isConfigured) State.SignedOut else State.Unavailable)
    val state: StateFlow<State> = _state.asStateFlow()

    /** Reads the stored account into [state] (call once at startup). */
    suspend fun load() {
        if (!auth.isConfigured) return
        _state.value = secureStore.googleAccount()?.let { State.SignedIn(it.email) } ?: State.SignedOut
    }

    suspend fun isSignedIn(): Boolean = auth.isConfigured && secureStore.googleAccount() != null

    /** Step 1: the code and address to show on screen. */
    suspend fun startSignIn(): DeviceCode = auth.start()

    /**
     * Step 2: waits (polling at Google's interval) until the user approves on their phone, denies,
     * or the code expires. Cancel the coroutine to abandon the sign-in.
     */
    suspend fun completeSignIn(code: DeviceCode): SignInResult {
        var intervalMs = code.intervalSeconds * 1000
        val deadline = clock() + code.expiresInSeconds * 1000
        while (clock() < deadline) {
            delay(intervalMs)
            when (val poll = auth.poll(code)) {
                DevicePoll.Pending -> Unit
                DevicePoll.SlowDown -> intervalMs += 5_000
                DevicePoll.Denied -> return SignInResult.Denied
                DevicePoll.Expired -> return SignInResult.Expired
                is DevicePoll.Authorized -> {
                    val refreshToken = poll.tokens.refreshToken
                        ?: throw GoogleAuthException("Google sign-in returned no refresh token", GoogleAuthException.Reason.BAD_RESPONSE)
                    val email = try {
                        auth.email(poll.tokens.accessToken)
                    } catch (e: GoogleAuthException) {
                        null
                    }
                    mutex.withLock {
                        secureStore.putGoogleAccount(GoogleAccount(refreshToken, email))
                        accessToken = poll.tokens.accessToken
                        accessTokenExpiresAt = clock() + poll.tokens.expiresInSeconds * 1000
                    }
                    _state.value = State.SignedIn(email)
                    return SignInResult.SignedIn(email)
                }
            }
        }
        return SignInResult.Expired
    }

    /** A valid access token, refreshing when needed; null when signed out (or the sign-in was revoked). */
    suspend fun accessToken(): String? = mutex.withLock {
        val cached = accessToken
        if (cached != null && clock() < accessTokenExpiresAt - EXPIRY_MARGIN_MS) return@withLock cached
        val account = secureStore.googleAccount() ?: return@withLock null
        try {
            val tokens = auth.refresh(account.refreshToken)
            accessToken = tokens.accessToken
            accessTokenExpiresAt = clock() + tokens.expiresInSeconds * 1000
            tokens.accessToken
        } catch (e: GoogleAuthException) {
            if (e.reason == GoogleAuthException.Reason.SIGNED_OUT) {
                secureStore.removeGoogleAccount()
                accessToken = null
                _state.value = State.SignedOut
                null
            } else {
                throw e
            }
        }
    }

    /** Drops the cached access token (after Drive rejected it). */
    suspend fun invalidate() = mutex.withLock { accessToken = null }

    /** Forgets the account on this device. The shared lists stay in the account's Drive. */
    suspend fun signOut() {
        mutex.withLock {
            secureStore.removeGoogleAccount()
            accessToken = null
        }
        _state.value = if (auth.isConfigured) State.SignedOut else State.Unavailable
    }

    private companion object {
        const val EXPIRY_MARGIN_MS = 60_000L
    }
}
