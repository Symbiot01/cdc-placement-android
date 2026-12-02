package `in`.ewrpkgp.cdc.data.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class CvDiffSummary(
    val cv1: String = "",
    val cv2: String = "",
    val cv3: String = "",
)

@Serializable
data class CvPdfsPayload(
    val cv1: String,
    val cv2: String,
    val cv3: String,
)

@Serializable
data class RoleMatchInput(
    @SerialName("com_id") val comId: String,
    @SerialName("jnf_id") val jnfId: String,
    val yop: String = "2026-2027",
    val company: String,
    val role: String,
    val ctc: String = "",
    val deadline: String = "",
    @SerialName("jd_text") val jdText: String = "",
    @SerialName("is_open") val isOpen: Boolean = true,
)

@Serializable
data class RoleMatchRecommendation(
    @SerialName("com_id") val comId: String,
    @SerialName("jnf_id") val jnfId: String,
    val key: String = "${comId}_${jnfId}",
    val cv: Int,
    val confidence: Double = 0.85,
    val reason: String = "",
    val cached: Boolean = false,
)

@Serializable
data class CvSetStatusResponse(
    @SerialName("cvset_hash") val cvsetHash: String,
    @SerialName("cv_cached") val cvCached: Boolean,
    @SerialName("session_token") val sessionToken: String? = null,
    @SerialName("cv_diffs") val cvDiffs: CvDiffSummary? = null,
    val recommendations: List<RoleMatchRecommendation> = emptyList(),
)

@Serializable
data class SyncCdcSnapshotRequest(
    @SerialName("cvset_hash") val cvsetHash: String,
    @SerialName("cv_pdfs") val cvPdfs: CvPdfsPayload? = null,
    val roles: List<RoleMatchInput> = emptyList(),
    val notices: List<NoticeSnapshotInput> = emptyList(),
    @SerialName("precompute_matches") val precomputeMatches: Boolean = true,
)

@Serializable
data class NoticeSnapshotInput(
    val id: String,
    val category: String = "General",
    val company: String = "CDC General",
    val notice: String = "",
    val `when`: String = "",
)

@Serializable
data class SyncCdcSnapshotResponse(
    val ok: Boolean,
    @SerialName("cv_cached") val cvCached: Boolean,
    @SerialName("session_token") val sessionToken: String? = null,
    @SerialName("stored_roles") val storedRoles: Int = 0,
    @SerialName("stored_notices") val storedNotices: Int = 0,
    @SerialName("cv_diffs") val cvDiffs: CvDiffSummary? = null,
    val recommendations: List<RoleMatchRecommendation> = emptyList(),
)

@Serializable
data class MatchCvsRequest(
    @SerialName("cvset_hash") val cvsetHash: String,
    @SerialName("cv_pdfs") val cvPdfs: CvPdfsPayload? = null,
    val roles: List<RoleMatchInput>,
)

@Serializable
data class MatchCvsResponse(
    @SerialName("cvset_hash") val cvsetHash: String,
    @SerialName("session_token") val sessionToken: String? = null,
    @SerialName("cv_diffs") val cvDiffs: CvDiffSummary? = null,
    val recommendations: List<RoleMatchRecommendation> = emptyList(),
)

@Serializable
data class LocalAiCacheState(
    @SerialName("cvset_hash") val cvsetHash: String = "",
    @SerialName("server_cv_cached") val serverCvCached: Boolean = false,
    @SerialName("session_token") val sessionToken: String? = null,
    @SerialName("cv_diffs") val cvDiffs: CvDiffSummary? = null,
    val recommendations: Map<String, RoleMatchRecommendation> = emptyMap(),
)
