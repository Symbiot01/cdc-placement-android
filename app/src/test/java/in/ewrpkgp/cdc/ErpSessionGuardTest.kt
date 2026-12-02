package `in`.ewrpkgp.cdc

import `in`.ewrpkgp.cdc.data.erp.ErpFailureCode
import `in`.ewrpkgp.cdc.data.erp.ErpSessionGuard
import `in`.ewrpkgp.cdc.data.erp.RecoveryAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ErpSessionGuardTest {

    @Test
    fun identifiesAuthLandingUrls() {
        assertTrue(ErpSessionGuard.isAuthLandingUrl("https://erp.iitkgp.ac.in/SSOAdministration/login.htm?requestedUrl=foo"))
        assertTrue(ErpSessionGuard.isAuthLandingUrl("https://erp.iitkgp.ac.in/SSOAdministration/auth.htm"))
        assertFalse(ErpSessionGuard.isAuthLandingUrl("https://erp.iitkgp.ac.in/TrainingPlacementSSO/TPStudent.jsp"))
    }

    @Test
    fun distinguishesWorkspaceHtmlFromLoginShell() {
        val loginShell = """<html><body><form id="loginform"><input name="password"/><input name="email_otp"/>TPStudent.jsp</form></body></html>"""
        assertFalse(ErpSessionGuard.isStudentWorkspaceHtml(loginShell))

        val workspace = """<html><body><script>TPStudentResume('22NA30028', '1');</script></body></html>"""
        assertTrue(ErpSessionGuard.isStudentWorkspaceHtml(workspace))
    }

    @Test
    fun classifiesSessionConflictAndOtpInvalid() {
        val conflict = ErpSessionGuard.classifyErpError(IllegalStateException("User already logged in from another browser"))
        assertEquals(ErpFailureCode.SESSION_CONFLICT, conflict.code)
        assertEquals(RecoveryAction.CLEAN_LOGIN, conflict.action)

        val invalidOtp = ErpSessionGuard.classifyErpError(IllegalStateException("Invalid OTP entered"))
        assertEquals(ErpFailureCode.OTP_INVALID, invalidOtp.code)
        assertEquals(RecoveryAction.RESEND_OTP, invalidOtp.action)
    }
}
