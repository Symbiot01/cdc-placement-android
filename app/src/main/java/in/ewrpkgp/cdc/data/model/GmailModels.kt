package `in`.ewrpkgp.cdc.data.model

import kotlinx.serialization.Serializable

@Serializable
data class GmailOtpAccount(
    val enabled: Boolean = false,
    val email: String = "",
)

data class OtpCandidateMessage(
    val id: String,
    val internalDateMs: Long,
    val text: String,
)
