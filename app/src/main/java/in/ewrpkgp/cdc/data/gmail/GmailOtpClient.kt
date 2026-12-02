package `in`.ewrpkgp.cdc.data.gmail

import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.model.OtpCandidateMessage
import `in`.ewrpkgp.cdc.data.security.SecureStorage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.Base64
import java.util.Locale
import java.util.concurrent.TimeUnit

class GmailAuthException(message: String) : Exception(message)

class GmailOtpClient(
    private val secureStorage: SecureStorage? = null,
    private val baseUrl: String = GMAIL_API,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    suspend fun fetchGmailAddress(accessToken: String): String {
        val body = gmailGet("/profile", accessToken)
        val email = body["emailAddress"]?.jsonPrimitive?.content?.trim()?.lowercase(Locale.US).orEmpty()
        if (!EMAIL_RE.matches(email)) {
            throw GmailAuthException("Gmail did not return a valid account address.")
        }
        return email
    }

    suspend fun snapshotRecentOtpMessageIds(accessToken: String): Set<String> {
        val query = URLEncoder.encode(ERP_OTP_GMAIL_QUERY, "UTF-8")
        val listed = gmailGet("/messages?maxResults=10&includeSpamTrash=true&q=$query", accessToken)
        return parseMessageIds(listed).toSet()
    }

    suspend fun pollForErpOtp(
        accessToken: String,
        notBeforeMs: Long,
        excludeMessageIds: Set<String> = emptySet(),
        timeoutMs: Long = 55_000L,
    ): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        val hasBaseline = excludeMessageIds.isNotEmpty()
        val effectiveNotBeforeMs = if (hasBaseline) {
            notBeforeMs - CLOCK_SKEW_TOLERANCE_WITH_BASELINE_MS
        } else {
            notBeforeMs
        }

        var attempt = 0
        var lastError = "No new ERP OTP email arrived in the connected Gmail account yet. You can type it manually."

        while (System.currentTimeMillis() <= deadline) {
            try {
                val excluded = buildSet {
                    secureStorage?.loadConsumedOtpMessageIds()?.let { addAll(it) }
                    addAll(excludeMessageIds)
                }
                val match = findRecentErpOtp(accessToken, effectiveNotBeforeMs, excluded)
                if (match != null) {
                    if (match.first.isNotEmpty()) {
                        secureStorage?.markOtpMessageConsumed(match.first)
                    }
                    return match.second
                }
            } catch (err: Throwable) {
                if (err is CancellationException || err is GmailAuthException) throw err
                lastError = err.message ?: lastError
            }

            val remaining = deadline - System.currentTimeMillis()
            if (remaining <= 0) break
            val stepDelay = ADAPTIVE_POLL_DELAYS_MS[minOf(attempt, ADAPTIVE_POLL_DELAYS_MS.lastIndex)]
            attempt += 1
            delay(minOf(stepDelay, remaining))
        }
        throw IllegalStateException(lastError)
    }

    private suspend fun findRecentErpOtp(
        accessToken: String,
        notBeforeMs: Long,
        excludedIds: Set<String>,
    ): Pair<String, String>? {
        val query = URLEncoder.encode(ERP_OTP_GMAIL_QUERY, "UTF-8")
        val listed = gmailGet("/messages?maxResults=6&includeSpamTrash=true&q=$query", accessToken)
        val ids = parseMessageIds(listed).filter { it !in excludedIds }
        if (ids.isEmpty()) return null

        val candidates = mutableListOf<OtpCandidateMessage>()
        for (id in ids) {
            val metadata = gmailGet(
                "/messages/$id?format=metadata&metadataHeaders=Subject&metadataHeaders=From",
                accessToken,
            )
            val internalDateMs = metadata["internalDate"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
            if (internalDateMs < notBeforeMs) continue

            val snippet = metadata["snippet"]?.jsonPrimitive?.content?.take(1000).orEmpty()
            val metaPayload = metadata["payload"] as? JsonObject
            val (metaText, hasMetaOtp) = withContext(Dispatchers.Default) {
                val txt = textFromGmailPayload(metaPayload, snippet)
                txt to (extractErpOtp(txt) != null)
            }
            if (hasMetaOtp) {
                candidates.add(OtpCandidateMessage(id = id, internalDateMs = internalDateMs, text = metaText))
                continue
            }

            val full = gmailGet("/messages/$id?format=full", accessToken)
            val fullPayload = full["payload"] as? JsonObject
            val fullText = withContext(Dispatchers.Default) {
                textFromGmailPayload(fullPayload, snippet)
            }
            candidates.add(
                OtpCandidateMessage(
                    id = id,
                    internalDateMs = internalDateMs,
                    text = fullText,
                )
            )
        }
        return withContext(Dispatchers.Default) {
            pickErpOtpMatch(candidates, notBeforeMs, excludedIds)
        }
    }

    private suspend fun gmailGet(pathAndQuery: String, accessToken: String): JsonObject =
        withContext(Dispatchers.IO) {
            require(pathAndQuery.startsWith("/") && !pathAndQuery.contains("://")) {
                "Invalid Gmail request path"
            }
            val req = Request.Builder()
                .url("${baseUrl.trimEnd('/')}$pathAndQuery")
                .header("Authorization", "Bearer $accessToken")
                .header("Accept", "application/json")
                .header("Cache-Control", "no-store")
                .get()
                .build()

            client.newCall(req).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    throw GmailAuthException("Gmail rejected the saved sign-in. Reconnect Gmail in Edit login.")
                }
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Gmail lookup failed (${resp.code}).")
                }
                val body = resp.body?.string().orEmpty()
                json.parseToJsonElement(body).jsonObject
            }
        }

    companion object {
        private const val GMAIL_API = "https://gmail.googleapis.com/gmail/v1/users/me"
        private const val CLOCK_SKEW_TOLERANCE_WITH_BASELINE_MS = 5 * 60_000L
        private const val MAX_PART_CHARS = 80_000
        private const val MAX_TEXT_CHARS = 20_000
        private val ADAPTIVE_POLL_DELAYS_MS = longArrayOf(1200L, 1500L, 1500L, 1800L, 2000L, 2500L)

        private const val ERP_OTP_GMAIL_QUERY =
            """in:anywhere -in:trash newer_than:1d (otp OR "one-time password" OR "one time password" OR "verification code") (iitkgp OR kharagpur OR erp)"""

        private val MESSAGE_ID_RE = Regex("""^[A-Za-z0-9]{1,64}$""")
        private val EMAIL_RE = Regex("""^[^\s@]+@[^\s@]+\.[^\s@]+$""")
        private val ERP_CONTEXT_RE = Regex("""iitkgp|kharagpur|\berp\b""", RegexOption.IGNORE_CASE)
        private val OTP_AFTER_LABEL_RE =
            Regex("""(?:otp|one[\s-]*(?:time)(?:\s+password)?|verification\s+code)\D{0,64}(?<!\d)(\d{6})(?!\d)""", RegexOption.IGNORE_CASE)
        private val OTP_BEFORE_LABEL_RE =
            Regex("""(?<!\d)(\d{6})(?!\d)\D{0,64}(?:otp|one[\s-]*(?:time)(?:\s+password)?|verification\s+code)""", RegexOption.IGNORE_CASE)

        fun extractErpOtp(text: String): String? {
            val plain = toPlainText(text)
            if (plain.isEmpty() || !ERP_CONTEXT_RE.containsMatchIn(plain)) return null
            val m = OTP_AFTER_LABEL_RE.find(plain) ?: OTP_BEFORE_LABEL_RE.find(plain)
            return m?.groupValues?.getOrNull(1)
        }

        fun pickErpOtpMatch(
            candidates: List<OtpCandidateMessage>,
            notBeforeMs: Long,
            excludedIds: Set<String> = emptySet(),
        ): Pair<String, String>? {
            val fresh = candidates
                .filter { it.internalDateMs >= notBeforeMs && (it.id.isEmpty() || it.id !in excludedIds) }
                .sortedByDescending { it.internalDateMs }
            for (item in fresh) {
                val otp = extractErpOtp(item.text)
                if (otp != null) return item.id to otp
            }
            return null
        }

        fun headersContextFromPayload(payload: JsonObject?): String {
            val headers = payload?.get("headers") as? JsonArray ?: return ""
            val lines = mutableListOf<String>()
            for (el in headers) {
                val obj = el as? JsonObject ?: continue
                val name = obj["name"]?.jsonPrimitive?.content?.lowercase(Locale.US).orEmpty()
                if (name == "subject" || name == "from") {
                    val value = obj["value"]?.jsonPrimitive?.content?.trim().orEmpty()
                    if (value.isNotEmpty()) lines.add(value.take(500))
                }
            }
            return lines.joinToString("\n")
        }

        fun textFromGmailPayload(payload: JsonObject?, snippet: String = ""): String {
            val chunks = mutableListOf<String>()
            val headerCtx = headersContextFromPayload(payload)
            if (headerCtx.isNotEmpty()) chunks.add(headerCtx)
            if (snippet.isNotEmpty()) chunks.add(snippet)
            walkParts(payload, chunks, 0)
            return chunks.joinToString("\n").take(MAX_TEXT_CHARS)
        }

        private fun walkParts(part: JsonObject?, chunks: MutableList<String>, depth: Int) {
            if (part == null || depth > 6 || chunks.sumOf { it.length } >= MAX_TEXT_CHARS) return
            val filename = part["filename"]?.jsonPrimitive?.content.orEmpty()
            if (filename.isNotEmpty()) return

            val body = part["body"] as? JsonObject
            val data = body?.get("data")?.jsonPrimitive?.content.orEmpty()
            val mime = part["mimeType"]?.jsonPrimitive?.content?.lowercase(Locale.US).orEmpty()
            val isText = mime.startsWith("text/plain") || mime.startsWith("text/html") || mime.isEmpty()
            if (data.isNotEmpty() && isText && data.length <= MAX_PART_CHARS) {
                val decoded = decodeBase64Url(data)
                if (decoded.isNotEmpty()) chunks.add(decoded)
            }
            val subParts = part["parts"] as? JsonArray ?: return
            for (child: JsonElement in subParts) {
                walkParts(child as? JsonObject, chunks, depth + 1)
            }
        }

        private fun decodeBase64Url(data: String): String {
            return runCatching {
                val bytes = Base64.getUrlDecoder().decode(data)
                String(bytes, Charsets.UTF_8)
            }.getOrDefault("")
        }

        private val STYLE_TAG_RE = Regex("""<style[\s\S]*?</style>""", RegexOption.IGNORE_CASE)
        private val SCRIPT_TAG_RE = Regex("""<script[\s\S]*?</script>""", RegexOption.IGNORE_CASE)

        private fun toPlainText(raw: String): String {
            val noStyle = raw
                .replace(STYLE_TAG_RE, " ")
                .replace(SCRIPT_TAG_RE, " ")
            return ErpParsers.stripHtmlInline(noStyle)
        }

        private fun parseMessageIds(body: JsonObject): List<String> {
            val arr = body["messages"] as? JsonArray ?: return emptyList()
            return arr.mapNotNull { el ->
                val id = (el as? JsonObject)?.get("id")?.jsonPrimitive?.content
                if (id != null && MESSAGE_ID_RE.matches(id)) id else null
            }
        }
    }
}
