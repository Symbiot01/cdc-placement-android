package `in`.ewrpkgp.cdc.data.erp

import `in`.ewrpkgp.cdc.data.model.CompanyRole
import `in`.ewrpkgp.cdc.data.model.CvNumber
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentKind
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentRequest
import `in`.ewrpkgp.cdc.data.model.ErpStage
import `in`.ewrpkgp.cdc.data.model.JnfDetails
import `in`.ewrpkgp.cdc.data.model.LoginProfile
import `in`.ewrpkgp.cdc.data.model.PlacementNotice
import `in`.ewrpkgp.cdc.data.model.ResolvedErpAttachment
import `in`.ewrpkgp.cdc.data.model.SecurityAnswerDecision
import `in`.ewrpkgp.cdc.data.security.AttachmentValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.net.URLEncoder
import java.util.Base64
import java.util.LinkedHashMap
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.random.Random

data class ErpSessionState(
    val stage: ErpStage = ErpStage.UNINITIALIZED,
    val rollno: String = "",
    val requestedUrl: String = "${ErpClient.ERP_HOST}/IIT_ERP3/home.htm",
    val matchedQuestion: String = "",
    val matchedAnswer: String = "",
)

data class ErpLoginResult(
    val rollno: String,
    val companies: List<CompanyRole>,
    val notices: List<PlacementNotice>,
)

data class OtpSendResult(
    val rollno: String,
    val question: String,
    val message: String,
)

class ErpClient(
    private val cookieJar: ErpCookieJar,
    private val baseUrl: String = ERP_HOST,
    private val strictHostEnforcement: Boolean = true,
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val gridMutex = Mutex()

    @Volatile
    private var state = ErpSessionState()

    private val jnfCache = ConcurrentHashMap<String, JnfDetails>()
    private val comViewCache = ConcurrentHashMap<String, Map<String, String>>()
    private val cvPdfBase64Cache = ConcurrentHashMap<CvNumber, String>()
    private val attachmentBytesCache = object : LinkedHashMap<String, ByteArray>(32, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ByteArray>?): Boolean {
            return size > MAX_ATTACHMENT_CACHE_ENTRIES
        }
    }
    private val attachmentCacheLock = Any()

    private val hostGuardInterceptor = Interceptor { chain ->
        val req = chain.request()
        assertAllowedErpUrl(req.url.toString())
        val resp = chain.proceed(req)
        assertAllowedErpUrl(resp.request.url.toString())
        resp
    }

    private val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .addNetworkInterceptor(hostGuardInterceptor)
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    /** Logout must not follow the redirect. Following it can send the old session cookie back and undo the sign-out. */
    private val noRedirectClient: OkHttpClient = client.newBuilder()
        .followRedirects(false)
        .followSslRedirects(false)
        .build()

    fun getSessionState(): ErpSessionState = state

    private fun assertAllowedErpUrl(rawUrl: String) {
        if (!strictHostEnforcement) return
        val parsed = rawUrl.toHttpUrl()
        if (!parsed.isHttps || !parsed.host.equals("erp.iitkgp.ac.in", ignoreCase = true)) {
            throw SecurityException("Blocked outbound request outside https://erp.iitkgp.ac.in: ${parsed.host}")
        }
    }

    private fun resolveUrl(pathOrUrl: String): String {
        val target = if (pathOrUrl.startsWith("http://") || pathOrUrl.startsWith("https://")) {
            pathOrUrl
        } else {
            val cleanBase = baseUrl.trimEnd('/')
            val cleanPath = if (pathOrUrl.startsWith("/")) pathOrUrl else "/$pathOrUrl"
            "$cleanBase$cleanPath"
        }
        assertAllowedErpUrl(target)
        return target
    }

    private data class TextResponse(
        val status: Int,
        val finalUrl: String,
        val contentType: String,
        val text: String,
    )

    private suspend fun fetchText(
        pathOrUrl: String,
        form: Map<String, String>? = null,
        ajax: Boolean = false,
    ): TextResponse = withContext(Dispatchers.IO) {
        val targetUrl = resolveUrl(pathOrUrl)
        val builder = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
        if (ajax) {
            builder.header("X-Requested-With", "XMLHttpRequest")
        }
        if (form != null) {
            val formBody = FormBody.Builder(Charsets.UTF_8).apply {
                for ((k, v) in form) add(k, v)
            }.build()
            builder.post(formBody)
        } else {
            builder.get()
        }

        client.newCall(builder.build()).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            assertAllowedErpUrl(finalUrl)
            val contentType = resp.header("Content-Type") ?: "text/html"
            val bodyText = resp.body?.string() ?: ""
            TextResponse(
                status = resp.code,
                finalUrl = finalUrl,
                contentType = contentType,
                text = bodyText,
            )
        }
    }

    private suspend fun fetchBinary(pathOrUrl: String): Pair<ByteArray, String> = withContext(Dispatchers.IO) {
        val targetUrl = resolveUrl(pathOrUrl)
        val req = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "application/pdf,*/*")
            .get()
            .build()

        client.newCall(req).execute().use { resp ->
            val finalUrl = resp.request.url.toString()
            assertAllowedErpUrl(finalUrl)
            val body = resp.body ?: throw IOException("Empty binary response from ERP")
            val bytes = body.byteStream().use { input ->
                val buffer = ByteArray(16 * 1024)
                val out = java.io.ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_DOWNLOAD_BYTES) {
                        throw IllegalStateException("ERP attachment exceeded 25 MB limit.")
                    }
                    out.write(buffer, 0, read)
                }
                out.toByteArray()
            }
            bytes to finalUrl
        }
    }

    private fun resetToLoggedOut() {
        jnfCache.clear()
        comViewCache.clear()
        cvPdfBase64Cache.clear()
        synchronized(attachmentCacheLock) { attachmentBytesCache.clear() }
        state = ErpSessionState()
    }

    suspend fun tryResumeSession(expectedRollno: String = ""): ErpLoginResult? {
        val cleanExpected = expectedRollno.trim()
        fun giveUp(): ErpLoginResult? {
            resetToLoggedOut()
            return null
        }

        return try {
            val home = fetchText("/IIT_ERP3/")
            if (ErpSessionGuard.isAuthLandingUrl(home.finalUrl)) return giveUp()

            openPlacementSession()
            val tp = fetchText("/TrainingPlacementSSO/TPStudent.jsp")
            if (ErpSessionGuard.isAuthLandingUrl(tp.finalUrl)) return giveUp()

            val (isWorkspace, detectedRoll) = withContext(Dispatchers.Default) {
                val ok = ErpSessionGuard.isStudentWorkspaceHtml(tp.text)
                val roll = if (ok) {
                    ErpParsers.extractRollNumberFromErpHtml(tp.text)
                        .ifEmpty { ErpParsers.extractRollNumberFromErpHtml(home.text) }
                } else ""
                ok to roll
            }
            if (!isWorkspace) return giveUp()

            if (detectedRoll.isNotEmpty() &&
                cleanExpected.isNotEmpty() &&
                !detectedRoll.equals(cleanExpected, ignoreCase = true)
            ) {
                return giveUp()
            }

            val activeRoll = detectedRoll.ifEmpty { cleanExpected }.trim()
            if (activeRoll.isEmpty()) return giveUp()

            val grid = fetchText("/TrainingPlacementSSO/ERPMonitoring.htm?action=fetchData&jqqueryid=37")
            if (ErpSessionGuard.isAuthLandingUrl(grid.finalUrl)) return giveUp()

            val companies = withContext(Dispatchers.Default) {
                val rows = ErpParsers.parseJqgridXml(grid.text)
                rows.mapIndexed { idx, cells ->
                    val parsed = ErpParsers.parseCompanyRow(idx + 1, cells)
                    val cachedJnf = jnfCache[parsed.key]
                    if (parsed.applied && cachedJnf?.appliedCv != null) {
                        parsed.copy(appliedCv = cachedJnf.appliedCv)
                    } else parsed
                }
            }

            state = ErpSessionState(
                stage = ErpStage.AUTHENTICATED,
                rollno = activeRoll,
                requestedUrl = "${baseUrl.trimEnd('/')}/IIT_ERP3/home.htm",
            )

            val notices = runCatching { fetchNotices(100, true) }.getOrDefault(emptyList())
            ErpLoginResult(rollno = activeRoll, companies = companies, notices = notices)
        } catch (_: Throwable) {
            giveUp()
        }
    }

    private suspend fun ensureLoginLanding(): String {
        suspend fun attempt(): String {
            if (!releaseServerSession()) {
                throw ErpSessionException(
                    ErpFailureCode.SESSION_CONFLICT,
                    "This phone still holds the ERP session, so the laptop cannot sign in yet.",
                )
            }
            return fetchText("/IIT_ERP3/").finalUrl
        }

        var finalUrl = attempt()
        if (ErpSessionGuard.isAuthLandingUrl(finalUrl)) return finalUrl

        finalUrl = attempt()
        if (ErpSessionGuard.isAuthLandingUrl(finalUrl)) return finalUrl

        delay(600)
        finalUrl = attempt()
        if (ErpSessionGuard.isAuthLandingUrl(finalUrl)) return finalUrl

        throw ErpSessionException(
            ErpFailureCode.SESSION_CONFLICT,
            "ERP kept reusing an existing session instead of showing its login page. Tap Reset ERP session and retry.",
        )
    }

    suspend fun resetSession(): Boolean = releaseServerSession()

    suspend fun isSessionAlive(): Boolean {
        if (state.stage != ErpStage.AUTHENTICATED) return false
        return try {
            val randId = Random.nextLong(100_000_000_000_000L, 999_999_999_999_999L)
            val res = fetchText("/IIT_ERP3/holdSession.htm?rand_id=$randId")
            if (ErpSessionGuard.isAuthLandingUrl(res.finalUrl)) {
                resetToLoggedOut()
                false
            } else true
        } catch (_: Throwable) {
            false
        }
    }

    suspend fun keepalive() {
        if (state.stage != ErpStage.AUTHENTICATED) return
        val randId = Random.nextLong(100_000_000_000_000L, 999_999_999_999_999L)
        val res = fetchText("/IIT_ERP3/holdSession.htm?rand_id=$randId")
        if (ErpSessionGuard.isAuthLandingUrl(res.finalUrl)) {
            resetToLoggedOut()
            throw ErpSessionException(
                ErpFailureCode.AUTH_LANDING,
                "Your ERP session expired. Sign in again to keep working.",
            )
        }
    }

    suspend fun fetchAllSecurityQuestions(rollno: String): List<String> {
        val roll = rollno.trim()
        if (!ROLL_FORMAT_RE.matches(roll)) {
            throw IllegalArgumentException("Invalid roll number")
        }

        try {
            ensureLoginLanding()
        } catch (err: Throwable) {
            if (err is ErpSessionException) throw err
            throw ErpSessionException(ErpFailureCode.SESSION_CONFLICT, err.message ?: "Session conflict")
        }

        val questions = mutableListOf<String>()
        val seen = mutableSetOf<String>()

        for (i in 0 until ErpParsers.MAX_SECURITY_QUESTION_FETCH_TRIES) {
            if (questions.size >= ErpParsers.REQUIRED_SECURITY_QUESTIONS) break
            val res = fetchText(
                "/SSOAdministration/getSecurityQues.htm",
                form = mapOf("user_id" to roll),
                ajax = true,
            )
            if (ErpSessionGuard.isAuthLandingUrl(res.finalUrl)) {
                throw ErpSessionException(
                    ErpFailureCode.SESSION_CONFLICT,
                    "ERP dropped the login page while reading security questions. Reset ERP session and retry.",
                )
            }
            val question = withContext(Dispatchers.Default) {
                ErpParsers.normalizeQuestion(ErpParsers.stripHtmlInline(res.text))
            }
            if (question.isEmpty() || question.equals("FALSE", ignoreCase = true)) {
                throw IllegalStateException(
                    if (questions.isEmpty()) "Invalid roll number"
                    else "ERP stopped returning security questions after ${questions.size}"
                )
            }
            if (seen.add(question)) {
                questions.add(question)
            }
        }

        if (questions.size < ErpParsers.REQUIRED_SECURITY_QUESTIONS) {
            throw IllegalStateException(
                "Could not fetch ${ErpParsers.REQUIRED_SECURITY_QUESTIONS} unique security questions (got ${questions.size})"
            )
        }
        return questions.take(ErpParsers.REQUIRED_SECURITY_QUESTIONS)
    }

    suspend fun sendOtp(profile: LoginProfile): OtpSendResult {
        val roll = profile.rollno.trim()
        val password = profile.password
        require(roll.isNotEmpty() && password.isNotEmpty()) { "Roll number and password are required" }
        val usable = profile.slots.any {
            it.use && ErpParsers.normalizeQuestion(it.question).isNotEmpty() && it.answer.trim().isNotEmpty()
        }
        require(usable) { "At least one usable security answer is required" }

        return try {
            sendOtpOnce(profile)
        } catch (err: Throwable) {
            val code = if (err is ErpSessionException) err.code else ErpSessionGuard.classifyErpMessage(err.message.orEmpty())
            if (code != ErpFailureCode.SESSION_CONFLICT &&
                code != ErpFailureCode.SESSION_STALE &&
                code != ErpFailureCode.AUTH_LANDING
            ) {
                throw err
            }
            resetSession()
            sendOtpOnce(profile)
        }
    }

    private suspend fun sendOtpOnce(profile: LoginProfile): OtpSendResult {
        val roll = profile.rollno.trim()
        val password = profile.password
        val finalUrl = ensureLoginLanding()
        var reqUrl = "${baseUrl.trimEnd('/')}/IIT_ERP3/home.htm"
        runCatching {
            val parsed = finalUrl.toHttpUrl()
            parsed.queryParameter("requestedUrl")?.takeIf { it.isNotBlank() }?.let { reqUrl = it }
        }
        state = state.copy(requestedUrl = reqUrl)

        var lastQuestion = ""
        var matchedQuestion = ""
        var matchedAnswer = ""

        for (i in 0 until ErpParsers.MAX_SECURITY_QUESTION_RETRIES) {
            val qRes = fetchText(
                "/SSOAdministration/getSecurityQues.htm",
                form = mapOf("user_id" to roll),
                ajax = true,
            )
            val question = withContext(Dispatchers.Default) {
                ErpParsers.normalizeQuestion(ErpParsers.stripHtmlInline(qRes.text))
            }
            if (question.isEmpty() || question.equals("FALSE", ignoreCase = true)) {
                throw IllegalStateException("ERP did not return a security question for roll $roll")
            }
            lastQuestion = question
            when (val decision = ErpParsers.decideSecurityAnswer(question, profile.slots)) {
                is SecurityAnswerDecision.Fill -> {
                    matchedQuestion = question
                    matchedAnswer = decision.answer
                    break
                }
                SecurityAnswerDecision.Missing ->
                    throw IllegalStateException("This security question has no saved answer. Update it in Edit login.")
                SecurityAnswerDecision.NoneUsable ->
                    throw IllegalStateException("No usable security answers saved. Update them in Edit login.")
                SecurityAnswerDecision.Retry,
                SecurityAnswerDecision.Unknown -> continue
            }
        }

        if (matchedAnswer.isEmpty()) {
            throw IllegalStateException("Could not get a security question marked as correct (last: $lastQuestion)")
        }

        val otpRes = fetchText(
            "/SSOAdministration/getEmilOTP.htm",
            form = mapOf(
                "user_id" to roll,
                "password" to password,
                "answer" to matchedAnswer,
                "typeee" to "SI",
                "sessionToken" to "",
                "requestedUrl" to state.requestedUrl,
                "email_otp" to "",
            ),
            ajax = true,
        )

        if (ErpSessionGuard.isAuthLandingUrl(otpRes.finalUrl)) {
            throw ErpSessionException(
                ErpFailureCode.SESSION_CONFLICT,
                "ERP closed the login page before sending the OTP.",
            )
        }

        val msg = try {
            json.parseToJsonElement(otpRes.text).jsonObject["msg"]?.jsonPrimitive?.content.orEmpty().trim()
        } catch (_: Throwable) {
            throw ErpSessionException(
                ErpFailureCode.SESSION_CONFLICT,
                "ERP returned an unexpected page instead of an OTP confirmation.",
            )
        }

        val low = msg.lowercase(Locale.US)
        if ("unable" in low || "incorrect" in low || "invalid" in low || "error" in low) {
            throw ErpSessionException(
                ErpFailureCode.ERP_REJECTED,
                msg.ifEmpty { "ERP rejected password/security answer when requesting OTP" },
            )
        }

        state = state.copy(
            stage = ErpStage.OTP_SENT,
            rollno = roll,
            matchedQuestion = matchedQuestion,
            matchedAnswer = matchedAnswer,
        )

        return OtpSendResult(rollno = roll, question = matchedQuestion, message = msg)
    }

    suspend fun verifyOtpAndOpenCdc(profile: LoginProfile, otp: String): ErpLoginResult {
        val cleanOtp = otp.trim()
        require(cleanOtp.isNotEmpty()) { "OTP cannot be empty" }
        if (state.stage != ErpStage.OTP_SENT || state.matchedAnswer.isEmpty()) {
            throw ErpSessionException(
                ErpFailureCode.OTP_REQUIRED,
                "This login attempt is no longer active. Tap Sign in to start a fresh login.",
            )
        }

        val authRes = fetchText(
            "/SSOAdministration/auth.htm",
            form = mapOf(
                "user_id" to profile.rollno.trim(),
                "password" to profile.password,
                "answer" to state.matchedAnswer,
                "typeee" to "SI",
                "sessionToken" to "",
                "requestedUrl" to state.requestedUrl,
                "email_otp" to cleanOtp,
            ),
        )

        if (ErpSessionGuard.isAuthLandingUrl(authRes.finalUrl)) {
            throw ErpSessionException(
                ErpFailureCode.OTP_INVALID,
                "ERP did not accept that code. Check the newest 6-digit OTP, or send a fresh one.",
            )
        }

        openPlacementSession()
        state = state.copy(stage = ErpStage.AUTHENTICATED, rollno = profile.rollno.trim())

        val companies = fetchCompanies()
        val notices = try {
            fetchNotices(100, true)
        } catch (err: Throwable) {
            if (err is ErpSessionException && err.code == ErpFailureCode.AUTH_LANDING) throw err
            try {
                fetchNotices(100, true)
            } catch (retryErr: Throwable) {
                if (retryErr is ErpSessionException && retryErr.code == ErpFailureCode.AUTH_LANDING) throw retryErr
                emptyList()
            }
        }
        return ErpLoginResult(rollno = state.rollno, companies = companies, notices = notices)
    }

    suspend fun openPlacementSession() {
        val menuRes = fetchText(
            "/IIT_ERP3/showmenu.htm",
            form = mapOf(
                "module_id" to "26",
                "menu_id" to "11",
                "link" to "${baseUrl.trimEnd('/')}/TrainingPlacementSSO/TPStudent.jsp",
                "module_name" to "CDC",
                "parent_display_name" to "Student",
                "display_name" to "Application of Placement/Internship",
            ),
        )
        if (ErpSessionGuard.isAuthLandingUrl(menuRes.finalUrl)) {
            throw ErpSessionException(
                ErpFailureCode.AUTH_LANDING,
                "Your ERP session ended before CDC could open. Sign in again to continue.",
            )
        }
        val ssoToken = withContext(Dispatchers.Default) {
            ErpParsers.extractHiddenInput(menuRes.text, "ssoToken")
        }
        if (ssoToken.isEmpty()) {
            throw ErpSessionException(
                ErpFailureCode.SESSION_CONFLICT,
                "ERP did not open CDC Placement. Reset ERP session and sign in again.",
            )
        }
        val tpRes = fetchText(
            "/TrainingPlacementSSO/TPStudent.jsp",
            form = mapOf(
                "ssoToken" to ssoToken,
                "module_id" to "26",
                "menu_id" to "11",
            ),
        )
        if (ErpSessionGuard.isAuthLandingUrl(tpRes.finalUrl)) {
            throw ErpSessionException(
                ErpFailureCode.AUTH_LANDING,
                "Your ERP session ended while opening CDC. Sign in again to continue.",
            )
        }
    }

    suspend fun fetchCompanies(): List<CompanyRole> = gridMutex.withLock {
        val primed = fetchText("/TrainingPlacementSSO/TPStudent.jsp")
        if (ErpSessionGuard.isAuthLandingUrl(primed.finalUrl)) {
            throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended. Sign in again to reload roles.")
        }
        val grid = fetchText("/TrainingPlacementSSO/ERPMonitoring.htm?action=fetchData&jqqueryid=37")
        if (ErpSessionGuard.isAuthLandingUrl(grid.finalUrl)) {
            throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended while loading roles.")
        }

        val rows = try {
            withContext(Dispatchers.Default) { ErpParsers.parseJqgridXml(grid.text) }
        } catch (_: Throwable) {
            openPlacementSession()
            val retryPrimed = fetchText("/TrainingPlacementSSO/TPStudent.jsp")
            if (ErpSessionGuard.isAuthLandingUrl(retryPrimed.finalUrl)) {
                throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended. Sign in again to reload roles.")
            }
            val retryGrid = fetchText("/TrainingPlacementSSO/ERPMonitoring.htm?action=fetchData&jqqueryid=37")
            if (ErpSessionGuard.isAuthLandingUrl(retryGrid.finalUrl)) {
                throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended while loading roles.")
            }
            withContext(Dispatchers.Default) { ErpParsers.parseJqgridXml(retryGrid.text) }
        }

        withContext(Dispatchers.Default) {
            rows.mapIndexed { idx, cells ->
                val parsed = ErpParsers.parseCompanyRow(idx + 1, cells)
                val cachedJnf = jnfCache[parsed.key]
                if (parsed.applied && cachedJnf?.appliedCv != null) {
                    parsed.copy(appliedCv = cachedJnf.appliedCv)
                } else parsed
            }
        }
    }

    suspend fun fetchNotices(rows: Int = 100, placementOnly: Boolean = true): List<PlacementNotice> = gridMutex.withLock {
        val clamped = rows.coerceIn(1, 150)
        val primed = fetchText("/TrainingPlacementSSO/Notice.jsp")
        if (ErpSessionGuard.isAuthLandingUrl(primed.finalUrl)) {
            throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended. Sign in again to reload notices.")
        }
        val epochMs = System.currentTimeMillis()
        val res = fetchText(
            "/TrainingPlacementSSO/ERPMonitoring.htm?action=fetchData&jqqueryid=54&_search=false&nd=$epochMs&rows=$clamped&page=1&sidx=&sord=asc&totalrows=$clamped"
        )
        if (ErpSessionGuard.isAuthLandingUrl(res.finalUrl)) {
            throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended while loading notices.")
        }
        withContext(Dispatchers.Default) {
            val parsed = ErpParsers.parseJqgridXml(res.text).mapIndexed { idx, cells ->
                ErpParsers.parseNoticeRow(idx + 1, cells)
            }
            if (placementOnly) parsed.filter { it.type.equals("PLACEMENT", ignoreCase = true) } else parsed
        }
    }

    suspend fun fetchCompanyProfile(comId: String, yop: String = ErpParsers.DEFAULT_YOP): Map<String, String> {
        val cleanComId = sanitizeNumericId(comId, "company")
        val cleanYear = sanitizeYear(yop)
        val cacheKey = "${cleanYear}_$cleanComId"
        comViewCache[cacheKey]?.let { return it }

        val query = encodeQuery(mapOf("yop" to cleanYear, "com_id" to cleanComId, "user_type" to "SU"))
        val res = fetchText("/TrainingPlacementSSO/TPComView.jsp?$query")
        if (ErpSessionGuard.isAuthLandingUrl(res.finalUrl)) {
            throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended. Sign in again to view company details.")
        }
        val parsed = withContext(Dispatchers.Default) { ErpParsers.parseComViewHtml(res.text) }
        comViewCache[cacheKey] = parsed
        return parsed
    }

    suspend fun fetchJnf(
        comId: String,
        jnfId: String,
        yop: String = ErpParsers.DEFAULT_YOP,
        forceRefresh: Boolean = false,
        includeExtended: Boolean = false,
    ): JnfDetails = coroutineScope {
        val cleanComId = sanitizeNumericId(comId, "company")
        val cleanJnfId = sanitizeNumericId(jnfId, "JNF")
        val cleanYear = sanitizeYear(yop)
        val key = "${cleanComId}_$cleanJnfId"
        val existing = jnfCache[key]
        if (!forceRefresh && existing != null && (!includeExtended || existing.compensationDetails != null)) {
            return@coroutineScope existing
        }

        val query = encodeQuery(
            mapOf(
                "jnf_id" to cleanJnfId,
                "com_id" to cleanComId,
                "yop" to cleanYear,
                "user_type" to "SU",
                "rollno" to state.rollno,
            )
        )
        val res = fetchText("/TrainingPlacementSSO/TPJNFView.jsp?$query")
        if (ErpSessionGuard.isAuthLandingUrl(res.finalUrl)) {
            throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended. Sign in again to view this job description.")
        }

        var details = withContext(Dispatchers.Default) {
            ErpParsers.parseJnfHtml(res.text, cleanComId, cleanJnfId)
        }

        if (includeExtended) {
            val moreRef = details.moreDetailsParams
            val moreYear = sanitizeYear(moreRef?.year ?: cleanYear)
            val moreRoll = moreRef?.rollno?.takeIf { ROLL_FORMAT_RE.matches(it) } ?: state.rollno
            val moreComId = moreRef?.comId?.let { sanitizeNumericId(it, "company") } ?: cleanComId
            val moreJnfId = moreRef?.jnfId?.let { sanitizeNumericId(it, "JNF") } ?: cleanJnfId

            val moreQuery = encodeQuery(
                mapOf(
                    "mode" to "jnfMoreDet",
                    "rollno" to moreRoll,
                    "year" to moreYear,
                    "com_id" to moreComId,
                    "jnf_id" to moreJnfId,
                )
            )
            val isForbiddenJnf = FORBIDDEN_JNF_RE.containsMatchIn(res.text)

            val moreDeferred = async {
                if (isForbiddenJnf && moreRef == null) ""
                else runCatching { fetchText("/TrainingPlacementSSO/JnfMoreDet.jsp?$moreQuery").text }.getOrDefault("")
            }
            val companyDeferred = async {
                runCatching { fetchCompanyProfile(cleanComId, cleanYear) }.getOrDefault(emptyMap())
            }

            val moreHtml = moreDeferred.await()
            val companyDetails = companyDeferred.await()

            details = withContext(Dispatchers.Default) {
                val moreParsed = ErpParsers.parseJnfMoreDetHtml(moreHtml)
                val mergedFields = details.fields.toMutableMap()
                for ((k, v) in moreParsed.jobProfile) {
                    if (!mergedFields.containsKey(k)) mergedFields[k] = v
                }
                val mergedJd = if (moreParsed.jobDescription.isNotEmpty() &&
                    (details.jdText.isEmpty() ||
                        AS_MENTIONED_IN_RE.containsMatchIn(details.jdText) ||
                        moreParsed.jobDescription.length > details.jdText.length)
                ) {
                    moreParsed.jobDescription.take(6000)
                } else details.jdText

                details.copy(
                    fields = mergedFields,
                    compensationDetails = moreParsed.compensationDetails,
                    eligibilityDetails = moreParsed.eligibilityDetails,
                    selectionDetails = moreParsed.selectionDetails,
                    companyDetails = companyDetails,
                    jdText = mergedJd,
                )
            }
        }

        jnfCache[key] = details
        details
    }

    suspend fun applyRole(
        comId: String,
        jnfId: String,
        cv: CvNumber,
        yop: String = ErpParsers.DEFAULT_YOP,
    ): Pair<Boolean, CvNumber?> {
        require(cv in 1..3) { "Invalid CV number" }
        val cleanComId = sanitizeNumericId(comId, "company")
        val cleanJnfId = sanitizeNumericId(jnfId, "JNF")
        val query = encodeQuery(
            mapOf(
                "mode" to "ApplyCV$cv",
                "rollno" to state.rollno,
                "year" to sanitizeYear(yop),
                "com_id" to cleanComId,
                "jnf_id" to cleanJnfId,
            )
        )
        val res = fetchText("/TrainingPlacementSSO/TPJNFViewAction.jsp?$query")
        if (ErpSessionGuard.isAuthLandingUrl(res.finalUrl)) {
            throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended before the application was submitted.")
        }
        val details = fetchJnf(cleanComId, cleanJnfId, yop, forceRefresh = true)
        val verified = details.isApplied
        val appliedCv = details.appliedCv ?: if (verified) cv else null
        return verified to appliedCv
    }

    suspend fun cancelRole(
        comId: String,
        jnfId: String,
        yop: String = ErpParsers.DEFAULT_YOP,
    ): Boolean {
        val cleanComId = sanitizeNumericId(comId, "company")
        val cleanJnfId = sanitizeNumericId(jnfId, "JNF")
        val query = encodeQuery(
            mapOf(
                "mode" to "cancel",
                "year" to sanitizeYear(yop),
                "rollno" to state.rollno,
                "com_id" to cleanComId,
                "jnf_id" to cleanJnfId,
            )
        )
        val res = fetchText("/TrainingPlacementSSO/TPStudenApply.jsp?$query")
        if (ErpSessionGuard.isAuthLandingUrl(res.finalUrl)) {
            throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended before the change was saved.")
        }
        val details = fetchJnf(cleanComId, cleanJnfId, yop, forceRefresh = true)
        return !details.isApplied
    }

    suspend fun fetchCvPdfBase64(cvNo: CvNumber): String {
        require(cvNo in 1..3) { "Invalid CV number" }
        cvPdfBase64Cache[cvNo]?.let { return it }

        val (bytes, finalUrl) = fetchBinary("/TrainingPlacementSSO/cvGenerate.jsp?resume_no=$cvNo")
        if (ErpSessionGuard.isAuthLandingUrl(finalUrl)) {
            throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended. Sign in again to download your CV.")
        }
        val b64 = withContext(Dispatchers.Default) {
            AttachmentValidator.inspectBytes(bytes, "CV$cvNo")
            Base64.getEncoder().encodeToString(bytes)
        }
        cvPdfBase64Cache[cvNo] = b64
        return b64
    }

    suspend fun fetchAllThreeCvPdfsBase64(): Triple<String, String, String> = coroutineScope {
        val c1 = async { fetchCvPdfBase64(1) }
        val c2 = async { fetchCvPdfBase64(2) }
        val c3 = async { fetchCvPdfBase64(3) }
        Triple(c1.await(), c2.await(), c3.await())
    }

    suspend fun fetchAttachment(req: ErpAttachmentRequest): ResolvedErpAttachment {
        if (req.kind == ErpAttachmentKind.CV) {
            val cvNo = req.cv ?: throw IllegalArgumentException("Invalid CV number.")
            require(cvNo in 1..3) { "Invalid CV number." }
            val b64 = fetchCvPdfBase64(cvNo)
            return withContext(Dispatchers.Default) {
                val bytes = Base64.getDecoder().decode(b64)
                AttachmentValidator.inspectBytes(bytes, req.filenameStem.ifEmpty { "CV$cvNo" })
            }
        }

        val params: Map<String, String>
        val cacheKey: String

        when (req.kind) {
            ErpAttachmentKind.NOTICE -> {
                val cleanId = sanitizeNumericId(req.id, "notice")
                val cleanYear = sanitizeYear(req.year)
                params = mapOf("type" to "NOTICE", "year" to cleanYear, "id" to cleanId)
                cacheKey = "NOTICE_${cleanYear}_$cleanId"
            }
            ErpAttachmentKind.JNF -> {
                val cleanComId = sanitizeNumericId(req.comId, "company")
                val cleanJnfId = sanitizeNumericId(req.jnfId, "JNF")
                val cleanYear = sanitizeYear(req.year)
                params = mapOf("type" to "JNF", "year" to cleanYear, "jnf_id" to cleanJnfId, "com_id" to cleanComId)
                cacheKey = "JNF_${cleanYear}_${cleanComId}_$cleanJnfId"
            }
            ErpAttachmentKind.COM -> {
                val cleanComId = sanitizeNumericId(req.comId, "company")
                val cleanYear = sanitizeYear(req.year)
                params = mapOf("type" to "COM", "year" to cleanYear, "com_id" to cleanComId)
                cacheKey = "COM_${cleanYear}_$cleanComId"
            }
            ErpAttachmentKind.PPT -> {
                val cleanComId = sanitizeNumericId(req.comId, "company")
                val cleanYear = sanitizeYear(req.year)
                params = mapOf("type" to "PPT", "year" to cleanYear, "com_id" to cleanComId)
                cacheKey = "PPT_${cleanYear}_$cleanComId"
            }
            ErpAttachmentKind.GUID -> {
                params = mapOf("type" to "GUID")
                cacheKey = "GUID_DEFAULT"
            }
            ErpAttachmentKind.CV -> error("unreachable")
        }

        val cachedBytes = synchronized(attachmentCacheLock) { attachmentBytesCache[cacheKey] }
        if (cachedBytes != null) {
            return withContext(Dispatchers.Default) {
                AttachmentValidator.inspectBytes(cachedBytes, req.filenameStem)
            }
        }

        val (bytes, finalUrl) = fetchBinary("/TrainingPlacementSSO/AdmFilePDF.htm?${encodeQuery(params)}")
        if (ErpSessionGuard.isAuthLandingUrl(finalUrl)) {
            throw ErpSessionException(ErpFailureCode.AUTH_LANDING, "Your ERP session ended. Sign in again to open attachments.")
        }
        val verified = withContext(Dispatchers.Default) {
            AttachmentValidator.inspectBytes(bytes, req.filenameStem)
        }
        synchronized(attachmentCacheLock) { attachmentBytesCache[cacheKey] = bytes }
        return verified
    }

    suspend fun logout(): Boolean = releaseServerSession()

    /**
     * Ends the ERP server session and only then deletes local cookies.
     * A 200 that is still the ERP home page is not a logout: clearing cookies
     * in that case leaves the server session up and locks the laptop out.
     */
    suspend fun releaseServerSession(): Boolean {
        val holdsSession = state.stage == ErpStage.AUTHENTICATED ||
            withContext(Dispatchers.IO) { cookieJar.hasAnyCookie() }
        if (!holdsSession) return true

        val primary = runCatching { fetchLogout("/IIT_ERP3/logout.htm") }.getOrNull()
            ?: return false
        if (!logoutReachedLogin(primary)) return false
        withContext(Dispatchers.IO) { cookieJar.clearAll() }
        resetToLoggedOut()
        return true
    }

    private fun logoutReachedLogin(response: TextResponse): Boolean {
        if (response.status !in 200..399) return false
        return ErpSessionGuard.isAuthLandingUrl(response.finalUrl)
    }

    private suspend fun fetchLogout(pathOrUrl: String): TextResponse = withContext(Dispatchers.IO) {
        val targetUrl = resolveUrl(pathOrUrl)
        val req = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", USER_AGENT)
            .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
            .get()
            .build()
        noRedirectClient.newCall(req).execute().use { resp ->
            assertAllowedErpUrl(resp.request.url.toString())
            val location = resp.header("Location").orEmpty()
            if (location.isNotBlank()) {
                val absolute = resp.request.url.resolve(location)?.toString() ?: location
                assertAllowedErpUrl(absolute)
            }
            TextResponse(
                status = resp.code,
                finalUrl = if (location.isNotBlank()) {
                    resp.request.url.resolve(location)?.toString() ?: location
                } else {
                    resp.request.url.toString()
                },
                contentType = resp.header("Content-Type") ?: "text/html",
                text = resp.body?.string().orEmpty(),
            )
        }
    }

    private fun sanitizeNumericId(value: String?, label: String): String {
        val clean = value.orEmpty().trim()
        require(NUMERIC_ID_RE.matches(clean)) { "Invalid ERP $label identifier." }
        return clean
    }

    private fun sanitizeYear(value: String?): String {
        val clean = value.orEmpty().trim()
        return if (YEAR_RE.matches(clean)) clean else ErpParsers.DEFAULT_YOP
    }

    private fun encodeQuery(params: Map<String, String>): String =
        params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8")}=${URLEncoder.encode(v, "UTF-8")}"
        }

    companion object {
        const val ERP_HOST = "https://erp.iitkgp.ac.in"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        private const val MAX_ATTACHMENT_CACHE_ENTRIES = 25
        private const val MAX_DOWNLOAD_BYTES = 25 * 1024 * 1024

        private val ROLL_FORMAT_RE = Regex("""^[A-Za-z0-9]{5,20}$""")
        private val NUMERIC_ID_RE = Regex("""^\d{1,12}$""")
        private val YEAR_RE = Regex("""^\d{4}-\d{4}$""")
        private val FORBIDDEN_JNF_RE = Regex("""Sorry,\s*You\s+are\s+not\s+supposed\s+to\s+open\s+this""", RegexOption.IGNORE_CASE)
        private val AS_MENTIONED_IN_RE = Regex("""as\s+mentioned\s+in""", RegexOption.IGNORE_CASE)
    }
}
