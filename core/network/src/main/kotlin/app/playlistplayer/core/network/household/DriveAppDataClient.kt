package app.playlistplayer.core.network.household

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException

/**
 * One shared item, account-neutral. [t] type (`fav`, `progress`, `pick`), [k] key, [u] last change
 * (epoch ms), [d] removed. Progress and pick fields are null for other types. Contains no URLs,
 * credentials or file ids.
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

/** The shared list file: one per playlist in the app's "8TV Player" folder in the signed-in account's Drive. */
@Serializable
data class HouseholdDoc(val v: Int = 1, val items: List<HouseholdItem> = emptyList())

/** A failed sync step; the message never contains tokens or file ids. */
class HouseholdSyncException(message: String, val reason: Reason) : Exception(message) {
    enum class Reason { NOT_SIGNED_IN, AUTH, NETWORK, HTTP, BAD_RESPONSE }
}

/** A watch list file: its Drive id and parsed content. */
class AppDataFile(val id: String, val doc: HouseholdDoc)

/**
 * Drive v3 access with the `drive.file` scope and a caller-supplied access token: find, read,
 * create and overwrite small JSON files in an app-created "8TV Player" folder. With `drive.file`
 * the app only sees files it created itself, never the user's other files. Google's TV sign-in
 * flow rejects the hidden `drive.appdata` folder scope, hence a visible folder.
 */
class DriveAppDataClient(
    private val httpClient: OkHttpClient,
    private val apiBaseUrl: HttpUrl = "https://www.googleapis.com/drive/v3/".toHttpUrl(),
    private val uploadBaseUrl: HttpUrl = "https://www.googleapis.com/upload/drive/v3/".toHttpUrl(),
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    /** The named file, or null when it does not exist yet. */
    suspend fun read(accessToken: String, name: String): AppDataFile? = withContext(ioDispatcher) {
        val id = find(accessToken, "name = '${quote(name)}' and mimeType != '$FOLDER_TYPE' and trashed = false")
            ?: return@withContext null
        val media = apiBaseUrl.newBuilder().addPathSegment("files").addPathSegment(id).addQueryParameter("alt", "media").build()
        AppDataFile(id, decode(HouseholdDoc.serializer(), call(get(media, accessToken))))
    }

    /** Writes [doc] to [existing], or creates the named file in the app's folder. */
    suspend fun write(accessToken: String, existing: AppDataFile?, name: String, doc: HouseholdDoc): Unit = withContext(ioDispatcher) {
        val content = json.encodeToString(HouseholdDoc.serializer(), doc).toRequestBody(JSON_TYPE)
        val request = if (existing != null) {
            val url = uploadBaseUrl.newBuilder().addPathSegment("files").addPathSegment(existing.id)
                .addQueryParameter("uploadType", "media").build()
            Request.Builder().url(url).patch(content)
        } else {
            val url = uploadBaseUrl.newBuilder().addPathSegment("files").addQueryParameter("uploadType", "multipart").build()
            val folderId = folder(accessToken)
            val metadata = """{"name":${JsonPrimitive(name)},"mimeType":"application/json","parents":[${JsonPrimitive(folderId)}]}"""
            val body = MultipartBody.Builder().setType(RELATED)
                .addPart(metadata.toRequestBody(JSON_TYPE))
                .addPart(content)
                .build()
            Request.Builder().url(url).post(body)
        }
        call(request.header("Authorization", "Bearer $accessToken").build())
    }

    /** The app's "8TV Player" folder, created on first use. */
    private fun folder(accessToken: String): String {
        find(accessToken, "name = '${quote(FOLDER_NAME)}' and mimeType = '$FOLDER_TYPE' and trashed = false")?.let { return it }
        val url = apiBaseUrl.newBuilder().addPathSegment("files").addQueryParameter("fields", "id").build()
        val body = """{"name":${JsonPrimitive(FOLDER_NAME)},"mimeType":"$FOLDER_TYPE"}""".toRequestBody(JSON_TYPE)
        val created = call(Request.Builder().url(url).post(body).header("Authorization", "Bearer $accessToken").build())
        return decode(FileDto.serializer(), created).id
    }

    /** The first file matching [query] among those this app created, or null. */
    private fun find(accessToken: String, query: String): String? {
        val list = apiBaseUrl.newBuilder().addPathSegment("files")
            .addQueryParameter("q", query)
            .addQueryParameter("fields", "files(id)")
            .addQueryParameter("orderBy", "createdTime")
            .addQueryParameter("pageSize", "10")
            .build()
        return decode(FileListDto.serializer(), call(get(list, accessToken))).files.firstOrNull()?.id
    }

    private fun quote(value: String) = value.replace("\\", "").replace("'", "")

    private fun get(url: HttpUrl, accessToken: String) =
        Request.Builder().url(url).header("Authorization", "Bearer $accessToken").build()

    private fun call(request: Request): String = try {
        httpClient.newCall(request).execute().use { response ->
            when {
                response.isSuccessful -> response.body.string()
                response.code == 401 -> throw HouseholdSyncException("Watch sync: Google sign-in needs renewing", HouseholdSyncException.Reason.AUTH)
                response.code == 403 -> throw HouseholdSyncException("Watch sync: Google refused access (HTTP 403)", HouseholdSyncException.Reason.AUTH)
                else -> throw HouseholdSyncException("Watch sync failed: HTTP ${response.code}", HouseholdSyncException.Reason.HTTP)
            }
        }
    } catch (e: HouseholdSyncException) {
        throw e
    } catch (e: IOException) {
        throw HouseholdSyncException("Watch sync failed: network error (${e.javaClass.simpleName})", HouseholdSyncException.Reason.NETWORK)
    }

    private fun <T> decode(serializer: kotlinx.serialization.KSerializer<T>, body: String): T = try {
        json.decodeFromString(serializer, body)
    } catch (e: SerializationException) {
        throw HouseholdSyncException("Watch sync failed: unreadable file", HouseholdSyncException.Reason.BAD_RESPONSE)
    } catch (e: IllegalArgumentException) {
        throw HouseholdSyncException("Watch sync failed: unreadable file", HouseholdSyncException.Reason.BAD_RESPONSE)
    }

    @Serializable
    private data class FileListDto(val files: List<FileDto> = emptyList())

    @Serializable
    private data class FileDto(val id: String)

    companion object {
        private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
        private val RELATED = "multipart/related".toMediaType()

        /** Visible in the user's Drive; holds one watch list per playlist. */
        const val FOLDER_NAME = "8TV Player"
        private const val FOLDER_TYPE = "application/vnd.google-apps.folder"
        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false; coerceInputValues = true }
    }
}
