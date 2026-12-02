package `in`.ewrpkgp.cdc.data.erp

import `in`.ewrpkgp.cdc.data.model.CompanyRole
import `in`.ewrpkgp.cdc.data.model.CvNumber
import `in`.ewrpkgp.cdc.data.model.DeadlineMeta
import `in`.ewrpkgp.cdc.data.model.DeadlineUrgency
import `in`.ewrpkgp.cdc.data.model.FormattedCtc
import `in`.ewrpkgp.cdc.data.model.JnfDetails
import `in`.ewrpkgp.cdc.data.model.JnfMoreDetResult
import `in`.ewrpkgp.cdc.data.model.MoreDetailsParams
import `in`.ewrpkgp.cdc.data.model.PlacementNotice
import `in`.ewrpkgp.cdc.data.model.SecurityAnswerDecision
import `in`.ewrpkgp.cdc.data.model.SecuritySlot
import org.jsoup.Jsoup
import org.jsoup.nodes.Entities
import org.jsoup.parser.Parser
import java.security.MessageDigest
import java.text.NumberFormat
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.util.Locale
import kotlin.math.roundToLong

object ErpParsers {

    const val DEFAULT_YOP = "2026-2027"
    const val REQUIRED_SECURITY_QUESTIONS = 3
    const val MAX_SECURITY_QUESTION_FETCH_TRIES = 24
    const val MAX_SECURITY_QUESTION_RETRIES = 12
    const val NOTICE_RECENCY_WINDOW_MS = 30L * 60_000L
    private const val NOTICE_FUTURE_SKEW_MS = 5L * 60_000L
    val ERP_ZONE: ZoneId = ZoneId.of("Asia/Kolkata")

    private val MULTI_WS_RE = Regex("""\s+""")
    private val HORIZ_WS_RE = Regex("""[ \t]+""")
    private val TAG_RE = Regex("""<[^>]+>""")
    private val BR_RE = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val BLOCK_CLOSE_RE = Regex("""</(p|div|tr|li|h[1-6])>""", RegexOption.IGNORE_CASE)
    private val A_CLOSE_RE = Regex("""</a\s*>""", RegexOption.IGNORE_CASE)
    private val BOLD_TAG_RE = Regex("""<(?:b|strong)[^>]*>([\s\S]*?)</(?:b|strong)>""", RegexOption.IGNORE_CASE)
    private val ITALIC_TAG_RE = Regex("""<(?:i|em)[^>]*>([\s\S]*?)</(?:i|em)>""", RegexOption.IGNORE_CASE)
    private val P_DIV_H_TR_CLOSE_RE = Regex("""</(?:p|div|h[1-6]|tr)>""", RegexOption.IGNORE_CASE)
    private val LI_OPEN_RE = Regex("""<li[^>]*>""", RegexOption.IGNORE_CASE)
    private val LI_CLOSE_RE = Regex("""</li>""", RegexOption.IGNORE_CASE)

    private val ROLL_ATTR_RE =
        Regex("""(?:rollno|roll_no|user_id)\s*[=:]\s*['"]?([0-9]{2}[A-Za-z]{2}[A-Za-z0-9]{4,8})\b""", RegexOption.IGNORE_CASE)
    private val ROLL_CALL_RE =
        Regex("""TPStudentResume\d*\(\s*['"]([0-9]{2}[A-Za-z]{2}[A-Za-z0-9]{4,8})['"]""", RegexOption.IGNORE_CASE)
    private val ROLL_PAREN_RE = Regex("""\(\s*([0-9]{2}[A-Za-z]{2}[A-Za-z0-9]{5})\s*\)""")

    private val ATTR_TITLE_RE = Regex("""title\s*=\s*['"]([^'"]*)['"]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
    private val ATTR_VALUE_RE = Regex("""value\s*=\s*['"]([^'"]*)['"]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))

    private val GLUED_PROSE_STARTERS = setOf(
        "all", "interested", "eligible", "kindly", "please", "students", "student",
        "candidates", "candidate", "shortlisted", "selected", "the", "this", "those",
        "only", "for", "if", "in", "on", "by", "at", "to", "from", "with", "note",
        "deadline", "venue", "mode", "date", "time", "reporting", "attendance", "no",
        "any", "further", "fill", "submit", "join", "register", "apply", "check",
        "refer", "visit", "contact", "poc", "cdc", "pfa", "pfb", "mandatory",
        "compulsory", "it", "we", "you", "they", "who", "whose", "each", "every",
        "both", "before", "after", "within", "during", "until", "till", "as", "per",
    )

    private val COMPANY_NOISE_WORDS = setOf(
        "private", "pvt", "limited", "ltd", "inc", "incorporated", "llp", "llc", "plc",
        "corp", "corporation", "company", "co", "india", "japan", "global", "services",
        "service", "solutions", "solution", "technologies", "technology", "tech",
        "advisors", "advisory", "consulting", "group", "holdings", "formerly",
        "known", "as", "the", "and", "through",
    )

    private val NOTICE_LABELS = listOf(
        "Registration Link for Dual Degree and Masters Courses",
        "Registration Link for Bachelor Courses",
        "Registration Link",
        "Registration link",
        "Additional Details Form",
        "Application Link",
        "Assessment Link",
        "Test Link",
        "Join link",
        "Form Link",
        "Form link",
        "Google Form",
        "Meeting link",
        "Meeting Link",
        "Webinar number",
        "Webinar password",
        "Session number",
        "Session password",
        "Meeting ID",
        "Reporting Time",
        "Passcode",
        "Password",
        "Deadline",
        "Venue",
        "Note",
        "POC",
        "Mode",
        "Link",
        "PFA",
        "PFB",
    )

    private val LABEL_SPLIT_RE = Regex(
        """(?<![\nA-Za-z])((?:${NOTICE_LABELS.joinToString("|") { Regex.escape(it) }})\s*[:：])""",
        RegexOption.IGNORE_CASE,
    )

    private val BARE_SHORTLINK_RE =
        Regex("""(?<![\w/:])((?:meet\.google\.com|forms\.gle)/[^\s<>"]+)""", RegexOption.IGNORE_CASE)
    private val HTTP_URL_RE = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)
    private val FORMS_GLE_RE = Regex("""^(https?://forms\.gle/[A-Za-z0-9_-]{17})([A-Z][A-Za-z]*)$""")
    private val MEET_RE = Regex("""^(https?://meet\.google\.com/[a-z]{3}-[a-z]{4}-[a-z]{3})([A-Za-z].*)$""", RegexOption.IGNORE_CASE)
    private val ZOOM_RE = Regex("""^(https?://(?:[A-Za-z0-9-]+\.)?zoom\.us/[jw]/\d{9,11})([A-Za-z].*)$""", RegexOption.IGNORE_CASE)
    private val GDOCS_RE = Regex("""^(https?://(?:docs|drive)\.google\.com/[^\s]*?(?:viewform|usp=sharing|usp=sf_link|/edit|/view))([A-Z][a-z].*)$""")
    private val STRUCTURAL_GLUES = listOf(
        Regex("""^(https?://[^\s]*qualtrics\.com/jfe/form/SV_[A-Za-z0-9]{15})([A-Z][A-Za-z]*)$"""),
        Regex("""^(https?://[^\s]*oraclecloud\.com/[^\s]*/job/\d+)([A-Za-z][A-Za-z]*)$"""),
        Regex("""^(https?://[^\s]*joinsuperset\.com/[^\s]*[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12})([A-Za-z][A-Za-z]*)$""", RegexOption.IGNORE_CASE),
        Regex("""^(https?://teams\.microsoft\.com/[^\s]*?/\d+\?p=[A-Za-z0-9]{18})([A-Za-z][A-Za-z]*)$"""),
        Regex("""^(https?://[^\s]*webex\.com/[^\s]*MTID=m[0-9a-f]{32})([A-Za-z][A-Za-z]*)$""", RegexOption.IGNORE_CASE),
        Regex("""^(https?://[^\s]*on24\.com/[^\s]*[0-9A-F]{32})([A-Za-z][A-Za-z]*)$"""),
        Regex("""^(https?://[^\s]*recsolu\.com/[^\s]*/requisitions/[A-Za-z0-9]{22})([A-Za-z][A-Za-z]*)$"""),
        Regex("""^(https?://[^\s]*accenture\.com/[^\s]*[?&]event=\d+)([A-Za-z][A-Za-z]*)$"""),
        Regex("""^(https?://[^\s]*utm_source=External\+Job\+Share)([A-Z][A-Za-z]*)$"""),
    )
    private val TRAILING_PROSE_WORD_RE = Regex("""^(https?://.+?[0-9a-z/_=-])([A-Z][a-z]{1,14})$""")

    private val YEAR_LIST_RE = Regex("""(\b20\d{2})(\d{1,2}\.\s)""")
    private val URL_PREFIX_GLUE_RE = Regex("""([^\s\n])(⟦URL\d+⟧)""")
    private val URL_SUFFIX_GLUE_RE = Regex("""(⟦URL\d+⟧)[ \t]+([A-Z][a-z]{1,14}\b)""")
    private val NUMBERED_LIST_GLUE_RE = Regex("""([^\n\d])(\d{1,2}\.\s+(?:\[[^\]]+\]|[A-Z*(]))""")
    private val WEEKDAY_GLUE_RE = Regex("""([^\n])((?:Monday|Tuesday|Wednesday|Thursday|Friday|Saturday|Sunday),\s+\d)""", RegexOption.IGNORE_CASE)
    private val ROLL_GLUE_RE = Regex("""(\d{2}[A-Z]{2}[A-Z0-9]{3}\d{2})(?=[A-Z])""")
    private val PAREN_GLUE_RE = Regex("""\)([A-Z][a-z]{2,}\b)""")
    private val SENTENCE_GLUE_RE = Regex("""\.([A-Z][a-zA-Z])""")
    private val CDC_FOOTER_GLUE_RE = Regex("""([^\n])(CDC,?\s*IIT Kharagpur\.?)""", RegexOption.IGNORE_CASE)
    private val URL_TOKEN_PLACEHOLDER_RE = Regex("""⟦URL(\d+)⟧""")

    private val ROW_TAG_RE = Regex("""<row\b""", RegexOption.IGNORE_CASE)
    private val A_TAG_RE = Regex("""<a\b""", RegexOption.IGNORE_CASE)
    private val ERP_DOWNLOAD_JS_RE = Regex("""NoticeView\s*\(|TPNotice\s*\(|AdmFilePDF\.htm""", RegexOption.IGNORE_CASE)

    private val LPA_RE = Regex("""^₹?\s*(\d+(?:\.\d+)?)\s*LPA$""", RegexOption.IGNORE_CASE)
    private val CURRENCY_STRIP_RE = Regex("""[₹$,¥€£,\s]""")
    private val PLAIN_NUMBER_RE = Regex("""^\d+(\.\d+)?$""")
    private val TRAILING_DOT_ZERO_RE = Regex("""\.00$""")
    private val TRAILING_DEC_ZERO_RE = Regex("""(\.\d)0$""")

    private val DOT_COM_RE = Regex("""\.com\b""")
    private val NON_ALNUM_RE = Regex("""[^a-z0-9]+""")

    private val TP_JNF_VIEW_RE = Regex("""TPJNFView\(\s*['"](\d+)['"]\s*,\s*['"](\d+)['"]\s*(?:,\s*['"]([^'"]+)['"])?\s*\)""")
    private val TP_COM_VIEW_RE = Regex("""TPComView\(\s*['"]([^'"]+)['"]\s*,\s*['"](\d+)['"]\s*\)""")
    private val TP_JNF_DESC_RE = Regex("""TPJNFDescription\(\s*['"]([^'"]+)['"]\s*,\s*['"](\d+)['"]\s*,\s*['"](\d+)['"]\s*\)""")
    private val TP_NOTICE_CALL_RE = Regex("""TPNotice\(\s*['"]([^'"]+)['"]\s*,\s*['"](\d+)['"]\s*\)""", RegexOption.IGNORE_CASE)
    private val LEGACY_NOTICE_CALL_RE = Regex("""NoticeView\(\s*['"](\d+)['"]\s*,\s*['"]([^'"]+)['"]\s*\)""", RegexOption.IGNORE_CASE)
    private val VIEW_NOTICE_CALL_RE = Regex("""ViewNotice\(\s*['"]([^'"]+)['"]\s*,\s*['"](\d+)['"]\s*\)""", RegexOption.IGNORE_CASE)

    private val APPLIED_CV_PATTERNS = listOf(
        Regex("""TPStudentResume2\(\s*['"][^'"]*['"]\s*,\s*['"]?([123])['"]?\s*\)""", RegexOption.IGNORE_CASE),
        Regex("""TPStudentResume\(\s*['"][^'"]*['"]\s*,\s*['"]?([123])['"]?\s*\)""", RegexOption.IGNORE_CASE),
        Regex("""Submitted\s*CV\s*([123])""", RegexOption.IGNORE_CASE),
        Regex("""Applied\s*CV\s*([123])""", RegexOption.IGNORE_CASE),
    )

    private val DOUBLE_QUOTES_RE = Regex("""""([^"\n]+)""""")
    private val BULLET_SOLID_RE = Regex("""\s*[\u25CF\u25AA\u25C6]\s*""")
    private val BULLET_HOLLOW_RE = Regex("""\s*\u25CB\s*""")
    private val STAR_LIST_DETECT_RE = Regex("""\s\*\s+[A-Z]""")
    private val STAR_LIST_PUNCT_RE = Regex("""(^|[:.;])\s*\*\s+(?=[A-Z])""")
    private val STAR_LIST_INLINE_RE = Regex("""\s+\*\s+(?=[A-Z])""")
    private val PIPE_SPLIT_RE = Regex("""\s*\|\s*""")
    private val MULTI_NL_RE = Regex("""\n{3,}""")
    private val COMMA_KV_RE = Regex(""",\s+(?=[A-Z0-9][A-Za-z0-9 '/()-]{2,38}:)""")
    private val RUN_ON_CTC_RE = Regex(
        """(\d[\d,]*(?:\s*(?:INR|JPY|USD|EUR|GBP|SGD|\([^)]+\)))?)\s+(?=(?:Base|Gross|Fixed|Total|Sign-on|Signing|Joining|Relocation|Retention|Restricted|Employees|Employment|Housing|Monthly|Variable|Performance|Bonus|Annual|CTC)\b)""",
        RegexOption.IGNORE_CASE,
    )

    private val ERR_500_RE = Regex("""500\s+Internal\s+Server""", RegexOption.IGNORE_CASE)
    private val ERR_FORBIDDEN_RE = Regex("""Sorry,\s*You\s+are\s+not\s+supposed\s+to\s+open\s+this""", RegexOption.IGNORE_CASE)
    private val MOREDET_PROFILE_RE = Regex("""<h4[^>]*>\s*Job\s+Profile\s*</h4>\s*<table[^>]*>([\s\S]*?)</table>""", RegexOption.IGNORE_CASE)
    private val TH_CELL_RE = Regex("""<th[^>]*>([\s\S]*?)</th>""", RegexOption.IGNORE_CASE)
    private val TD_CELL_RE = Regex("""<td[^>]*>([\s\S]*?)</td>""", RegexOption.IGNORE_CASE)
    private val MOREDET_JD_RE = Regex("""<h4[^>]*>\s*Job\s+Description\s*</h4>\s*<div[^>]*>([\s\S]*?)</div>\s*(?=<h4|$)""", RegexOption.IGNORE_CASE)
    private val COMP_KEY_RE = Regex("""ctc|salary|gross|bonus|perk|benefit|stipend|compensation|allowance|stock|esop|take\s*home""", RegexOption.IGNORE_CASE)
    private val ELIG_KEY_RE = Regex("""bond|skill|pwd|dap|disability|cgpa|backlog|medical|additional\s*info|criteria|cutoff""", RegexOption.IGNORE_CASE)
    private val OTHER_DETAILS_H4_RE = Regex("""<h4[^>]*>\s*Other\s+Details\s*</h4>""", RegexOption.IGNORE_CASE)
    private val SELECTION_DETAILS_H4_RE = Regex("""<h4[^>]*>\s*Selection\s+Details\s*</h4>""", RegexOption.IGNORE_CASE)
    private val TRAILING_COLON_RE = Regex("""\s*:\s*$""")
    private val IF_ANY_RE = Regex(""",\s*if\s+any\s*$""", RegexOption.IGNORE_CASE)
    private val PROVIDE_DETAILS_RE = Regex("""\s*\(provide\s+details\s+below\)\s*$""", RegexOption.IGNORE_CASE)
    private val MEANINGLESS_VAL_RE = Regex("""^(n/a|na|nil|none|-|--|refer\s+jd)$""", RegexOption.IGNORE_CASE)
    private val CGPA_Q_RE = Regex("""^Is\s+there\s+a\s+CGPA\s+Criteria\??$""", RegexOption.IGNORE_CASE)
    private val IF_YES_CGPA_RE = Regex("""^If\s+Yes.*CGPA""", RegexOption.IGNORE_CASE)
    private val PWD_Q_RE = Regex("""^Is\s+the\s+position\s+also\s+open\s+to\s+PwD""", RegexOption.IGNORE_CASE)
    private val IF_NO_PWD_RE = Regex("""^If\s+No.*disability""", RegexOption.IGNORE_CASE)
    private val BONDS_Q_RE = Regex("""^Bonds$""", RegexOption.IGNORE_CASE)
    private val BOND_DURATION_RE = Regex("""^Bond\s+Duration$""", RegexOption.IGNORE_CASE)
    private val BOND_AMOUNT_LABEL_RE = Regex("""^Bond\s+Amount$""", RegexOption.IGNORE_CASE)
    private val BOND_AMOUNT_CONTAINS_RE = Regex("""bond\s*amount""", RegexOption.IGNORE_CASE)
    private val IF_YES_NO_RE = Regex("""^If\s+(?:Yes|No)\b""", RegexOption.IGNORE_CASE)
    private val IF_YES_MODE_RE = Regex("""^If\s+Yes,\s*Mode$""", RegexOption.IGNORE_CASE)

    private val TR_RE = Regex("""<tr[^>]*>([\s\S]*?)</tr>""", RegexOption.IGNORE_CASE)
    private val TDH_RE = Regex("""<t[dh][^>]*>([\s\S]*?)</t[dh]>""", RegexOption.IGNORE_CASE)
    private val COMPANY_DETAILS_HEADER_RE = Regex("""^company\s+details$""", RegexOption.IGNORE_CASE)
    private val DOUBLE_HTTP_RE = Regex("""^http://(https?://)""", RegexOption.IGNORE_CASE)
    private val JNF_MORE_DET_CALL_RE = Regex("""jnfMoreDet\(\s*['"]([^'"]+)['"]\s*,\s*['"]([^'"]+)['"]\s*,\s*['"](\d+)['"]\s*,\s*['"](\d+)['"]\s*\)""", RegexOption.IGNORE_CASE)
    private val TABLE_TAG_RE = Regex("""<table\b""", RegexOption.IGNORE_CASE)
    private val ALLOWED_DEPTS_RE = Regex("""^Allowed\s+Departments\s+and\s+degrees$""", RegexOption.IGNORE_CASE)
    private val VIEW_MORE_DETAILS_RE = Regex("""^View\s+More\s+Details$""", RegexOption.IGNORE_CASE)
    private val CLICK_MORE_DETAILS_RE = Regex("""^Click\s+Here\s+for\s+more\s+details""", RegexOption.IGNORE_CASE)
    private val JOB_DESC_LABEL_RE = Regex("""^Job\s+Description$""", RegexOption.IGNORE_CASE)
    private val COMPANY_PREFIX_RE = Regex("""^Company\s*:""", RegexOption.IGNORE_CASE)
    private val VIEW_APPLIED_RESUME_RE = Regex("""^View\s+applied\s+Resume$""", RegexOption.IGNORE_CASE)

    private val INDIAN_NUMBER_FORMAT = ThreadLocal.withInitial {
        NumberFormat.getNumberInstance(Locale("en", "IN"))
    }
    private val US_NUMBER_FORMAT = ThreadLocal.withInitial {
        NumberFormat.getNumberInstance(Locale.US)
    }

    fun decodeHtmlEntities(input: String): String {
        if (input.isEmpty()) return ""
        return Entities.unescape(input).replace('\u00A0', ' ')
    }

    fun stripHtml(value: String): String {
        if (value.isEmpty()) return ""
        val withBreaks = value
            .replace(BR_RE, "\n")
            .replace(BLOCK_CLOSE_RE, "\n")
            .replace(TAG_RE, " ")
        val decoded = decodeHtmlEntities(withBreaks)
        return decoded.split('\n')
            .map { it.replace(HORIZ_WS_RE, " ").trim() }
            .filter { it.isNotEmpty() }
            .joinToString("\n")
            .trim()
    }

    fun stripHtmlInline(value: String): String {
        if (value.isEmpty()) return ""
        val withoutTags = value.replace(TAG_RE, " ")
        return decodeHtmlEntities(withoutTags).replace(MULTI_WS_RE, " ").trim()
    }

    fun normalizeQuestion(value: String): String =
        value.replace(MULTI_WS_RE, " ").trim()

    fun extractRollNumberFromErpHtml(html: String): String {
        if (html.isEmpty()) return ""
        val match = ROLL_ATTR_RE.find(html)
            ?: ROLL_CALL_RE.find(html)
            ?: ROLL_PAREN_RE.find(html)
        return match?.groupValues?.getOrNull(1)?.trim()?.uppercase(Locale.US).orEmpty()
    }

    fun decideSecurityAnswer(shownQuestion: String, slots: List<SecuritySlot>): SecurityAnswerDecision {
        val shown = normalizeQuestion(shownQuestion)
        if (shown.isEmpty()) return SecurityAnswerDecision.Unknown

        val hasUsable = slots.any {
            it.use && normalizeQuestion(it.question).isNotEmpty() && it.answer.trim().isNotEmpty()
        }
        if (!hasUsable) return SecurityAnswerDecision.NoneUsable

        val shownLower = shown.lowercase(Locale.US)
        val match = slots.firstOrNull { slot ->
            val q = normalizeQuestion(slot.question).lowercase(Locale.US)
            q.isNotEmpty() && (q == shownLower || shownLower.contains(q) || q.contains(shownLower))
        } ?: return SecurityAnswerDecision.Unknown

        if (!match.use) return SecurityAnswerDecision.Retry
        val ans = match.answer.trim()
        if (ans.isEmpty()) return SecurityAnswerDecision.Missing
        return SecurityAnswerDecision.Fill(ans)
    }

    fun extractAttr(value: String, name: String): String {
        if (value.isEmpty()) return ""
        val re = when (name.lowercase(Locale.US)) {
            "title" -> ATTR_TITLE_RE
            "value" -> ATTR_VALUE_RE
            else -> Regex("""$name\s*=\s*['"]([^'"]*)['"]""", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        }
        val m = re.find(value) ?: return ""
        return decodeHtmlEntities(m.groupValues[1]).trim()
    }

    fun extractHiddenInput(page: String, name: String): String {
        val escaped = Regex.escape(name)
        val tagMatch = Regex("""<input\b[^>]*\bname\s*=\s*['"]$escaped['"][^>]*>""", RegexOption.IGNORE_CASE)
            .find(page) ?: return ""
        return extractAttr(tagMatch.value, "value")
    }

    fun splitGluedUrl(rawUrl: String): Pair<String, String> {
        var working = rawUrl
        var suffix = ""

        while (working.isNotEmpty()) {
            val last = working.last()
            if (last in ".,;:!?'\"") {
                suffix = last + suffix
                working = working.dropLast(1)
                continue
            }
            if (last == ')') {
                val opens = working.count { it == '(' }
                val closes = working.count { it == ')' }
                if (closes > opens) {
                    suffix = last + suffix
                    working = working.dropLast(1)
                    continue
                }
            }
            if (last == ']') {
                val opens = working.count { it == '[' }
                val closes = working.count { it == ']' }
                if (closes > opens) {
                    suffix = last + suffix
                    working = working.dropLast(1)
                    continue
                }
            }
            break
        }

        fun finish(urlPart: String, extraTail: String): Pair<String, String> {
            var cleanUrl = urlPart
            var punct = ""
            while (cleanUrl.isNotEmpty() && cleanUrl.last() in ".,;:!?") {
                punct = cleanUrl.last() + punct
                cleanUrl = cleanUrl.dropLast(1)
            }
            val tailPart = when {
                extraTail.isNotEmpty() && punct.isNotEmpty() -> "$punct $extraTail$suffix"
                extraTail.isNotEmpty() -> "$punct\n$extraTail$suffix"
                else -> "$punct$suffix"
            }
            return cleanUrl to tailPart
        }

        FORMS_GLE_RE.matchEntire(working)?.let { m ->
            return finish(m.groupValues[1], m.groupValues[2])
        }
        MEET_RE.matchEntire(working)?.let { m ->
            if (!m.groupValues[2].startsWith("?")) {
                return finish(m.groupValues[1], m.groupValues[2])
            }
        }
        ZOOM_RE.matchEntire(working)?.let { m ->
            return finish(m.groupValues[1], m.groupValues[2])
        }
        GDOCS_RE.matchEntire(working)?.let { m ->
            return finish(m.groupValues[1], m.groupValues[2])
        }
        for (pattern in STRUCTURAL_GLUES) {
            pattern.matchEntire(working)?.let { m ->
                return finish(m.groupValues[1], m.groupValues[2])
            }
        }
        TRAILING_PROSE_WORD_RE.matchEntire(working)?.let { m ->
            if (m.groupValues[2].lowercase(Locale.US) in GLUED_PROSE_STARTERS) {
                return finish(m.groupValues[1], m.groupValues[2])
            }
        }
        return working to suffix
    }

    private fun rawNoticeTextFromHtml(value: String): String {
        if (value.isEmpty()) return ""
        var text = decodeHtmlEntities(value)
        text = text
            .replace(A_CLOSE_RE, " ")
            .replace(BOLD_TAG_RE, "**$1**")
            .replace(ITALIC_TAG_RE, "*$1*")
            .replace(BR_RE, "\n")
            .replace(P_DIV_H_TR_CLOSE_RE, "\n")
            .replace(LI_OPEN_RE, "\n• ")
            .replace(LI_CLOSE_RE, "\n")
            .replace(TAG_RE, " ")
        return decodeHtmlEntities(text)
    }

    fun noticeTextFromHtml(value: String): String {
        if (value.isEmpty()) return ""
        return prettifyNoticeText(rawNoticeTextFromHtml(value))
    }

    fun prettifyNoticeText(raw: String): String {
        var text = raw.replace("\r\n", "\n").trim()
        if (text.isEmpty()) return ""

        text = LABEL_SPLIT_RE.replace(text) { "\n${it.groupValues[1]}" }

        val urls = mutableListOf<String>()
        text = BARE_SHORTLINK_RE.replace(text) { "https://${it.groupValues[1]}" }
        text = HTTP_URL_RE.replace(text) { match ->
            val (url, tail) = splitGluedUrl(match.value)
            val token = "⟦URL${urls.size}⟧"
            urls.add(url)
            if (tail.isNotEmpty()) "$token$tail" else token
        }

        text = text.replace(YEAR_LIST_RE, "$1\n$2")
        text = text.replace(URL_PREFIX_GLUE_RE, "$1\n$2")
        text = text.replace(URL_SUFFIX_GLUE_RE, "$1\n$2")
        text = text.replace(NUMBERED_LIST_GLUE_RE, "$1\n$2")
        text = text.replace(WEEKDAY_GLUE_RE, "$1\n$2")
        text = text.replace(ROLL_GLUE_RE, "$1\n")
        text = text.replace(PAREN_GLUE_RE, ")\n$1")
        text = text.replace(SENTENCE_GLUE_RE, ".\n$1")
        text = text.replace(CDC_FOOTER_GLUE_RE, "$1\n$2")

        text = URL_TOKEN_PLACEHOLDER_RE.replace(text) { m ->
            val idx = m.groupValues[1].toIntOrNull() ?: -1
            urls.getOrElse(idx) { "" }
        }

        val compact = mutableListOf<String>()
        for (rawLine in text.split('\n')) {
            val line = rawLine.replace(HORIZ_WS_RE, " ").trim()
            if (line.isNotEmpty()) {
                compact.add(line)
            } else if (compact.isNotEmpty() && compact.last().isNotEmpty()) {
                compact.add("")
            }
        }
        return compact.joinToString("\n").trim()
    }

    fun parseJqgridXml(payload: String): List<List<String>> {
        val trimmed = payload.trim()
        val start = trimmed.indexOf("<rows")
        if (start < 0) {
            throw IllegalStateException("ERP response did not contain jqGrid <rows> XML")
        }
        val xmlBody = trimmed.substring(start)
        if (!xmlBody.contains("</rows>") && !ROW_TAG_RE.containsMatchIn(xmlBody)) {
            return emptyList()
        }
        val doc = Jsoup.parse(xmlBody, "", Parser.xmlParser())
        val rowElements = doc.getElementsByTag("row")
        if (rowElements.isEmpty() && !xmlBody.contains("</rows>")) {
            return emptyList()
        }
        return rowElements.map { rowEl ->
            rowEl.getElementsByTag("cell").map { it.text() }
        }
    }

    private val ISO_DT_SEC = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val ISO_DT_MIN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
    private val ISO_T_SEC = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss")
    private val ISO_T_MIN = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm")
    private val DMY_DASH_SEC = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss")
    private val DMY_DASH = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm")
    private val DMY_SLASH_SEC = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss")
    private val DMY_SLASH = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")
    private val DMY_MON_DASH = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern("dd-MMM-yyyy HH:mm")
        .toFormatter(Locale.ENGLISH)
    private val DMY_MON_SPACE = DateTimeFormatterBuilder()
        .parseCaseInsensitive()
        .appendPattern("dd MMM yyyy HH:mm")
        .toFormatter(Locale.ENGLISH)
    private val OPENS_FMT = DateTimeFormatter.ofPattern("dd MMM HH:mm", Locale.ENGLISH)

    private val NOTICE_TS_FORMATTERS = listOf(
        DMY_DASH_SEC,
        DMY_DASH,
        DMY_SLASH_SEC,
        DMY_SLASH,
        ISO_DT_SEC,
        ISO_DT_MIN,
        ISO_T_SEC,
        ISO_T_MIN,
        DMY_MON_DASH,
        DMY_MON_SPACE,
    )

    fun parseDeadline(deadlineStr: String): LocalDateTime? {
        val clean = deadlineStr.trim()
        if (clean.isEmpty()) return null
        val formatters = listOf(ISO_DT_SEC, ISO_DT_MIN, DMY_DASH, DMY_SLASH)
        for (fmt in formatters) {
            val parsed = runCatching { LocalDateTime.parse(clean, fmt) }.getOrNull()
            if (parsed != null) return parsed
        }
        return null
    }

    fun parseNoticeTimestampEpochMs(
        whenText: String,
        zone: ZoneId = ERP_ZONE,
    ): Long? {
        val clean = whenText.trim()
        if (clean.isEmpty()) return null
        for (fmt in NOTICE_TS_FORMATTERS) {
            val parsed = runCatching { LocalDateTime.parse(clean, fmt) }.getOrNull()
            if (parsed != null) {
                return parsed.atZone(zone).toInstant().toEpochMilli()
            }
        }
        return null
    }

    fun isNoticeWithinRecentWindow(
        whenText: String,
        nowMs: Long = System.currentTimeMillis(),
        windowMs: Long = NOTICE_RECENCY_WINDOW_MS,
        zone: ZoneId = ERP_ZONE,
    ): Boolean {
        val noticeEpochMs = parseNoticeTimestampEpochMs(whenText, zone) ?: return false
        val ageMs = nowMs - noticeEpochMs
        return ageMs in -NOTICE_FUTURE_SKEW_MS..windowMs
    }

    fun classifyDeadline(
        startStr: String,
        endStr: String,
        now: LocalDateTime = LocalDateTime.now(),
    ): DeadlineMeta {
        val endDt = parseDeadline(endStr)
            ?: return DeadlineMeta(
                isOpen = false,
                secondsRemaining = null,
                deadlineIso = null,
                urgency = DeadlineUrgency.UNKNOWN,
                badge = "No Deadline",
            )
        val startDt = parseDeadline(startStr)
        val zone = ZoneId.systemDefault()
        val nowEpoch = now.atZone(zone).toEpochSecond()
        val endEpoch = endDt.atZone(zone).toEpochSecond()
        val remaining = endEpoch - nowEpoch
        val notStarted = startDt != null && nowEpoch < startDt.atZone(zone).toEpochSecond()
        val isOpen = remaining > 0 && !notStarted

        val urgency: DeadlineUrgency
        val badge: String

        when {
            notStarted && startDt != null -> {
                urgency = DeadlineUrgency.UPCOMING
                badge = "Opens ${startDt.format(OPENS_FMT)}"
            }
            remaining <= 0 -> {
                urgency = DeadlineUrgency.CLOSED
                badge = "Closed"
            }
            remaining <= 3 * 3600 -> {
                val hours = remaining / 3600
                val mins = (remaining % 3600) / 60
                urgency = DeadlineUrgency.CRITICAL
                badge = if (hours > 0) "${hours}h ${mins}m left" else "${mins}m left"
            }
            remaining <= 24 * 3600 -> {
                val hours = remaining / 3600
                val mins = (remaining % 3600) / 60
                urgency = DeadlineUrgency.SOON
                badge = "${hours}h ${mins}m left"
            }
            else -> {
                val days = remaining / 86400
                val hours = (remaining % 86400) / 3600
                urgency = DeadlineUrgency.OPEN
                badge = "${days}d ${hours}h left"
            }
        }

        return DeadlineMeta(
            isOpen = isOpen,
            secondsRemaining = remaining,
            deadlineIso = endDt.atZone(zone).toInstant().toString(),
            urgency = urgency,
            badge = badge,
        )
    }

    fun hasErpDownloadLink(cellHtml: String): Boolean {
        val raw = cellHtml.trim()
        if (raw.isEmpty()) return false
        if (A_TAG_RE.containsMatchIn(raw)) {
            val title = extractAttr(raw, "title").lowercase(Locale.US)
            val visibleText = stripHtmlInline(raw).lowercase(Locale.US)
            return title == "download" ||
                visibleText == "download" ||
                visibleText.contains("download") ||
                raw.contains("AdmFilePDF.htm")
        }
        return ERP_DOWNLOAD_JS_RE.containsMatchIn(raw)
    }

    fun formatCtcDisplay(ctcRaw: String, currencyRaw: String = "INR"): FormattedCtc {
        val raw = stripHtmlInline(ctcRaw)
        val currency = stripHtmlInline(currencyRaw).ifEmpty { "INR" }.uppercase(Locale.US)
        if (raw.isEmpty()) return FormattedCtc(primary = "—", secondary = "", inrSortValue = 0L)

        LPA_RE.matchEntire(raw)?.let { m ->
            val valNum = m.groupValues[1].toDoubleOrNull() ?: 0.0
            return FormattedCtc(
                primary = "₹${m.groupValues[1]} LPA",
                secondary = "",
                inrSortValue = (valNum * 100_000.0).roundToLong(),
            )
        }

        val cleanedNumber = raw.replace(CURRENCY_STRIP_RE, "")
        if (PLAIN_NUMBER_RE.matches(cleanedNumber)) {
            val amount = cleanedNumber.toDoubleOrNull()
            if (amount != null && amount > 0) {
                val indianFormat = INDIAN_NUMBER_FORMAT.get()!!
                val usFormat = US_NUMBER_FORMAT.get()!!

                if (currency == "INR" || raw.contains("₹")) {
                    if (amount >= 100_000) {
                        val lpa = String.format(Locale.US, "%.2f", amount / 100_000.0)
                            .replace(TRAILING_DOT_ZERO_RE, "")
                            .replace(TRAILING_DEC_ZERO_RE, "$1")
                        return FormattedCtc(
                            primary = "₹$lpa LPA",
                            secondary = "₹${indianFormat.format(amount.roundToLong())}",
                            inrSortValue = amount.roundToLong(),
                        )
                    }
                    return FormattedCtc(
                        primary = "₹${indianFormat.format(amount.roundToLong())}",
                        secondary = "",
                        inrSortValue = amount.roundToLong(),
                    )
                }

                if (currency == "JPY") {
                    val primary = if (amount >= 1_000_000) {
                        val m = String.format(Locale.US, "%.2f", amount / 1_000_000.0)
                            .replace(TRAILING_DOT_ZERO_RE, "")
                        "¥${m}M JPY"
                    } else {
                        "¥${usFormat.format(amount.roundToLong())} JPY"
                    }
                    val secondary = if (amount >= 1_000_000) {
                        "¥${usFormat.format(amount.roundToLong())}"
                    } else ""
                    return FormattedCtc(
                        primary = primary,
                        secondary = secondary,
                        inrSortValue = (amount * 0.56).roundToLong(),
                    )
                }

                if (currency == "USD") {
                    return FormattedCtc(
                        primary = "$${usFormat.format(amount.roundToLong())} USD",
                        secondary = "",
                        inrSortValue = (amount * 85.0).roundToLong(),
                    )
                }

                val fx = mapOf("GBP" to 108.0, "EUR" to 92.0, "SGD" to 63.0, "AED" to 23.0, "HKD" to 11.0, "TWD" to 2.7)
                return FormattedCtc(
                    primary = "${usFormat.format(amount.roundToLong())} $currency",
                    secondary = "",
                    inrSortValue = (amount * (fx[currency] ?: 1.0)).roundToLong(),
                )
            }
        }

        val display = if (currency != "INR" && !raw.contains(currency)) "$raw ($currency)" else raw
        return FormattedCtc(primary = display, secondary = "", inrSortValue = 0L)
    }

    fun canonicalCompanyTokens(name: String): List<String> {
        val cleaned = name.lowercase(Locale.US)
            .replace(DOT_COM_RE, "")
            .replace(NON_ALNUM_RE, " ")
            .trim()
        if (cleaned.isEmpty() || cleaned.startsWith("cdc ")) return emptyList()
        val rawTokens = cleaned.split(MULTI_WS_RE).filter { it.isNotEmpty() }
        val core = rawTokens.filter { it !in COMPANY_NOISE_WORDS }
        return core.ifEmpty { rawTokens }
    }

    private fun matchPrecomputedCompany(
        nRaw: String,
        nTokens: List<String>,
        nJoined: String,
        rRaw: String,
        rTokens: List<String>,
        rJoined: String,
    ): Boolean {
        if (nRaw.isEmpty() || rRaw.isEmpty() || nRaw == "cdc general" || nRaw.startsWith("cdc placement")) {
            return false
        }
        if (nRaw == rRaw) return true
        if (nTokens.isEmpty() || rTokens.isEmpty()) return false
        if (nJoined.length >= 3 && nJoined == rJoined) return true

        if (nTokens[0] == rTokens[0] && nTokens[0].length >= 4) {
            if (nTokens.size == 1 || rTokens.size == 1) return true
            if (nTokens[1] == rTokens[1]) return true
        }

        if (nTokens.all { it.length >= 3 && it in rTokens } ||
            rTokens.all { it.length >= 3 && it in nTokens }
        ) {
            return true
        }
        return false
    }

    fun doesNoticeMatchCompany(noticeCompany: String, roleCompany: String): Boolean {
        val nRaw = noticeCompany.trim().lowercase(Locale.US)
        val rRaw = roleCompany.trim().lowercase(Locale.US)
        if (nRaw.isEmpty() || rRaw.isEmpty() || nRaw == "cdc general" || nRaw.startsWith("cdc placement")) {
            return false
        }
        if (nRaw == rRaw) return true
        val nTokens = canonicalCompanyTokens(noticeCompany)
        val rTokens = canonicalCompanyTokens(roleCompany)
        return matchPrecomputedCompany(
            nRaw = nRaw,
            nTokens = nTokens,
            nJoined = nTokens.joinToString(""),
            rRaw = rRaw,
            rTokens = rTokens,
            rJoined = rTokens.joinToString(""),
        )
    }

    fun computeNoticeHitsByRoleKey(
        companies: List<CompanyRole>,
        notices: List<PlacementNotice>,
    ): Map<String, Int> {
        if (companies.isEmpty() || notices.isEmpty()) return emptyMap()
        val preNotices = notices.mapNotNull { n ->
            val raw = n.company.trim().lowercase(Locale.US)
            if (raw.isEmpty() || raw == "cdc general" || raw.startsWith("cdc placement")) return@mapNotNull null
            val tokens = canonicalCompanyTokens(n.company)
            Triple(raw, tokens, tokens.joinToString(""))
        }
        if (preNotices.isEmpty()) return emptyMap()

        val result = HashMap<String, Int>(companies.size)
        for (r in companies) {
            val rRaw = r.company.trim().lowercase(Locale.US)
            if (rRaw.isEmpty()) continue
            val rTokens = canonicalCompanyTokens(r.company)
            val rJoined = rTokens.joinToString("")
            var count = 0
            for ((nRaw, nTokens, nJoined) in preNotices) {
                if (matchPrecomputedCompany(nRaw, nTokens, nJoined, rRaw, rTokens, rJoined)) {
                    count++
                }
            }
            if (count > 0) result[r.key] = count
        }
        return result
    }

    fun computeMatchedAppliedByNoticeId(
        notices: List<PlacementNotice>,
        companies: List<CompanyRole>,
    ): Map<String, CompanyRole> {
        val applied = companies.filter { it.applied }
        if (applied.isEmpty() || notices.isEmpty()) return emptyMap()
        val preApplied = applied.map { r ->
            val rRaw = r.company.trim().lowercase(Locale.US)
            val rTokens = canonicalCompanyTokens(r.company)
            Triple(r, rRaw, rTokens to rTokens.joinToString(""))
        }
        val map = HashMap<String, CompanyRole>()
        for (n in notices) {
            val nRaw = n.company.trim().lowercase(Locale.US)
            if (nRaw.isEmpty() || nRaw == "cdc general" || nRaw.startsWith("cdc placement")) continue
            val nTokens = canonicalCompanyTokens(n.company)
            val nJoined = nTokens.joinToString("")
            val hit = preApplied.firstOrNull { (_, rRaw, tokPair) ->
                matchPrecomputedCompany(nRaw, nTokens, nJoined, rRaw, tokPair.first, tokPair.second)
            }?.first
            if (hit != null) map[n.id] = hit
        }
        return map
    }

    fun parseCompanyRow(
        index: Int,
        cells: List<String>,
        now: LocalDateTime = LocalDateTime.now(),
    ): CompanyRole {
        val padded = cells.toMutableList()
        while (padded.size < 13) padded.add("")

        val companyHtml = padded[0]
        val view2Html = padded[1]
        val view3Html = padded[2]
        val designationHtml = padded[3]
        val ctcRaw = padded[5]
        val currencyRaw = padded[6]
        val view1Html = padded[7]
        val applyRaw = padded[8]
        val startRaw = padded[9]
        val endRaw = padded[10]
        val interviewRaw = padded[11]
        val contractRaw = padded[12]

        val roleCall = TP_JNF_VIEW_RE.find(designationHtml.ifEmpty { padded[4] })
        val companyCall = TP_COM_VIEW_RE.find(companyHtml)
        val jnfDescCall = TP_JNF_DESC_RE.find(view1Html)

        val jnfId = roleCall?.groupValues?.getOrNull(1)?.takeIf { it.isNotEmpty() }
            ?: jnfDescCall?.groupValues?.getOrNull(3).orEmpty()
        val comId = roleCall?.groupValues?.getOrNull(2)?.takeIf { it.isNotEmpty() }
            ?: companyCall?.groupValues?.getOrNull(2)?.takeIf { it.isNotEmpty() }
            ?: jnfDescCall?.groupValues?.getOrNull(2).orEmpty()
        val yop = roleCall?.groupValues?.getOrNull(3)?.takeIf { it.isNotEmpty() }
            ?: companyCall?.groupValues?.getOrNull(1)?.takeIf { it.isNotEmpty() }
            ?: jnfDescCall?.groupValues?.getOrNull(1)?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_YOP

        val company = extractAttr(companyHtml, "title").ifEmpty { stripHtmlInline(companyHtml) }
        val role = extractAttr(designationHtml, "title").ifEmpty { stripHtmlInline(designationHtml) }
        val applied = stripHtmlInline(applyRaw).uppercase(Locale.US) == "Y"
        val deadlineStart = stripHtmlInline(startRaw)
        val deadline = stripHtmlInline(endRaw)
        val dlMeta = classifyDeadline(deadlineStart, deadline, now)

        return CompanyRole(
            n = index,
            key = if (comId.isNotEmpty() && jnfId.isNotEmpty()) "${comId}_${jnfId}" else "row_$index",
            company = company,
            role = role,
            ctc = stripHtmlInline(ctcRaw),
            currency = stripHtmlInline(currencyRaw),
            applied = applied,
            status = if (applied) "Y" else "",
            appliedCv = null,
            deadlineStart = deadlineStart,
            deadline = deadline,
            isOpen = dlMeta.isOpen,
            secondsRemaining = dlMeta.secondsRemaining,
            deadlineIso = dlMeta.deadlineIso,
            urgency = dlMeta.urgency,
            deadlineBadge = dlMeta.badge,
            interviewStatus = stripHtmlInline(interviewRaw),
            contract = stripHtmlInline(contractRaw),
            comId = comId,
            jnfId = jnfId,
            yop = yop,
            hasComDoc = hasErpDownloadLink(view2Html),
            hasPptDoc = hasErpDownloadLink(view3Html),
            hasJnfDoc = hasErpDownloadLink(view1Html),
        )
    }

    data class CategorizedCompanies(
        val unappliedOpen: List<CompanyRole>,
        val applied: List<CompanyRole>,
        val unappliedClosed: List<CompanyRole>,
    )

    fun categorizeCompanies(companies: List<CompanyRole>): CategorizedCompanies {
        val unappliedOpen = mutableListOf<CompanyRole>()
        val applied = mutableListOf<CompanyRole>()
        val unappliedClosed = mutableListOf<CompanyRole>()
        for (row in companies) {
            when {
                row.applied -> applied.add(row)
                row.isOpen -> unappliedOpen.add(row)
                else -> unappliedClosed.add(row)
            }
        }
        unappliedOpen.sortWith(compareBy<CompanyRole> { it.secondsRemaining ?: 1_000_000_000L }.thenBy { it.n })
        return CategorizedCompanies(unappliedOpen, applied, unappliedClosed)
    }

    fun parseNoticeRow(index: Int, cells: List<String>): PlacementNotice {
        val padded = cells.toMutableList()
        while (padded.size < 8) padded.add("")

        val id = stripHtmlInline(padded[0])
        val type = stripHtmlInline(padded[1]).uppercase(Locale.US)
        val category = stripHtmlInline(padded[2])
        val company = stripHtmlInline(padded[3])
        val noticeHtml = padded[4]
        val by = stripHtmlInline(padded[5])
        val whenText = stripHtmlInline(padded[6])
        val viewHtml = padded[7]

        val rawTitle = rawNoticeTextFromHtml(extractAttr(noticeHtml, "title")).trim()
        val rawInner = rawNoticeTextFromHtml(noticeHtml).trim()
        val titleNewlines = rawTitle.count { it == '\n' }
        val innerNewlines = rawInner.count { it == '\n' }

        val chosen = when {
            titleNewlines > innerNewlines -> rawTitle
            rawInner.length > rawTitle.length -> rawInner
            else -> rawTitle.ifEmpty { rawInner }
        }
        val bodyText = prettifyNoticeText(chosen)

        val tpNoticeCall = TP_NOTICE_CALL_RE.find(viewHtml)
        val legacyAttachCall = LEGACY_NOTICE_CALL_RE.find(viewHtml)
        val viewNoticeCall = VIEW_NOTICE_CALL_RE.find(noticeHtml) ?: VIEW_NOTICE_CALL_RE.find(viewHtml)
        val hasAttachment = hasErpDownloadLink(viewHtml)
        val resolvedId = tpNoticeCall?.groupValues?.getOrNull(2)?.takeIf { it.isNotEmpty() }
            ?: legacyAttachCall?.groupValues?.getOrNull(1)?.takeIf { it.isNotEmpty() }
            ?: viewNoticeCall?.groupValues?.getOrNull(2)?.takeIf { it.isNotEmpty() }
            ?: id
        val attachmentYear = tpNoticeCall?.groupValues?.getOrNull(1)?.takeIf { it.isNotEmpty() }
            ?: legacyAttachCall?.groupValues?.getOrNull(2)?.takeIf { it.isNotEmpty() }
            ?: viewNoticeCall?.groupValues?.getOrNull(1)?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_YOP

        val preview = if (bodyText.length > 200) "${bodyText.take(200)}..." else bodyText

        return PlacementNotice(
            n = index,
            id = resolvedId.ifEmpty { id },
            type = type,
            category = category.ifEmpty { "General" },
            subject = category.ifEmpty { "General" },
            company = company.ifEmpty { "CDC General" },
            notice = bodyText,
            preview = preview,
            by = by,
            whenText = whenText,
            hasAttachment = hasAttachment,
            attachmentYear = attachmentYear,
        )
    }

    fun noticeContentFingerprint(notice: PlacementNotice): String {
        val payload = "${notice.company.trim().lowercase(Locale.US)}|" +
            "${notice.category.trim().lowercase(Locale.US)}|" +
            "${notice.whenText.trim()}|" +
            notice.notice.trim().take(160)
        return "fp:${sha256Hex(payload).take(24)}"
    }

    fun noticeDedupKey(notice: PlacementNotice): String {
        val cleanId = notice.id.trim()
        return if (cleanId.isNotEmpty()) cleanId else noticeContentFingerprint(notice)
    }

    fun noticeDedupKeys(notice: PlacementNotice): List<String> =
        listOf(noticeDedupKey(notice))

    private fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(input.toByteArray(Charsets.UTF_8))
        val hexChars = "0123456789abcdef"
        val out = CharArray(digest.size * 2)
        for (i in digest.indices) {
            val v = digest[i].toInt() and 0xFF
            out[i * 2] = hexChars[v ushr 4]
            out[i * 2 + 1] = hexChars[v and 0x0F]
        }
        return String(out)
    }

    private fun extractAppliedCv(page: String): CvNumber? {
        for (pattern in APPLIED_CV_PATTERNS) {
            val m = pattern.find(page) ?: continue
            val n = m.groupValues[1].toIntOrNull()
            if (n == 1 || n == 2 || n == 3) return n
        }
        return null
    }

    fun prettifyErpRichText(input: String): String {
        if (input.isEmpty()) return ""
        var text = decodeHtmlEntities(input)
            .replace("\uFFFD", " — ")
            .replace(DOUBLE_QUOTES_RE, "\"$1\"")
            .replace("''", "'")
            .replace("\r\n", "\n")
            .replace("\r", "\n")

        text = text.replace(BULLET_SOLID_RE, "\n• ")
        text = text.replace(BULLET_HOLLOW_RE, "\n  ◦ ")

        if (STAR_LIST_DETECT_RE.findAll(text).count() >= 2) {
            text = text.replace(STAR_LIST_PUNCT_RE, "$1\n• ")
            text = text.replace(STAR_LIST_INLINE_RE, "\n• ")
        }

        if (text.contains(" | ")) {
            val parts = text.split(PIPE_SPLIT_RE).map { it.trim() }.filter { it.isNotEmpty() }
            text = parts.joinToString("\n• ")
            if (text.contains("\n• ")) text = "• $text"
        }

        return text.split('\n')
            .map { it.replace(HORIZ_WS_RE, " ").trimEnd() }
            .joinToString("\n")
            .replace(MULTI_NL_RE, "\n\n")
            .trim()
    }

    fun formatCtcBreakupText(input: String): String {
        val base = prettifyErpRichText(input)
        if (base.isEmpty() || base.contains('\n')) return base

        val commaParts = base.split(COMMA_KV_RE)
        if (commaParts.size >= 2) {
            return commaParts.joinToString("\n") { "• ${it.trim()}" }
        }

        val runOn = base.replace(RUN_ON_CTC_RE, "$1\n• ")
        if (runOn.contains("\n• ")) return "• ${runOn.trim()}"
        return base
    }

    fun parseJnfMoreDetHtml(page: String): JnfMoreDetResult {
        if (page.isEmpty() ||
            ERR_500_RE.containsMatchIn(page) ||
            ERR_FORBIDDEN_RE.containsMatchIn(page)
        ) {
            return JnfMoreDetResult()
        }

        val jobProfile = linkedMapOf<String, String>()
        var jobDescription = ""
        val compensationDetails = linkedMapOf<String, String>()
        val eligibilityDetails = linkedMapOf<String, String>()
        val selectionDetails = linkedMapOf<String, String>()

        val profileMatch = MOREDET_PROFILE_RE.find(page)
        if (profileMatch != null) {
            val ths = TH_CELL_RE.findAll(profileMatch.groupValues[1])
                .map { stripHtmlInline(it.groupValues[1]).trimEnd(':').trim() }
                .toList()
            val tds = TD_CELL_RE.findAll(profileMatch.groupValues[1])
                .map { stripHtmlInline(it.groupValues[1]).trim() }
                .toList()
            for (i in 0 until minOf(ths.size, tds.size)) {
                if (ths[i].isNotEmpty() && tds[i].isNotEmpty()) {
                    jobProfile[ths[i]] = tds[i]
                }
            }
        }

        val jdBlockMatch = MOREDET_JD_RE.find(page)
        if (jdBlockMatch != null) {
            jobDescription = prettifyErpRichText(stripHtml(jdBlockMatch.groupValues[1]))
        }

        val otherSplitIdx = OTHER_DETAILS_H4_RE.find(page)?.range?.first ?: -1
        val selectionSplitIdx = SELECTION_DETAILS_H4_RE.find(page)?.range?.first ?: -1
        val startIdx = if (otherSplitIdx >= 0) otherSplitIdx else 0
        val upperSection = if (selectionSplitIdx >= 0 && selectionSplitIdx > startIdx) {
            page.substring(startIdx, selectionSplitIdx)
        } else {
            page.substring(startIdx)
        }
        val selectionSection = if (selectionSplitIdx >= 0) page.substring(selectionSplitIdx) else ""

        fun extractBootstrapPairs(chunk: String): List<Pair<String, String>> {
            if (chunk.isEmpty()) return emptyList()
            val doc = Jsoup.parseBodyFragment(chunk)
            val nodes = doc.select("[class*=col-xs-], [class*=col-sm-], [class*=col-md-]")
            val pairs = mutableListOf<Pair<String, String>>()
            var i = 0
            while (i + 1 < nodes.size) {
                val rawLabel = nodes[i].text().replace(MULTI_WS_RE, " ").replace(TRAILING_COLON_RE, "").trim()
                val rawVal = stripHtml(nodes[i + 1].html()).trim()
                if (rawLabel.isNotEmpty() && rawLabel.length <= 90) {
                    pairs.add(rawLabel to rawVal)
                }
                i += 2
            }
            return pairs
        }

        fun cleanLabelName(raw: String): String = raw
            .replace(IF_ANY_RE, "")
            .replace(PROVIDE_DETAILS_RE, "")
            .trim()

        fun isMeaningfulValue(value: String): Boolean {
            val clean = value.trim()
            if (clean.isEmpty()) return false
            return !MEANINGLESS_VAL_RE.matches(clean)
        }

        val rawUpperPairs = extractBootstrapPairs(upperSection)
        var i = 0
        while (i < rawUpperPairs.size) {
            val (origLabel, origVal) = rawUpperPairs[i]
            if (!isMeaningfulValue(origVal)) {
                i++
                continue
            }

            if (CGPA_Q_RE.matches(origLabel)) {
                val next = rawUpperPairs.getOrNull(i + 1)
                if (next != null && IF_YES_CGPA_RE.containsMatchIn(next.first)) {
                    val minCgpa = next.second.trim()
                    eligibilityDetails["CGPA Criteria"] =
                        if (origVal.trim().equals("yes", ignoreCase = true) && isMeaningfulValue(minCgpa)) {
                            "Yes (Minimum CGPA: $minCgpa)"
                        } else origVal.trim()
                    i += 2
                    continue
                }
                eligibilityDetails["CGPA Criteria"] = origVal.trim()
                i++
                continue
            }

            if (PWD_Q_RE.containsMatchIn(origLabel)) {
                val next = rawUpperPairs.getOrNull(i + 1)
                if (next != null && IF_NO_PWD_RE.containsMatchIn(next.first)) {
                    val note = next.second.trim()
                    eligibilityDetails["Open to PwD / DAP"] =
                        if (origVal.trim().equals("no", ignoreCase = true) && isMeaningfulValue(note)) {
                            "No (${prettifyErpRichText(note)})"
                        } else origVal.trim()
                    i += 2
                    continue
                }
                eligibilityDetails["Open to PwD / DAP"] = origVal.trim()
                i++
                continue
            }

            if (BONDS_Q_RE.matches(origLabel)) {
                val durPair = rawUpperPairs.getOrNull(i + 1)
                val amtPair = rawUpperPairs.getOrNull(i + 2)
                if (durPair != null &&
                    BOND_DURATION_RE.matches(durPair.first) &&
                    amtPair != null &&
                    BOND_AMOUNT_LABEL_RE.matches(amtPair.first)
                ) {
                    val extras = mutableListOf<String>()
                    if (isMeaningfulValue(durPair.second) && durPair.second.trim() != "0") {
                        extras.add("Duration: ${durPair.second.trim()}")
                    }
                    if (isMeaningfulValue(amtPair.second) && amtPair.second.trim() != "0") {
                        extras.add("Amount: ${amtPair.second.trim()}")
                    }
                    val bondSummary = if (extras.isNotEmpty()) {
                        "${origVal.trim()} (${extras.joinToString(", ")})"
                    } else origVal.trim()
                    eligibilityDetails["Bond / Service Contract"] = bondSummary
                    i += 3
                    continue
                }
            }

            if (IF_YES_NO_RE.containsMatchIn(origLabel)) {
                i++
                continue
            }

            val label = cleanLabelName(origLabel)
            when {
                COMP_KEY_RE.containsMatchIn(origLabel) -> {
                    if (!(origVal.trim() == "0" && origLabel.contains("bonus", ignoreCase = true))) {
                        compensationDetails[label] = if (origLabel.contains("breakup", ignoreCase = true)) {
                            formatCtcBreakupText(origVal)
                        } else prettifyErpRichText(origVal)
                    }
                }
                ELIG_KEY_RE.containsMatchIn(origLabel) -> {
                    if (!(origVal.trim() == "0" && BOND_AMOUNT_CONTAINS_RE.containsMatchIn(origLabel))) {
                        eligibilityDetails[label] = prettifyErpRichText(origVal)
                    }
                }
                else -> {
                    eligibilityDetails[label] = prettifyErpRichText(origVal)
                }
            }
            i++
        }

        val rawSelectionPairs = extractBootstrapPairs(selectionSection)
        var s = 0
        while (s < rawSelectionPairs.size) {
            val (origLabel, origVal) = rawSelectionPairs[s]
            if (!isMeaningfulValue(origVal) || IF_YES_MODE_RE.matches(origLabel)) {
                s++
                continue
            }
            val next = rawSelectionPairs.getOrNull(s + 1)
            if (next != null && IF_YES_MODE_RE.matches(next.first)) {
                val modeVal = next.second.trim()
                selectionDetails[cleanLabelName(origLabel)] =
                    if (origVal.trim().equals("yes", ignoreCase = true) && isMeaningfulValue(modeVal)) {
                        "Yes (${modeVal})"
                    } else origVal.trim()
                s += 2
                continue
            }
            selectionDetails[cleanLabelName(origLabel)] = prettifyErpRichText(origVal)
            s++
        }

        return JnfMoreDetResult(
            jobProfile = jobProfile,
            jobDescription = jobDescription,
            compensationDetails = compensationDetails,
            eligibilityDetails = eligibilityDetails,
            selectionDetails = selectionDetails,
        )
    }

    fun parseComViewHtml(page: String): Map<String, String> {
        val details = linkedMapOf<String, String>()
        if (page.isEmpty()) return details
        for (trMatch in TR_RE.findAll(page)) {
            val rawCells = TDH_RE.findAll(trMatch.groupValues[1])
                .map { it.groupValues[1] }
                .toList()
            if (rawCells.size != 2) continue
            val label = stripHtmlInline(rawCells[0]).trimEnd(':').trim()
            var value = stripHtml(rawCells[1]).trim()
            if (label.isEmpty() || value.isEmpty() || label.length > 50 ||
                COMPANY_DETAILS_HEADER_RE.matches(label)
            ) continue
            if (label.equals("website", ignoreCase = true)) {
                value = value.replace(DOUBLE_HTTP_RE, "$1")
            }
            details[label] = value
        }
        return details
    }

    fun parseJnfHtml(page: String, comId: String = "", jnfId: String = ""): JnfDetails {
        val appliedCv = extractAppliedCv(page)
        val canCancel = page.contains("TPStudenApply.jsp?mode=cancel") || page.contains("mode=cancel")
        val availableCvs = listOf(1, 2, 3).filter { page.contains("ApplyCV$it") }

        val moreDetCall = JNF_MORE_DET_CALL_RE.find(page)
        val moreDetailsParams = moreDetCall?.let {
            MoreDetailsParams(
                year = it.groupValues[1].trim(),
                rollno = it.groupValues[2].trim(),
                comId = it.groupValues[3].trim(),
                jnfId = it.groupValues[4].trim(),
            )
        }

        val fields = linkedMapOf<String, String>()
        val longBlocks = mutableListOf<String>()
        val allowedDepartments = mutableListOf<String>()
        var inAllowedDepartments = false
        var pendingHeaders: List<String>? = null
        var nextSingleCellIsJd = false

        for (trMatch in TR_RE.findAll(page)) {
            val trHtml = trMatch.groupValues[1]
            if (TABLE_TAG_RE.containsMatchIn(trHtml)) continue

            val thCells = TH_CELL_RE.findAll(trHtml)
                .map { stripHtmlInline(it.groupValues[1]) }
                .toList()
            if (thCells.size >= 2) {
                pendingHeaders = thCells
                continue
            }

            val rawCells = TDH_RE.findAll(trHtml)
                .map { stripHtml(it.groupValues[1]) }
                .toList()
            if (pendingHeaders != null && rawCells.size == pendingHeaders.size) {
                for (i in pendingHeaders.indices) {
                    val k = pendingHeaders[i].trimEnd(':').trim()
                    val v = rawCells[i].trim()
                    if (k.isNotEmpty() && v.isNotEmpty()) fields[k] = v
                }
                pendingHeaders = null
                continue
            }
            pendingHeaders = null

            val cells = rawCells.filter { it.isNotEmpty() }
            if (cells.isEmpty()) continue

            if (cells.size == 1) {
                val text = cells[0].trim()
                if (ALLOWED_DEPTS_RE.matches(text)) {
                    inAllowedDepartments = true
                    nextSingleCellIsJd = false
                    continue
                }
                if (VIEW_MORE_DETAILS_RE.matches(text) || CLICK_MORE_DETAILS_RE.containsMatchIn(text)) {
                    nextSingleCellIsJd = false
                    continue
                }
                if (JOB_DESC_LABEL_RE.matches(text)) {
                    nextSingleCellIsJd = true
                    continue
                }
                if (inAllowedDepartments) {
                    if (text.isNotEmpty() && !text.contains("Notification Form More Details", ignoreCase = true)) {
                        allowedDepartments.add(text)
                    }
                    continue
                }
                if (nextSingleCellIsJd || text.length > 80) {
                    if (!COMPANY_PREFIX_RE.containsMatchIn(text) &&
                        !VIEW_APPLIED_RESUME_RE.containsMatchIn(text) &&
                        !ERR_FORBIDDEN_RE.containsMatchIn(text)
                    ) {
                        longBlocks.add(prettifyErpRichText(text))
                    }
                    nextSingleCellIsJd = false
                }
                continue
            }

            if (cells.size == 2 && !inAllowedDepartments) {
                val label = cells[0].trimEnd(':').trim()
                val value = cells[1].trim()
                if (label.isNotEmpty() && value.isNotEmpty() && label.length <= 65) {
                    fields[label] = value
                    if (value.length > 80) longBlocks.add("$label: $value")
                }
            }
        }

        val cleanFull = stripHtml(page)
        val noiseMarkers = listOf("function TP", "window.open(", "document.getElementById", "xmlhttp", "ApplyCV1", "TPStudenApply.jsp")
        val filteredLines = cleanFull.split('\n').filter { line -> noiseMarkers.none { line.contains(it) } }
        val summaryText = if (longBlocks.isNotEmpty()) {
            longBlocks.joinToString("\n\n")
        } else {
            filteredLines.take(60).joinToString("\n")
        }

        return JnfDetails(
            comId = comId,
            jnfId = jnfId,
            appliedCv = appliedCv,
            isApplied = appliedCv != null || canCancel,
            canCancel = canCancel,
            availableCvs = availableCvs,
            fields = fields,
            moreDetailsParams = moreDetailsParams,
            allowedDepartments = allowedDepartments,
            jdText = summaryText.take(6000),
            rawText = filteredLines.joinToString("\n").take(8000),
        )
    }
}
