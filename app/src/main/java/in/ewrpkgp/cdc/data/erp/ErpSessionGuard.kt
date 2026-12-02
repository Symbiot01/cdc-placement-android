package `in`.ewrpkgp.cdc.data.erp

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale

enum class ErpFailureCode {
    AUTH_LANDING,
    SESSION_CONFLICT,
    SESSION_STALE,
    SESSION_RESET,
    OTP_REQUIRED,
    OTP_INVALID,
    OTP_EXPIRED,
    ERP_REJECTED,
    UNKNOWN,
}

enum class RecoveryAction {
    RESEND_OTP,
    SIGN_IN,
    CLEAN_LOGIN,
    NONE,
}

data class ErpFailureInfo(
    val code: ErpFailureCode,
    val title: String,
    val detail: String,
    val action: RecoveryAction,
    val canAutoRecover: Boolean,
    val rawMessage: String = "",
)

class ErpSessionException(
    val code: ErpFailureCode,
    override val message: String,
) : Exception(message)

object ErpSessionGuard {

    private val AUTH_LANDING_PATHS = listOf("login.htm", "auth.htm")

    private val WORKSPACE_MARKERS = listOf(
        "TPStudentResume",
        "TPComView",
        "TPJNFView",
        "TPStudent",
        "TPComDescription",
        "TPJNFDescription",
        "NoticeView",
        "jqGrid",
    )

    private val ROLLNO_IN_HTML_RE =
        Regex("""(?:rollno|roll_no|user_id)\s*[=:]\s*['"]?([0-9]{2}[A-Za-z]{2}[A-Za-z0-9]{4,8})\b""", RegexOption.IGNORE_CASE)

    private val LOGIN_SHELL_MARKERS = listOf(
        "name=\"password\"",
        "name='password'",
        "id=\"password\"",
        "getSecurityQues.htm",
        "name=\"email_otp\"",
        "id=\"email_otp\"",
        "id=\"loginform\"",
        "SSOAdministration/login.htm",
    )

    private val CONFLICT_PATTERNS = listOf(
        Regex("""already\s+logged\s*-?\s*in""", RegexOption.IGNORE_CASE),
        Regex("""already\s+(?:have\s+an?\s+)?active\s+session""", RegexOption.IGNORE_CASE),
        Regex("""another\s+(?:device|browser|machine|session|location)""", RegexOption.IGNORE_CASE),
        Regex("""session\s+(?:is\s+)?(?:already\s+)?active""", RegexOption.IGNORE_CASE),
        Regex("""already\s+authenticated""", RegexOption.IGNORE_CASE),
        Regex("""please\s+logout""", RegexOption.IGNORE_CASE),
        Regex("""multiple\s+(?:login|session)""", RegexOption.IGNORE_CASE),
    )

    private val STALE_PATTERNS = listOf(
        Regex("""session\s+(?:has\s+)?(?:been\s+)?(?:expired|timed\s*out|invalid|not\s+found)""", RegexOption.IGNORE_CASE),
        Regex("""invalid\s+session""", RegexOption.IGNORE_CASE),
        Regex("""not\s+logged\s*-?\s*in""", RegexOption.IGNORE_CASE),
        Regex("""please\s+(?:login|log\s*in)\s+again""", RegexOption.IGNORE_CASE),
        Regex("""kindly\s+(?:login|log\s*in)""", RegexOption.IGNORE_CASE),
        Regex("""unauthori[sz]ed""", RegexOption.IGNORE_CASE),
    )

    private val OTP_EXPIRED_PATTERNS = listOf(
        Regex("""otp\s+(?:has\s+)?(?:been\s+)?expired""", RegexOption.IGNORE_CASE),
        Regex("""(?:otp|code)s?\s+(?:is\s+)?(?:no\s+longer|not)\s+valid""", RegexOption.IGNORE_CASE),
        Regex("""validity\s+(?:of\s+)?(?:the\s+)?otp""", RegexOption.IGNORE_CASE),
        Regex("""otp\s+timed?\s*out""", RegexOption.IGNORE_CASE),
    )

    private val OTP_INVALID_PATTERNS = listOf(
        Regex("""(?:invalid|incorrect|wrong|mismatch\w*)\s+(?:otp|one[\s-]*time|code)""", RegexOption.IGNORE_CASE),
        Regex("""(?:otp|one[\s-]*time\s*password|code)\s+(?:is\s+)?(?:invalid|incorrect|wrong|mismatch\w*)""", RegexOption.IGNORE_CASE),
    )

    fun pathnameOf(urlOrPath: String): String {
        val raw = urlOrPath.trim()
        if (raw.isEmpty()) return ""
        val parsed = raw.toHttpUrlOrNull()
        if (parsed != null) return parsed.encodedPath
        return raw.substringBefore('?').substringBefore('#').ifEmpty { raw }
    }

    fun isAuthLandingUrl(urlOrPath: String): Boolean {
        val path = pathnameOf(urlOrPath).lowercase(Locale.US)
        if (path.isEmpty()) return false
        return AUTH_LANDING_PATHS.any { path.endsWith(it) }
    }

    fun isStudentWorkspaceHtml(html: String): Boolean {
        if (html.length < 12) return false
        val haystack = html.lowercase(Locale.US)
        if (LOGIN_SHELL_MARKERS.any { haystack.contains(it.lowercase(Locale.US)) }) {
            return false
        }
        if (WORKSPACE_MARKERS.any { html.contains(it) }) return true
        return ROLLNO_IN_HTML_RE.containsMatchIn(html)
    }

    fun classifyErpMessage(message: String): ErpFailureCode {
        val text = message.trim()
        if (text.isEmpty()) return ErpFailureCode.UNKNOWN
        if (OTP_EXPIRED_PATTERNS.any { it.containsMatchIn(text) }) return ErpFailureCode.OTP_EXPIRED
        if (OTP_INVALID_PATTERNS.any { it.containsMatchIn(text) }) return ErpFailureCode.OTP_INVALID
        if (CONFLICT_PATTERNS.any { it.containsMatchIn(text) }) return ErpFailureCode.SESSION_CONFLICT
        if (STALE_PATTERNS.any { it.containsMatchIn(text) }) return ErpFailureCode.SESSION_STALE
        return ErpFailureCode.ERP_REJECTED
    }

    fun explainErpFailure(code: ErpFailureCode, rawMessage: String = ""): ErpFailureInfo {
        return when (code) {
            ErpFailureCode.AUTH_LANDING,
            ErpFailureCode.SESSION_STALE -> ErpFailureInfo(
                code = code,
                title = "Your ERP session ended",
                detail = "ERP logged this device out (usually after inactivity or a login elsewhere). Nothing is lost — sign in again to reload your roles.",
                action = RecoveryAction.SIGN_IN,
                canAutoRecover = true,
                rawMessage = rawMessage,
            )

            ErpFailureCode.SESSION_CONFLICT -> ErpFailureInfo(
                code = code,
                title = "ERP thinks you are still logged in",
                detail = "ERP allows only one active session per student. A leftover session is blocking this login. Tap below to clear ERP cookies and start a clean login.",
                action = RecoveryAction.CLEAN_LOGIN,
                canAutoRecover = true,
                rawMessage = rawMessage,
            )

            ErpFailureCode.SESSION_RESET -> ErpFailureInfo(
                code = code,
                title = "ERP session cleared",
                detail = "This device no longer holds any ERP session. Sign in to continue.",
                action = RecoveryAction.SIGN_IN,
                canAutoRecover = true,
                rawMessage = rawMessage,
            )

            ErpFailureCode.OTP_REQUIRED -> ErpFailureInfo(
                code = code,
                title = "That login attempt expired",
                detail = "The login attempt you started earlier is no longer valid. Request a fresh OTP — it takes one tap.",
                action = RecoveryAction.RESEND_OTP,
                canAutoRecover = true,
                rawMessage = rawMessage,
            )

            ErpFailureCode.OTP_EXPIRED -> ErpFailureInfo(
                code = code,
                title = "OTP expired",
                detail = "ERP OTPs are valid for only a few minutes. Send a new one and enter it right away.",
                action = RecoveryAction.RESEND_OTP,
                canAutoRecover = true,
                rawMessage = rawMessage,
            )

            ErpFailureCode.OTP_INVALID -> ErpFailureInfo(
                code = code,
                title = "OTP was not accepted",
                detail = "Check you entered the newest 6-digit code from ERP. If it is the newest one, send a fresh OTP.",
                action = RecoveryAction.RESEND_OTP,
                canAutoRecover = true,
                rawMessage = rawMessage,
            )

            ErpFailureCode.ERP_REJECTED -> ErpFailureInfo(
                code = code,
                title = "ERP rejected that request",
                detail = rawMessage.ifBlank {
                    "ERP returned an error. Retrying after a clean login fixes most of these."
                },
                action = RecoveryAction.CLEAN_LOGIN,
                canAutoRecover = true,
                rawMessage = rawMessage,
            )

            ErpFailureCode.UNKNOWN -> ErpFailureInfo(
                code = ErpFailureCode.UNKNOWN,
                title = "Something went wrong talking to ERP",
                detail = rawMessage.ifBlank {
                    "Tap retry. If it repeats, start a clean login — that clears any stuck ERP state."
                },
                action = RecoveryAction.CLEAN_LOGIN,
                canAutoRecover = true,
                rawMessage = rawMessage,
            )
        }
    }

    fun classifyErpError(err: Throwable): ErpFailureInfo {
        val rawMessage = err.message.orEmpty()
        val code = if (err is ErpSessionException) err.code else classifyErpMessage(rawMessage)
        return explainErpFailure(code, rawMessage)
    }
}
