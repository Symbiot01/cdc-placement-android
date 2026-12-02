package `in`.ewrpkgp.cdc

import `in`.ewrpkgp.cdc.data.erp.ErpClient
import `in`.ewrpkgp.cdc.data.erp.ErpCookieJar
import `in`.ewrpkgp.cdc.data.model.ErpStage
import `in`.ewrpkgp.cdc.data.model.LoginProfile
import `in`.ewrpkgp.cdc.data.model.SecuritySlot
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class ErpClientFlowTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        runCatching { server.shutdown() }
    }

    @Test
    fun fullLoginAndLoadCompaniesAndNotices() = runTest {
        val base = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    path.startsWith("/IIT_ERP3/logout.htm") -> MockResponse()
                        .setResponseCode(302)
                        .addHeader("Location", "$base/SSOAdministration/login.htm")
                        .setBody("")
                    path.startsWith("/IIT_ERP3/home.htm") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("<html><body>Welcome 22NA30028</body></html>")
                    path.startsWith("/IIT_ERP3/showmenu.htm") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""<form><input type="hidden" name="ssoToken" value="tok_abc_123" /></form>""")
                    path.startsWith("/IIT_ERP3/") -> MockResponse()
                        .setResponseCode(302)
                        .addHeader("Location", "$base/SSOAdministration/login.htm?requestedUrl=$base/IIT_ERP3/home.htm")
                    path.startsWith("/SSOAdministration/login.htm") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Set-Cookie", "JSESSIONID=sso123; Path=/SSOAdministration")
                        .setBody("<html><form id='loginform'></form></html>")
                    path.startsWith("/SSOAdministration/getSecurityQues.htm") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("What is your pet name?")
                    path.startsWith("/SSOAdministration/getEmilOTP.htm") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"msg":"OTP sent to your registered email."}""")
                    path.startsWith("/SSOAdministration/auth.htm") -> MockResponse()
                        .setResponseCode(302)
                        .addHeader("Set-Cookie", "JSESSIONID=erp123; Path=/IIT_ERP3")
                        .addHeader("Location", "$base/IIT_ERP3/home.htm")
                    path.startsWith("/TrainingPlacementSSO/TPStudent.jsp") -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Set-Cookie", "JSESSIONID=tp123; Path=/TrainingPlacementSSO")
                        .setBody("<html><body>TPStudentResume('22NA30028', '1')</body></html>")
                    path.startsWith("/TrainingPlacementSSO/Notice.jsp") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("<html><body>Notice board</body></html>")
                    path.contains("jqqueryid=37") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """<rows><row id="0"><cell><![CDATA[<a title="ACME" onclick='TPComView("2026-2027","10");'>ACME</a>]]></cell><cell></cell><cell></cell><cell><![CDATA[<a title="SDE" onclick='TPJNFView("5","10","2026-2027");'>SDE</a>]]></cell><cell></cell><cell>2500000</cell><cell>INR</cell><cell></cell><cell>N</cell><cell>2026-01-01 09:00</cell><cell>2027-12-31 23:59</cell><cell></cell><cell>No</cell></row></rows>"""
                        )
                    path.contains("jqqueryid=54") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """<rows><row id="0"><cell>501</cell><cell>PLACEMENT</cell><cell>Shortlist</cell><cell>ACME</cell><cell>Shortlist released</cell><cell>CDC</cell><cell>2026-11-14 10:00</cell><cell></cell></row></rows>"""
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val client = ErpClient(
            cookieJar = ErpCookieJar(secureStorage = null),
            baseUrl = base,
            strictHostEnforcement = false,
        )
        val profile = LoginProfile(
            rollno = "22NA30028",
            password = "secret",
            slots = listOf(SecuritySlot("What is your pet name?", "Fluffy", true)),
        )

        val otpRes = client.sendOtp(profile)
        assertEquals("22NA30028", otpRes.rollno)
        assertEquals(ErpStage.OTP_SENT, client.getSessionState().stage)

        val loginRes = client.verifyOtpAndOpenCdc(profile, "123456")
        assertEquals(ErpStage.AUTHENTICATED, client.getSessionState().stage)
        assertEquals(1, loginRes.companies.size)
        assertEquals("ACME", loginRes.companies[0].company)
        assertEquals(1, loginRes.notices.size)
        assertEquals("501", loginRes.notices[0].id)
    }

    @Test
    fun releaseServerSession_clearsAuthOnlyAfterLogoutSucceeds() = runTest {
        val client = authenticateClient()
        assertEquals(ErpStage.AUTHENTICATED, client.getSessionState().stage)

        assertTrue(client.releaseServerSession())
        assertEquals(ErpStage.UNINITIALIZED, client.getSessionState().stage)
    }

    @Test
    fun releaseServerSession_keepsAuthWhenLogoutCannotReachErp() = runTest {
        val client = authenticateClient()
        assertEquals(ErpStage.AUTHENTICATED, client.getSessionState().stage)
        server.shutdown()

        assertFalse(client.releaseServerSession())
        assertEquals(ErpStage.AUTHENTICATED, client.getSessionState().stage)
    }

    private suspend fun authenticateClient(): ErpClient {
        val base = server.url("/").toString().trimEnd('/')
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.startsWith("/IIT_ERP3/logout.htm")) {
                    return MockResponse()
                        .setResponseCode(302)
                        .addHeader("Location", "$base/SSOAdministration/login.htm")
                        .setBody("")
                }
                return when {
                    path.startsWith("/IIT_ERP3/home.htm") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("<html><body>Welcome 22NA30028</body></html>")
                    path.startsWith("/IIT_ERP3/showmenu.htm") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""<form><input type="hidden" name="ssoToken" value="tok_abc_123" /></form>""")
                    path.startsWith("/IIT_ERP3/") -> MockResponse()
                        .setResponseCode(302)
                        .addHeader("Location", "$base/SSOAdministration/login.htm?requestedUrl=$base/IIT_ERP3/home.htm")
                    path.startsWith("/SSOAdministration/login.htm") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("<html><form id='loginform'></form></html>")
                    path.startsWith("/SSOAdministration/getSecurityQues.htm") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("What is your pet name?")
                    path.startsWith("/SSOAdministration/getEmilOTP.htm") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("""{"msg":"OTP sent to your registered email."}""")
                    path.startsWith("/SSOAdministration/auth.htm") -> MockResponse()
                        .setResponseCode(302)
                        .addHeader("Location", "$base/IIT_ERP3/home.htm")
                    path.startsWith("/TrainingPlacementSSO/TPStudent.jsp") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("<html><body>TPStudentResume('22NA30028', '1')</body></html>")
                    path.startsWith("/TrainingPlacementSSO/Notice.jsp") -> MockResponse()
                        .setResponseCode(200)
                        .setBody("<html><body>Notice board</body></html>")
                    path.contains("jqqueryid=37") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """<rows><row id="0"><cell><![CDATA[<a title="ACME" onclick='TPComView("2026-2027","10");'>ACME</a>]]></cell><cell></cell><cell></cell><cell><![CDATA[<a title="SDE" onclick='TPJNFView("5","10","2026-2027");'>SDE</a>]]></cell><cell></cell><cell>2500000</cell><cell>INR</cell><cell></cell><cell>N</cell><cell>2026-01-01 09:00</cell><cell>2027-12-31 23:59</cell><cell></cell><cell>No</cell></row></rows>"""
                        )
                    path.contains("jqqueryid=54") -> MockResponse()
                        .setResponseCode(200)
                        .setBody(
                            """<rows><row id="0"><cell>501</cell><cell>PLACEMENT</cell><cell>Shortlist</cell><cell>ACME</cell><cell>Shortlist released</cell><cell>CDC</cell><cell>2026-11-14 10:00</cell><cell></cell></row></rows>"""
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        val client = ErpClient(
            cookieJar = ErpCookieJar(secureStorage = null),
            baseUrl = base,
            strictHostEnforcement = false,
        )
        val profile = LoginProfile(
            rollno = "22NA30028",
            password = "secret",
            slots = listOf(SecuritySlot("What is your pet name?", "Fluffy", true)),
        )
        client.sendOtp(profile)
        client.verifyOtpAndOpenCdc(profile, "123456")
        return client
    }

    @Test
    fun strictHostEnforcement_blocksNonErpHost() = runTest {
        val client = ErpClient(
            cookieJar = ErpCookieJar(secureStorage = null),
            baseUrl = "https://evil.example.com",
            strictHostEnforcement = true,
        )
        var threwSecurity = false
        try {
            client.fetchCompanies()
        } catch (_: SecurityException) {
            threwSecurity = true
        }
        assertTrue(threwSecurity)
    }
}
