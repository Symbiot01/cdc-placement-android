package `in`.ewrpkgp.cdc

import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.model.DeadlineUrgency
import `in`.ewrpkgp.cdc.data.model.SecurityAnswerDecision
import `in`.ewrpkgp.cdc.data.model.SecuritySlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class ErpParsersTest {

    @Test
    fun decideSecurityAnswer_handlesAllCases() {
        val baseSlots = listOf(
            SecuritySlot(question = "What is your mother's maiden name?", answer = "Alpha", use = true),
            SecuritySlot(question = "What was your first school?", answer = "Beta", use = false),
            SecuritySlot(question = "What is your favourite sport?", answer = "", use = true),
        )

        assertEquals(
            SecurityAnswerDecision.Fill("Alpha"),
            ErpParsers.decideSecurityAnswer("What is your mother's maiden name?", baseSlots),
        )
        assertEquals(
            SecurityAnswerDecision.Retry,
            ErpParsers.decideSecurityAnswer("What was your first school?", baseSlots),
        )
        assertEquals(
            SecurityAnswerDecision.Missing,
            ErpParsers.decideSecurityAnswer("What is your favourite sport?", baseSlots),
        )
        assertEquals(
            SecurityAnswerDecision.NoneUsable,
            ErpParsers.decideSecurityAnswer(
                "Any question",
                listOf(
                    SecuritySlot("Q1", "", true),
                    SecuritySlot("Q2", "Ans", false),
                ),
            ),
        )
    }

    @Test
    fun parseJqgridXml_andCompanyRow() {
        val xml = """
            <rows>
              <page>1</page>
              <row id="0">
                <cell><![CDATA[<a title="HILABS" onclick='TPComView("2026-2027","197");'>HILABS</a>]]></cell>
                <cell><![CDATA[]]></cell>
                <cell><![CDATA[]]></cell>
                <cell><![CDATA[<a title="AI Engineer" onclick='TPJNFView("2","197","2026-2027");'>AI Engineer</a>]]></cell>
                <cell><![CDATA[]]></cell>
                <cell><![CDATA[32 LPA]]></cell>
                <cell><![CDATA[INR]]></cell>
                <cell><![CDATA[]]></cell>
                <cell><![CDATA[Y]]></cell>
                <cell><![CDATA[2026-10-27 08:00]]></cell>
                <cell><![CDATA[2026-10-28 14:00]]></cell>
                <cell><![CDATA[Shortlisted]]></cell>
                <cell><![CDATA[No Bond]]></cell>
              </row>
            </rows>
        """.trimIndent()

        val rows = ErpParsers.parseJqgridXml(xml)
        assertEquals(1, rows.size)
        val parsed = ErpParsers.parseCompanyRow(1, rows[0], LocalDateTime.of(2026, 10, 27, 12, 0))
        assertEquals("HILABS", parsed.company)
        assertEquals("AI Engineer", parsed.role)
        assertEquals("197", parsed.comId)
        assertEquals("2", parsed.jnfId)
        assertTrue(parsed.applied)
        assertTrue(parsed.isOpen)
    }

    @Test
    fun prettifyNoticeText_andSplitGluedUrl() {
        val raw =
            "The Pre-Placement Talk for Deloitte US-India, will be held on 27th October 2026 from 6:00 PM.Join link: https://deloitte.zoom.us/j/93492406162?pwd=abc.Note: Attendance is compulsory.POC: Neev (+91 9001346350)CDC, IIT Kharagpur"
        val pretty = ErpParsers.prettifyNoticeText(raw)
        assertTrue(pretty.contains("Join link:"))
        assertTrue(pretty.contains("https://deloitte.zoom.us/j/93492406162?pwd=abc"))
        assertTrue(pretty.contains("\nNote:"))
        assertTrue(pretty.contains("\nPOC:"))
        assertTrue(pretty.contains("\nCDC, IIT Kharagpur"))

        val (gleUrl, gleTail) = ErpParsers.splitGluedUrl("https://forms.gle/fA5w7bkMxYGXCeG19All")
        assertEquals("https://forms.gle/fA5w7bkMxYGXCeG19", gleUrl)
        assertEquals("\nAll", gleTail)

        val (meetUrl, _) = ErpParsers.splitGluedUrl("https://meet.google.com/abc-defg-hijPlease")
        assertEquals("https://meet.google.com/abc-defg-hij", meetUrl)
    }

    @Test
    fun parseJnfAndMoreDet_andComView() {
        val realJnfPage = """
            <table>
              <tr><th>Designation</th><th>Job Location</th><th>CTC (in Lakh)</th></tr>
              <tr><td>AI Scientist</td><td>Bengaluru</td><td>2459400 (INR)</td></tr>
              <tr><td>Job Description</td></tr>
              <tr><td>Work on Physical AI robotics &#9679; Foundation models &#9675; Reinforcement learning control loops.</td></tr>
              <tr><td>View More Details</td></tr>
              <tr><td><a href="javascript:void(0);" onclick="jnfMoreDet('2026-2027', '22NA30028', '506', '1')">Click Here for more details</a></td></tr>
              <tr><td>Allowed Departments and degrees</td></tr>
              <tr><td>CS - Computer Science and Engineering (B.Tech 4Y)</td></tr>
              <tr><td>NA - Ocean Engineering and Naval Architecture (M.Tech Dual 5Y)</td></tr>
            </table>
        """.trimIndent()

        val parsed = ErpParsers.parseJnfHtml(realJnfPage, "506", "1")
        assertEquals("AI Scientist", parsed.fields["Designation"])
        assertEquals("Bengaluru", parsed.fields["Job Location"])
        assertEquals("506", parsed.moreDetailsParams?.comId)
        assertEquals("1", parsed.moreDetailsParams?.jnfId)
        assertTrue(parsed.jdText.contains("• Foundation models"))
        assertTrue(parsed.jdText.contains("◦ Reinforcement learning"))
        assertFalse(parsed.jdText.contains("Ocean Engineering"))
        assertEquals(2, parsed.allowedDepartments.size)

        val moreDetHtml = """
            <h4>Job Profile</h4>
            <table>
              <thead><tr><th>Form Type</th><th>Designation</th></tr></thead>
              <tbody><tr><td>PLACEMENT</td><td>SDE I</td></tr></tbody>
            </table>
            <h4>Other Details</h4>
            <div class="row">
              <div class="col-xs-3"><div>Base Salary :</div></div>
              <div class="col-xs-3"><div><b>4800000</b></div></div>
              <div class="col-xs-3"><div>Is there a CGPA Criteria? :</div></div>
              <div class="col-xs-3"><div><b>Yes</b></div></div>
              <div class="col-xs-3"><div>If Yes, minimum CGPA required :</div></div>
              <div class="col-xs-3"><div><b>6.5</b></div></div>
            </div>
            <h4>Selection Details</h4>
            <div class="row">
              <div class="col-xs-3"><div>Written Test :</div></div>
              <div class="col-xs-3"><div><b>Yes</b></div></div>
              <div class="col-xs-3"><div>If Yes, Mode :</div></div>
              <div class="col-xs-3"><div><b>Online</b></div></div>
            </div>
        """.trimIndent()
        val more = ErpParsers.parseJnfMoreDetHtml(moreDetHtml)
        assertEquals("SDE I", more.jobProfile["Designation"])
        assertEquals("4800000", more.compensationDetails["Base Salary"])
        assertEquals("Yes (Minimum CGPA: 6.5)", more.eligibilityDetails["CGPA Criteria"])
        assertEquals("Yes (Online)", more.selectionDetails["Written Test"])
    }

    @Test
    fun formatCtc_andDeadlineClassification_andNoticeMatch() {
        val inr = ErpParsers.formatCtcDisplay("2459400", "INR")
        assertEquals("₹24.59 LPA", inr.primary)
        assertEquals(2459400L, inr.inrSortValue)

        val meta = ErpParsers.classifyDeadline(
            "2026-10-27 08:00",
            "2026-10-27 13:30",
            LocalDateTime.of(2026, 10, 27, 12, 0),
        )
        assertTrue(meta.isOpen)
        assertEquals(DeadlineUrgency.CRITICAL, meta.urgency)

        assertTrue(ErpParsers.doesNoticeMatchCompany("Airbus", "Airbus India Private Limited"))
        assertFalse(ErpParsers.doesNoticeMatchCompany("CDC General", "Airbus India"))

        val companies = (1..300).map { i ->
            `in`.ewrpkgp.cdc.data.model.CompanyRole(
                n = i,
                key = "${i}_1",
                company = if (i == 1) "Airbus India Private Limited" else "Company $i Technologies Pvt Ltd",
                role = "Engineer",
                ctc = "2000000",
                currency = "INR",
                applied = (i == 1),
                status = if (i == 1) "Y" else "",
                deadlineStart = "",
                deadline = "",
                isOpen = true,
                secondsRemaining = 3600L,
                deadlineIso = null,
                urgency = DeadlineUrgency.OPEN,
                deadlineBadge = "1d left",
                interviewStatus = "",
                contract = "",
                comId = "$i",
                jnfId = "1",
                yop = "2026-2027",
                hasComDoc = false,
                hasPptDoc = false,
                hasJnfDoc = false,
            )
        }
        val notices = (1..150).map { i ->
            `in`.ewrpkgp.cdc.data.model.PlacementNotice(
                n = i,
                id = "$i",
                type = "PLACEMENT",
                category = "Shortlist",
                subject = "Shortlist",
                company = if (i <= 2) "Airbus" else "OtherCorp $i",
                notice = "Notice $i",
                preview = "Notice $i",
                by = "CDC",
                whenText = "",
                hasAttachment = false,
                attachmentYear = "2026-2027",
            )
        }
        val startNs = System.nanoTime()
        val hits = ErpParsers.computeNoticeHitsByRoleKey(companies, notices)
        val matched = ErpParsers.computeMatchedAppliedByNoticeId(notices, companies)
        val elapsedMs = (System.nanoTime() - startNs) / 1_000_000L
        assertEquals(2, hits["1_1"])
        assertEquals("1_1", matched["1"]?.key)
        assertTrue("Expected < 250ms, got ${elapsedMs}ms", elapsedMs < 250)
    }

    @Test
    fun noticeRecencyWindow_allowsOnlyLast30Minutes() {
        // 2026-11-14 21:30:00 IST
        val nowMs = java.time.LocalDateTime.of(2026, 11, 14, 21, 30, 0)
            .atZone(ErpParsers.ERP_ZONE)
            .toInstant()
            .toEpochMilli()

        assertTrue(ErpParsers.isNoticeWithinRecentWindow("14-11-2026 21:30", nowMs))
        assertTrue(ErpParsers.isNoticeWithinRecentWindow("14-11-2026 21:00", nowMs))
        assertTrue(ErpParsers.isNoticeWithinRecentWindow("2026-11-14 21:15:30", nowMs))
        assertFalse(ErpParsers.isNoticeWithinRecentWindow("14-11-2026 20:59", nowMs))
        assertFalse(ErpParsers.isNoticeWithinRecentWindow("14-11-2026 15:00", nowMs))
        assertFalse(ErpParsers.isNoticeWithinRecentWindow("", nowMs))
        assertFalse(ErpParsers.isNoticeWithinRecentWindow("invalid date", nowMs))
    }
}
