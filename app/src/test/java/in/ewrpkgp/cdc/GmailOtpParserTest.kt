package `in`.ewrpkgp.cdc

import `in`.ewrpkgp.cdc.data.gmail.GmailOtpClient
import `in`.ewrpkgp.cdc.data.model.OtpCandidateMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GmailOtpParserTest {

    @Test
    fun extractsOtpWithErpContextOnly() {
        assertEquals(
            "482910",
            GmailOtpClient.extractErpOtp("IIT Kharagpur ERP Login Verification: Your OTP is 482910. Valid for 5 minutes."),
        )
        assertEquals(
            "910234",
            GmailOtpClient.extractErpOtp("910234 is your one-time password for IITKGP SSO."),
        )
        assertNull(
            GmailOtpClient.extractErpOtp("Your bank OTP is 123456. Do not share."),
        )
    }

    @Test
    fun picksNewestUnexcludedOtp() {
        val candidates = listOf(
            OtpCandidateMessage(id = "old", internalDateMs = 1000L, text = "IITKGP ERP OTP: 111111"),
            OtpCandidateMessage(id = "used", internalDateMs = 2000L, text = "IITKGP ERP OTP: 222222"),
            OtpCandidateMessage(id = "fresh", internalDateMs = 3000L, text = "IITKGP ERP OTP: 333333"),
        )
        val picked = GmailOtpClient.pickErpOtpMatch(
            candidates = candidates,
            notBeforeMs = 1500L,
            excludedIds = setOf("used"),
        )
        assertEquals("fresh" to "333333", picked)
    }
}
