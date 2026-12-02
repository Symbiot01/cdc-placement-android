package `in`.ewrpkgp.cdc.data.matcher

import `in`.ewrpkgp.cdc.BuildConfig
import `in`.ewrpkgp.cdc.data.model.CompanyRole
import `in`.ewrpkgp.cdc.data.model.CvPdfsPayload
import `in`.ewrpkgp.cdc.data.model.CvSetStatusResponse
import `in`.ewrpkgp.cdc.data.model.MatchCvsRequest
import `in`.ewrpkgp.cdc.data.model.MatchCvsResponse
import `in`.ewrpkgp.cdc.data.model.NoticeSnapshotInput
import `in`.ewrpkgp.cdc.data.model.PlacementNotice
import `in`.ewrpkgp.cdc.data.model.RoleMatchInput
import `in`.ewrpkgp.cdc.data.model.SyncCdcSnapshotRequest
import `in`.ewrpkgp.cdc.data.model.SyncCdcSnapshotResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

class MatcherApiClient(
    private val baseUrl: String = BuildConfig.BACKEND_BASE_URL.trimEnd('/'),
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(35, TimeUnit.SECONDS)
        .build()

    init {
        val parsed = baseUrl.toHttpUrl()
        val isLocal = parsed.host == "127.0.0.1" || parsed.host == "10.0.2.2" || parsed.host == "localhost"
        require(parsed.isHttps || (BuildConfig.DEBUG && isLocal)) {
            "Backend URL must use HTTPS in production."
        }
    }

    suspend fun computeCvSetSha256(cv1B64: String, cv2B64: String, cv3B64: String): String =
        withContext(Dispatchers.Default) {
            val combined = "CV1:$cv1B64|CV2:$cv2B64|CV3:$cv3B64"
            val digest = MessageDigest.getInstance("SHA-256").digest(combined.toByteArray(Charsets.UTF_8))
            digest.joinToString("") { "%02x".format(it) }
        }

    suspend fun fetchCvSetStatus(cvsetHash: String, sessionToken: String? = null): CvSetStatusResponse {
        val encoded = URLEncoder.encode(cvsetHash, "UTF-8")
        return get("/api/v1/cvset-status/$encoded", sessionToken)
    }

    suspend fun syncConsentedCdcSnapshot(
        cvsetHash: String,
        sessionToken: String?,
        cvPdfs: CvPdfsPayload?,
        roles: List<CompanyRole>,
        jds: Map<String, String>,
        notices: List<PlacementNotice>,
        precomputeMatches: Boolean = true,
    ): SyncCdcSnapshotResponse = withContext(Dispatchers.IO) {
        val reqBody = SyncCdcSnapshotRequest(
            cvsetHash = cvsetHash,
            cvPdfs = cvPdfs,
            precomputeMatches = precomputeMatches,
            roles = roles.map { r ->
                RoleMatchInput(
                    comId = r.comId,
                    jnfId = r.jnfId,
                    yop = r.yop,
                    company = r.company,
                    role = r.role,
                    ctc = r.ctc,
                    deadline = r.deadline,
                    jdText = jds[r.key].orEmpty(),
                    isOpen = r.isOpen,
                )
            },
            notices = notices.map { n ->
                NoticeSnapshotInput(
                    id = n.id,
                    category = n.category,
                    company = n.company,
                    notice = n.notice,
                    `when` = n.whenText,
                )
            },
        )
        postSync("/api/v1/sync-cdc-snapshot", json.encodeToString(reqBody), sessionToken)
    }

    suspend fun requestServerCvMatches(
        cvsetHash: String,
        sessionToken: String?,
        cvPdfs: CvPdfsPayload?,
        roles: List<RoleMatchInput>,
    ): MatchCvsResponse = withContext(Dispatchers.IO) {
        val reqBody = MatchCvsRequest(
            cvsetHash = cvsetHash,
            cvPdfs = cvPdfs,
            roles = roles,
        )
        postSync("/api/v1/match-cvs", json.encodeToString(reqBody), sessionToken)
    }

    private suspend inline fun <reified T> get(path: String, sessionToken: String?): T =
        withContext(Dispatchers.IO) {
            val builder = Request.Builder()
                .url("$baseUrl$path")
                .get()
            if (!sessionToken.isNullOrBlank()) {
                builder.header("X-CDC-Session-Token", sessionToken)
            }
            client.newCall(builder.build()).execute().use { resp ->
                parseResponse(resp.code, resp.header("Content-Type"), resp.body?.string().orEmpty())
            }
        }

    private inline fun <reified T> postSync(path: String, rawJson: String, sessionToken: String?): T {
        val builder = Request.Builder()
            .url("$baseUrl$path")
            .post(rawJson.toRequestBody(JSON_MEDIA_TYPE))
        if (!sessionToken.isNullOrBlank()) {
            builder.header("X-CDC-Session-Token", sessionToken)
        }
        client.newCall(builder.build()).execute().use { resp ->
            return parseResponse(resp.code, resp.header("Content-Type"), resp.body?.string().orEmpty())
        }
    }

    private inline fun <reified T> parseResponse(code: Int, contentType: String?, body: String): T {
        val isJson = contentType?.contains("application/json", ignoreCase = true) == true
        if (code !in 200..299) {
            val detail = if (isJson) {
                runCatching {
                    json.parseToJsonElement(body).jsonObject["detail"]?.jsonPrimitive?.content
                }.getOrNull()
            } else null
            throw IllegalStateException(detail ?: "Backend unavailable (HTTP $code)")
        }
        return json.decodeFromString(body)
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
