package `in`.ewrpkgp.cdc

import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.model.LoginProfile
import `in`.ewrpkgp.cdc.data.model.PlacementNotice
import `in`.ewrpkgp.cdc.data.model.SecuritySlot
import `in`.ewrpkgp.cdc.data.notifications.NoticeAlertSink
import `in`.ewrpkgp.cdc.data.poller.ErpBackgroundPoller
import `in`.ewrpkgp.cdc.data.poller.ErpSessionAdapter
import `in`.ewrpkgp.cdc.data.poller.PollerStateStore
import `in`.ewrpkgp.cdc.data.security.AtomicNoticeLedger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.test.runTest
import java.util.Collections
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.format.DateTimeFormatter

class ErpBackgroundPollerTest {

    private class FakeStore(
        var enabled: Boolean = true,
        var profile: LoginProfile = LoginProfile(
            rollno = "22NA30028",
            password = "secret",
            slots = listOf(SecuritySlot("Q1?", "A1", true)),
        ),
    ) : PollerStateStore {
        var seeded = false
        val notified = linkedSetOf<String>()
        var lastPollSummary = ""
        var lastPollEpoch = 0L
        var lastAuthAlertMs = 0L

        override fun loadBackgroundSyncEnabled() = enabled
        override fun loadLoginProfile() = profile
        override fun isNoticePollerSeeded() = seeded
        override fun loadNotifiedNoticeIds() = notified.toSet()
        override fun markNoticesNotified(ids: Collection<String>, markSeeded: Boolean) {
            notified.addAll(ids)
            if (markSeeded) seeded = true
        }
        override fun saveLastPollStatus(epochMs: Long, summary: String) {
            lastPollEpoch = epochMs
            lastPollSummary = summary
        }
        override fun loadLastAuthAlertEpochMs() = lastAuthAlertMs
        override fun saveLastAuthAlertEpochMs(epochMs: Long) {
            lastAuthAlertMs = epochMs
        }
    }

    private class FakeSink(var canNotify: Boolean = true) : NoticeAlertSink {
        val alertedBatches = mutableListOf<List<PlacementNotice>>()
        val authAlerts = mutableListOf<String>()

        override fun canPostNotifications() = canNotify
        override fun notifyNewNotices(notices: List<PlacementNotice>): Int {
            alertedBatches.add(notices)
            return notices.size
        }
        override fun notifyAuthAttentionNeeded(reason: String) {
            authAlerts.add(reason)
        }
    }

    private val pollNowMs = 1_794_669_000_000L // 2026-11-14T15:10:00Z = 20:40 IST
    private val erpFmt = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm")

    private fun notice(
        id: String,
        company: String = "ACME",
        ageMinutes: Long = 5L,
    ): PlacementNotice {
        val whenStr = Instant.ofEpochMilli(pollNowMs - ageMinutes * 60_000L)
            .atZone(ErpParsers.ERP_ZONE)
            .format(erpFmt)
        return PlacementNotice(
            n = 1,
            id = id,
            type = "PLACEMENT",
            category = "Shortlist",
            subject = "Shortlist",
            company = company,
            notice = "Notice $id body",
            preview = "Notice $id body",
            by = "CDC",
            whenText = whenStr,
            hasAttachment = false,
            attachmentYear = "2026-2027",
        )
    }

    @Test
    fun coldStartSeedsWithoutSpamming_thenNotifiesOnlyNewNotices_andLogsOutInBackground() = runTest {
        val store = FakeStore()
        val sink = FakeSink()
        var currentNotices = listOf(notice("101"), notice("102"))
        var gmailLogins = 0
        var logoutCalls = 0
        var activeSession = false

        val adapter = object : ErpSessionAdapter {
            override fun isAuthenticated() = activeSession
            override suspend fun keepaliveAndFetchNotices() = if (activeSession) currentNotices else null
            override suspend fun tryResumeAndFetchNotices(expectedRollno: String) =
                if (activeSession) currentNotices else null
            override suspend fun loginWithGmailOtp(profile: LoginProfile): List<PlacementNotice> {
                gmailLogins++
                activeSession = true
                return currentNotices
            }
            override suspend fun logout() {
                logoutCalls++
                activeSession = false
            }
        }

        val poller = ErpBackgroundPoller(store, adapter, sink, Mutex()) { true }

        // 1. Cold start in background -> logs in, seeds 101, 102 with 0 notifications, and logs out
        val first = poller.pollOnce(logoutAfterCheck = true, nowMs = pollNowMs)
        assertTrue(first.seeded)
        assertTrue(first.loggedOutAfter)
        assertEquals(0, first.newNotices)
        assertEquals(0, sink.alertedBatches.size)
        assertEquals(1, gmailLogins)
        assertEquals(1, logoutCalls)
        assertFalse(activeSession)
        assertEquals(setOf("101", "102"), store.notified)

        // 2. Background poll -> 103 (5 mins old) alerts, 104 (45 mins old) is skipped from notifications
        currentNotices = listOf(
            notice("103", "Google", ageMinutes = 5),
            notice("104", "OldCorp", ageMinutes = 45),
            notice("102"),
            notice("101"),
        )
        val second = poller.pollOnce(logoutAfterCheck = true, nowMs = pollNowMs + 60_000L)
        assertFalse(second.seeded)
        assertTrue(second.loggedOutAfter)
        assertEquals(1, second.newNotices)
        assertEquals(1, sink.alertedBatches.size)
        assertEquals(listOf("103"), sink.alertedBatches[0].map { it.id })
        assertTrue(store.notified.containsAll(listOf("101", "102", "103", "104")))
        assertEquals(2, gmailLogins)
        assertEquals(2, logoutCalls)
        assertFalse(activeSession)

        // 3. Repeat poll -> idempotent, 0 notifications, logs out
        val third = poller.pollOnce(logoutAfterCheck = true, nowMs = pollNowMs + 120_000L)
        assertEquals(0, third.newNotices)
        assertEquals(1, sink.alertedBatches.size)
        assertEquals(3, logoutCalls)
        assertFalse(activeSession)
    }

    @Test
    fun foregroundCheck_keepsSessionAliveWhenLogoutAfterCheckIsFalse() = runTest {
        val store = FakeStore().apply {
            seeded = true
            notified.add("100")
        }
        val sink = FakeSink()
        var logoutCalls = 0
        val adapter = object : ErpSessionAdapter {
            override fun isAuthenticated() = true
            override suspend fun keepaliveAndFetchNotices() = listOf(notice("105", "QuantBox"), notice("100"))
            override suspend fun tryResumeAndFetchNotices(expectedRollno: String): List<PlacementNotice>? = null
            override suspend fun loginWithGmailOtp(profile: LoginProfile) = emptyList<PlacementNotice>()
            override suspend fun logout() {
                logoutCalls++
            }
        }

        val poller = ErpBackgroundPoller(store, adapter, sink, Mutex()) { true }
        val res = poller.pollOnce(logoutAfterCheck = false, nowMs = pollNowMs)

        assertFalse(res.loggedOutAfter)
        assertEquals(0, logoutCalls)
        assertEquals(1, res.newNotices)
        assertEquals(listOf("105"), sink.alertedBatches.single().map { it.id })
    }

    @Test
    fun deadSessionWithoutGmailAutoOtp_throttlesAttentionAlert() = runTest {
        val store = FakeStore()
        val sink = FakeSink()
        val adapter = object : ErpSessionAdapter {
            override fun isAuthenticated() = false
            override suspend fun keepaliveAndFetchNotices(): List<PlacementNotice>? = null
            override suspend fun tryResumeAndFetchNotices(expectedRollno: String): List<PlacementNotice>? = null
            override suspend fun loginWithGmailOtp(profile: LoginProfile) = emptyList<PlacementNotice>()
            override suspend fun logout() = Unit
        }

        val poller = ErpBackgroundPoller(store, adapter, sink, Mutex()) { false }

        val t1 = 10_000_000L
        val r1 = poller.pollOnce(nowMs = t1)
        assertEquals("no_gmail_auto_otp", r1.skippedReason)
        assertEquals(1, sink.authAlerts.size)

        // 15 mins later -> throttled
        val r2 = poller.pollOnce(nowMs = t1 + 15 * 60_000L)
        assertEquals("no_gmail_auto_otp", r2.skippedReason)
        assertEquals(1, sink.authAlerts.size)

        // 7 hours later -> allowed again
        poller.pollOnce(nowMs = t1 + 7 * 3600_000L)
        assertEquals(2, sink.authAlerts.size)
    }

    @Test
    fun skipsWhenMutexHeldByForegroundLogin() = runTest {
        val store = FakeStore()
        val sink = FakeSink()
        val mutex = Mutex()
        mutex.lock()

        val adapter = object : ErpSessionAdapter {
            override fun isAuthenticated() = false
            override suspend fun keepaliveAndFetchNotices(): List<PlacementNotice>? = null
            override suspend fun tryResumeAndFetchNotices(expectedRollno: String): List<PlacementNotice>? = null
            override suspend fun loginWithGmailOtp(profile: LoginProfile) = emptyList<PlacementNotice>()
            override suspend fun logout() = Unit
        }

        val poller = ErpBackgroundPoller(store, adapter, sink, mutex) { true }
        val res = poller.pollOnce()
        assertEquals("busy", res.skippedReason)
        mutex.unlock()
    }

    @Test
    fun concurrentAndRepeatedPolls_neverDuplicateNotifications_andViewNoticeIdsAreStable() = runTest {
        val ledger = AtomicNoticeLedger(initialSeeded = true)
        val store = object : PollerStateStore {
            override fun loadBackgroundSyncEnabled() = true
            override fun loadLoginProfile() = LoginProfile(
                rollno = "22NA30028",
                password = "secret",
                slots = listOf(SecuritySlot("Q1?", "A1", true)),
            )
            override fun isNoticePollerSeeded() = ledger.isSeeded()
            override fun loadNotifiedNoticeIds() = ledger.keys()
            override fun markNoticesNotified(ids: Collection<String>, markSeeded: Boolean) {
                ledger.claimUnnotifiedNoticeKeys(ids, pollNowMs, markSeeded)
            }
            override fun claimUnnotifiedNoticeKeys(
                keys: Collection<String>,
                nowMs: Long,
                markSeeded: Boolean,
            ): Set<String> = ledger.claimUnnotifiedNoticeKeys(keys, nowMs, markSeeded)
            override fun saveLastPollStatus(epochMs: Long, summary: String) = Unit
            override fun loadLastAuthAlertEpochMs() = 0L
            override fun saveLastAuthAlertEpochMs(epochMs: Long) = Unit
        }

        val recentWhen = Instant.ofEpochMilli(pollNowMs - 3L * 60_000L)
            .atZone(ErpParsers.ERP_ZONE)
            .format(erpFmt)

        val viewNoticeParsed = ErpParsers.parseNoticeRow(
            index = 1,
            cells = listOf(
                "", // blank cell[0]
                "PLACEMENT",
                "Shortlist",
                "Stripe",
                """<a href="javascript:void(0)" onclick="ViewNotice('2026-2027', '830')">Interview schedule announced</a>""",
                "CDC",
                recentWhen,
                "", // no TPNotice or NoticeView
            ),
        )
        assertEquals("830", viewNoticeParsed.id)
        assertEquals("2026-2027", viewNoticeParsed.attachmentYear)

        val blankIdNotice = notice(id = "", company = "BlankIdCorp", ageMinutes = 2)
        val batch = listOf(viewNoticeParsed, blankIdNotice)

        val alertedIds = Collections.synchronizedList(mutableListOf<String>())
        val sink = object : NoticeAlertSink {
            override fun canPostNotifications() = true
            override fun notifyNewNotices(notices: List<PlacementNotice>): Int {
                notices.forEach { alertedIds.add(ErpParsers.noticeDedupKey(it)) }
                return notices.size
            }
            override fun notifyAuthAttentionNeeded(reason: String) = Unit
        }

        val adapter = object : ErpSessionAdapter {
            override fun isAuthenticated() = true
            override suspend fun keepaliveAndFetchNotices() = batch
            override suspend fun tryResumeAndFetchNotices(expectedRollno: String) = batch
            override suspend fun loginWithGmailOtp(profile: LoginProfile) = batch
            override suspend fun logout() = Unit
        }

        // Simulate concurrent pollers (each with its own mutex, e.g. foreground + background)
        // racing against the same atomic ledger.
        val results = (1..12).map {
            async(Dispatchers.Default) {
                val poller = ErpBackgroundPoller(store, adapter, sink, Mutex()) { true }
                poller.pollOnce(logoutAfterCheck = false, nowMs = pollNowMs)
            }
        }.awaitAll()

        val totalNewReported = results.sumOf { it.newNotices }
        assertEquals(2, totalNewReported)
        assertEquals(2, alertedIds.size)
        assertEquals(
            setOf("830", ErpParsers.noticeDedupKey(blankIdNotice)),
            alertedIds.toSet(),
        )

        // Subsequent repeated poll with identical ViewNotice + blank-ID notice alerts 0 times.
        val followUpPoller = ErpBackgroundPoller(store, adapter, sink, Mutex()) { true }
        val followUp = followUpPoller.pollOnce(logoutAfterCheck = false, nowMs = pollNowMs + 60_000L)
        assertEquals(0, followUp.newNotices)
        assertEquals(2, alertedIds.size)
    }
}
