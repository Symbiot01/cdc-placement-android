package `in`.ewrpkgp.cdc.data.model

import kotlinx.serialization.Serializable

typealias CvNumber = Int // 1, 2, or 3

@Serializable
data class SecuritySlot(
    val question: String = "",
    val answer: String = "",
    val use: Boolean = true,
)

@Serializable
data class LoginProfile(
    val rollno: String = "",
    val password: String = "",
    val slots: List<SecuritySlot> = listOf(SecuritySlot(), SecuritySlot(), SecuritySlot()),
) {
    fun hasUsableCredentials(): Boolean =
        rollno.isNotBlank() &&
            password.isNotBlank() &&
            slots.any { it.use && it.question.isNotBlank() && it.answer.isNotBlank() }
}

sealed interface SecurityAnswerDecision {
    data class Fill(val answer: String) : SecurityAnswerDecision
    data object Retry : SecurityAnswerDecision
    data object Missing : SecurityAnswerDecision
    data object NoneUsable : SecurityAnswerDecision
    data object Unknown : SecurityAnswerDecision
}

enum class DeadlineUrgency {
    UPCOMING,
    CLOSED,
    CRITICAL,
    SOON,
    OPEN,
    UNKNOWN,
}

data class DeadlineMeta(
    val isOpen: Boolean,
    val secondsRemaining: Long?,
    val deadlineIso: String?,
    val urgency: DeadlineUrgency,
    val badge: String,
)

data class CompanyRole(
    val n: Int,
    val key: String,
    val company: String,
    val role: String,
    val ctc: String,
    val currency: String,
    val applied: Boolean,
    val status: String,
    val appliedCv: CvNumber? = null,
    val switchedFrom: CvNumber? = null,
    val deadlineStart: String,
    val deadline: String,
    val isOpen: Boolean,
    val secondsRemaining: Long?,
    val deadlineIso: String?,
    val urgency: DeadlineUrgency,
    val deadlineBadge: String,
    val interviewStatus: String,
    val contract: String,
    val comId: String,
    val jnfId: String,
    val yop: String,
    val hasComDoc: Boolean,
    val hasPptDoc: Boolean,
    val hasJnfDoc: Boolean,
)

data class PlacementNotice(
    val n: Int,
    val id: String,
    val type: String,
    val category: String,
    val subject: String,
    val company: String,
    val notice: String,
    val preview: String,
    val by: String,
    val whenText: String,
    val hasAttachment: Boolean,
    val attachmentYear: String,
)

data class MoreDetailsParams(
    val year: String,
    val rollno: String,
    val comId: String,
    val jnfId: String,
)

data class JnfMoreDetResult(
    val jobProfile: Map<String, String> = emptyMap(),
    val jobDescription: String = "",
    val compensationDetails: Map<String, String> = emptyMap(),
    val eligibilityDetails: Map<String, String> = emptyMap(),
    val selectionDetails: Map<String, String> = emptyMap(),
)

data class JnfDetails(
    val comId: String,
    val jnfId: String,
    val appliedCv: CvNumber?,
    val isApplied: Boolean,
    val canCancel: Boolean,
    val availableCvs: List<CvNumber>,
    val fields: Map<String, String>,
    val moreDetailsParams: MoreDetailsParams? = null,
    val compensationDetails: Map<String, String>? = null,
    val eligibilityDetails: Map<String, String>? = null,
    val selectionDetails: Map<String, String>? = null,
    val companyDetails: Map<String, String>? = null,
    val allowedDepartments: List<String> = emptyList(),
    val jdText: String = "",
    val rawText: String = "",
)

data class FormattedCtc(
    val primary: String,
    val secondary: String,
    val inrSortValue: Long,
)

enum class ErpStage {
    UNINITIALIZED,
    OTP_SENT,
    AUTHENTICATED,
}

enum class ErpAttachmentKind {
    NOTICE,
    JNF,
    COM,
    PPT,
    GUID,
    CV,
}

data class ErpAttachmentRequest(
    val kind: ErpAttachmentKind,
    val title: String,
    val subtitle: String? = null,
    val filenameStem: String,
    val year: String? = null,
    val id: String? = null,
    val comId: String? = null,
    val jnfId: String? = null,
    val cv: CvNumber? = null,
)

enum class PreviewKind {
    PDF,
    IMAGE,
    DOWNLOAD,
}

data class ResolvedErpAttachment(
    val bytes: ByteArray,
    val mimeType: String,
    val extension: String,
    val previewKind: PreviewKind,
    val byteLength: Int,
    val filename: String,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ResolvedErpAttachment) return false
        return filename == other.filename &&
            byteLength == other.byteLength &&
            extension == other.extension &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + filename.hashCode()
        return result
    }
}
