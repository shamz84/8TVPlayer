package app.playlistplayer.core.network.google

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.FormBody
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** What the TV shows: "go to [verificationUrl] and enter [userCode]". [deviceCode] is secret. */
class DeviceCode(
    val deviceCode: String,
    val userCode: String,
    val verificationUrl: String,
    val expiresInSeconds: Long,
    val intervalSeconds: Long,
) {
    override fun toString(): String = "DeviceCode(userCode=$userCode, <redacted>)"
}

/** Tokens from Google. Never log them. */
class GoogleTokens(val accessToken: String, val expiresInSeconds: Long, val refreshToken: String?) {
    override fun toString(): String = "GoogleTokens(<redacted>)"
}

sealed interface DevicePoll {
    /** The user has not finished on their phone yet. */
    data object Pending : DevicePoll

    /** Polling too fast: wait longer. */
    data object SlowDown : DevicePoll

    data object Denied : DevicePoll

    data object Expired : DevicePoll

    class Authorized(val tokens: GoogleTokens) : DevicePoll
}

/** A failure that never carries tokens, codes or the client secret. */
class GoogleAuthException(message: String, val reason: Reason) : Exception(message) {
    enum class Reason {
        /** The refresh token was revoked or expired: the user must sign in again. */
        SIGNED_OUT,
        NETWORK,
        HTTP,
        BAD_RESPONSE,
    }
}

/**
 * Google OAuth for TVs and limited-input devices (code on the TV, approval on a phone). Scopes are
 * limited to files the app creates in Drive plus the account email shown in Settings.
 */
class GoogleDeviceAuth(
    private val httpClient: OkHttpClient,
    private val clientId: String,
    private val clientSecret: String,
    private val oauthBaseUrl: HttpUrl = "https://oauth2.googleapis.com/".toHttpUrl(),
    private val userInfoUrl: HttpUrl = "https://openidconnect.googleapis.com/v1/userinfo".toHttpUrl(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    val isConfigured: Boolean get() = clientId.isNotBlank() && clientSecret.isNotBlank()

    suspend fun start(scopes: List<String> = SCOPES): DeviceCode = post("device/code") {
        add("client_id", clientId)
        add("scope", scopes.joinToString(" "))
    }.let { body ->
        val dto = decode(DeviceCodeDto.serializer(), body)
        DeviceCode(dto.deviceCode, dto.userCode, dto.verificationUrl, dto.expiresIn, dto.interval.coerceAtLeast(1))
    }

    suspend fun poll(code: DeviceCode): DevicePoll {
        val body = post("token", acceptErrors = true) {
            add("client_id", clientId)
            add("client_secret", clientSecret)
            add("device_code", code.deviceCode)
            add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
        }
        val dto = decode(TokenDto.serializer(), body)
        return when (dto.error) {
            null -> DevicePoll.Authorized(dto.toTokens())
            "authorization_pending" -> DevicePoll.Pending
            "slow_down" -> DevicePoll.SlowDown
            "access_denied" -> DevicePoll.Denied
            "expired_token" -> DevicePoll.Expired
            else -> throw GoogleAuthException("Google sign-in failed (${dto.error})", GoogleAuthException.Reason.HTTP)
        }
    }

    suspend fun refresh(refreshToken: String): GoogleTokens {
        val body = post("token", acceptErrors = true) {
            add("client_id", clientId)
            add("client_secret", clientSecret)
            add("refresh_token", refreshToken)
            add("grant_type", "refresh_token")
        }
        val dto = decode(TokenDto.serializer(), body)
        return when (dto.error) {
            null -> dto.toTokens()
            "invalid_grant" -> throw GoogleAuthException("Google sign-in expired", GoogleAuthException.Reason.SIGNED_OUT)
            else -> throw GoogleAuthException("Google token refresh failed (${dto.error})", GoogleAuthException.Reason.HTTP)
        }
    }

    /** The signed-in account's email, shown in Settings so people know which account syncs. */
    suspend fun email(accessToken: String): String? = withContext(ioDispatcher) {
        val request = Request.Builder().url(userInfoUrl).header("Authorization", "Bearer $accessToken").build()
        call(request, acceptErrors = false).let { decode(UserInfoDto.serializer(), it).email }
    }

    private suspend fun post(path: String, acceptErrors: Boolean = false, form: FormBody.Builder.() -> Unit): String =
        withContext(ioDispatcher) {
            val request = Request.Builder().url(oauthBaseUrl.newBuilder().addPathSegments(path).build())
                .post(FormBody.Builder().apply(form).build())
                .build()
            call(request, acceptErrors)
        }

    private fun call(request: Request, acceptErrors: Boolean): String = try {
        httpClient.newCall(request).execute().use { response ->
            // OAuth errors come back as 4xx with a JSON "error" field; callers that expect them parse it.
            if (!response.isSuccessful && !(acceptErrors && response.code in 400..499)) {
                throw GoogleAuthException("Google sign-in failed: HTTP ${response.code}", GoogleAuthException.Reason.HTTP)
            }
            response.body.string()
        }
    } catch (e: GoogleAuthException) {
        throw e
    } catch (e: IOException) {
        throw GoogleAuthException("Google sign-in failed: network error (${e.javaClass.simpleName})", GoogleAuthException.Reason.NETWORK)
    }

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, body: String): T = try {
        json.decodeFromString(serializer, body)
    } catch (e: SerializationException) {
        throw GoogleAuthException("Google sign-in failed: unreadable response", GoogleAuthException.Reason.BAD_RESPONSE)
    } catch (e: IllegalArgumentException) {
        throw GoogleAuthException("Google sign-in failed: unreadable response", GoogleAuthException.Reason.BAD_RESPONSE)
    }

    @Serializable
    private data class DeviceCodeDto(
        @SerialName("device_code") val deviceCode: String,
        @SerialName("user_code") val userCode: String,
        @SerialName("verification_url") val verificationUrl: String,
        @SerialName("expires_in") val expiresIn: Long,
        val interval: Long = 5,
    )

    @Serializable
    private data class TokenDto(
        @SerialName("access_token") val accessToken: String? = null,
        @SerialName("expires_in") val expiresIn: Long = 3600,
        @SerialName("refresh_token") val refreshToken: String? = null,
        val error: String? = null,
    ) {
        fun toTokens(): GoogleTokens {
            val token = accessToken ?: throw GoogleAuthException("Google sign-in failed: no token", GoogleAuthException.Reason.BAD_RESPONSE)
            return GoogleTokens(token, expiresIn, refreshToken)
        }
    }

    @Serializable
    private data class UserInfoDto(val email: String? = null)

    companion object {
        /**
         * Files the app creates in Drive (`drive.file`, non-sensitive: no access to other files), plus
         * the account email for Settings. The TV flow rejects `drive.appdata` with `invalid_scope`.
         */
        val SCOPES = listOf("openid", "email", "https://www.googleapis.com/auth/drive.file")

        private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    }
}
