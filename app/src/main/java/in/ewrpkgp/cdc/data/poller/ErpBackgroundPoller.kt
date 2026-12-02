package `in`.ewrpkgp.cdc.data.poller

import `in`.ewrpkgp.cdc.data.erp.ErpClient
import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.gmail.GmailAuthException
import `in`.ewrpkgp.cdc.data.gmail.GmailAuthManager
import `in`.ewrpkgp.cdc.data.gmail.GmailOtpClient
import `in`.ewrpkgp.cdc.data.model.ErpStage
import `in`.ewrpkgp.cdc.data.model.LoginProfile
import `in`.ewrpkgp.cdc.data.model.PlacementNotice
import `in`.ewrpkgp.cdc.data.notifications.NoticeAlertSink
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext

data class PollExecutionResult(
    val status: String,
    val totalNotices: Int = 0,
    val newNotices: Int = 0,
    val seeded: Boolean = false,
    val reloggedIn: Boolean = false,
    val loggedOutAfter: Boolean = false,
    val skippedReason: String? = null,
)

interface PollerStateStore {
    fun loadBackgroundSyncEnabled(): Boolean
    fun loadLoginProfile(): LoginProfile
    fun isNoticePollerSeeded(): Boolean
    fun loadNotifiedNoticeIds(): Set<String>
    fun markNoticesNotified(ids: Collection<String>, markSeeded: Boolean = true)
    fun claimUnnotifiedNoticeKeys(
        keys: Collection<String>,
        nowMs: Long = System.currentTimeMillis(),
        markSeeded: Boolean = true,
    ): Set<String> {
        val clean = keys.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val known = loadNotifiedNoticeIds()
        val claimed = clean.filter { it !in known }.toSet()
        if (claimed.isNotEmpty() || markSeeded) {
            markNoticesNotified(clean, markSeeded = markSeeded)
        }
        return claimed
    }
    fun saveLastPollStatus(epochMs: Long, summary: String)
    fun loadLastAuthAlertEpochMs(): Long
    fun saveLastAuthAlertEpochMs(epochMs: Long)
}

interface ErpSessionAdapter {
    fun isAuthenticated(): Boolean
    suspend fun keepaliveAndFetchNotices(): List<PlacementNotice>?
    suspend fun tryResumeAndFetchNotices(expectedRollno: String): List<PlacementNotice>?
    suspend fun loginWithGmailOtp(profile: LoginProfile): List<PlacementNotice>
    suspend fun logout()
}

class LiveErpSessionAdapter(
    private val erpClient: ErpClient,
    private val gmailAuthManager: GmailAuthManager,
    private val gmailOtpClient: GmailOtpClient,
) : ErpSessionAdapter {

    override fun isAuthenticated(): Boolean =
        erpClient.getSessionState().stage == ErpStage.AUTHENTICATED

    override suspend fun keepaliveAndFetchNotices(): List<PlacementNotice>? {
        return try {
            erpClient.keepalive()
            erpClient.fetchNotices(100, true)
        } catch (_: Throwable) {
            null
        }
    }

    override suspend fun tryResumeAndFetchNotices(expectedRollno: String): List<PlacementNotice>? {
        val resumed = erpClient.tryResumeSession(expectedRollno) ?: return null
        return resumed.notices
    }

    override suspend fun loginWithGmailOtp(profile: LoginProfile): List<PlacementNotice> {
        val accessToken = gmailAuthManager.obtainFreshAccessToken()
        val baselineIds = runCatching {
            gmailOtpClient.snapshotRecentOtpMessageIds(accessToken)
        }.getOrDefault(emptySet())

        val sendStartedMs = System.currentTimeMillis()
        erpClient.sendOtp(profile)
        val otp = gmailOtpClient.pollForErpOtp(
            accessToken = accessToken,
            notBeforeMs = sendStartedMs - 15_000L,
            excludeMessageIds = baselineIds,
            timeoutMs = 55_000L,
        )
        val result = erpClient.verifyOtpAndOpenCdc(profile, otp)
        return result.notices
    }

    override suspend fun logout() {
        if (!erpClient.releaseServerSession()) {
            throw IllegalStateException("ERP session is still active")
        }
    }
}

/**
 * Single-flight background ERP notice poller.
 *
 * Strategy:
 * 1. Reuse any warm session or log in via password + security question + Gmail Auto-OTP.
 * 2. On first boot (not yet seeded), mark all existing historical notices as seen without firing
 *    notifications so the phone doesn't get flooded with ~100 old alerts.
 * 3. On subsequent runs, atomically claim brand-new notice dedup keys first and fire Android
 *    notifications strictly for newly claimed recent notices so concurrent runs never duplicate alerts.
 * 4. When `logoutAfterCheck` is true (background 15-min runs), cleanly log out of ERP
 *    immediately after checking & posting notifications so ERP never holds a conflicting
 *    session that blocks laptop/browser logins.
 */
class ErpBackgroundPoller(
    private val storage: PollerStateStore,
    private val adapter: ErpSessionAdapter,
    private val alertSink: NoticeAlertSink,
    private val sessionMutex: Mutex,
    private val canAutoLoginWithGmail: () -> Boolean,
) {
    suspend fun pollOnce(
        forceSeedOnly: Boolean = false,
        logoutAfterCheck: Boolean = true,
        nowMs: Long = System.currentTimeMillis(),
    ): PollExecutionResult {
        if (!storage.loadBackgroundSyncEnabled()) {
            return PollExecutionResult(status = "Paused by user", skippedReason = "disabled")
        }

        if (!sessionMutex.tryLock()) {
            return PollExecutionResult(status = "Skipped (sync already in progress)", skippedReason = "busy")
        }

        var touchedErpSession = false
        var loggedOut = false

        try {
            val profile = storage.loadLoginProfile()
            var reloggedIn = false
            var notices: List<PlacementNotice>? = null

            // Step 1: Reuse warm session if one already exists
            if (adapter.isAuthenticated()) {
                touchedErpSession = true
                notices = adapter.keepaliveAndFetchNotices()
            }
            if (notices == null) {
                notices = adapter.tryResumeAndFetchNotices(profile.rollno)
                if (notices != null) touchedErpSession = true
            }

            // Step 2: Session not active -> full login via Gmail Auto-OTP if configured
            val fetchedNotices: List<PlacementNotice> = notices ?: run {
                if (!profile.hasUsableCredentials()) {
                    val msg = "Save ERP login to enable 15-min background check."
                    storage.saveLastPollStatus(nowMs, msg)
                    return PollExecutionResult(status = msg, skippedReason = "no_credentials")
                }
                if (!canAutoLoginWithGmail()) {
                    val msg = "Connect Gmail Auto-OTP for unattended 15-min checks."
                    storage.saveLastPollStatus(nowMs, msg)
                    maybeNotifyAuthAttention(
                        nowMs,
                        "Open app to sign in, or connect Gmail Auto-OTP for automatic 15-min notice checks.",
                    )
                    return PollExecutionResult(status = msg, skippedReason = "no_gmail_auto_otp")
                }

                try {
                    reloggedIn = true
                    touchedErpSession = true
                    adapter.loginWithGmailOtp(profile)
                } catch (authErr: GmailAuthException) {
                    val msg = "Gmail Auto-OTP needs re-approval."
                    storage.saveLastPollStatus(nowMs, msg)
                    maybeNotifyAuthAttention(
                        nowMs,
                        authErr.message ?: "Reconnect Gmail in Edit login for background OTP.",
                    )
                    return PollExecutionResult(status = msg, skippedReason = "gmail_auth_error")
                }
            }

            val total = fetchedNotices.size
            val noticesWithKeys = fetchedNotices.map { it to ErpParsers.noticeDedupKey(it) }
            // Step 3: Cold-start baseline seed vs atomic new-notice claim
            if (!storage.isNoticePollerSeeded() || forceSeedOnly) {
                storage.claimUnnotifiedNoticeKeys(
                    keys = noticesWithKeys.map { it.second },
                    nowMs = nowMs,
                    markSeeded = true,
                )
                if (logoutAfterCheck && touchedErpSession) {
                    loggedOut = withContext(NonCancellable) {
                        runCatching { adapter.logout() }.isSuccess
                    }
                }
                val summary = buildString {
                    append(if (reloggedIn) "Signed in & seeded $total notices" else "Seeded $total notices")
                    if (loggedOut) append(" · Logged out")
                }
                storage.saveLastPollStatus(nowMs, summary)
                return PollExecutionResult(
                    status = summary,
                    totalNotices = total,
                    newNotices = 0,
                    seeded = true,
                    reloggedIn = reloggedIn,
                    loggedOutAfter = loggedOut,
                )
            }

            val newlyClaimedKeys = storage.claimUnnotifiedNoticeKeys(
                keys = noticesWithKeys.map { it.second },
                nowMs = nowMs,
                markSeeded = true,
            )
            val seenInBatch = HashSet<String>(newlyClaimedKeys.size)
            val fresh = noticesWithKeys.mapNotNull { (notice, key) ->
                if (key in newlyClaimedKeys && seenInBatch.add(key)) notice else null
            }
            val recentFresh = fresh.filter {
                ErpParsers.isNoticeWithinRecentWindow(it.whenText, nowMs)
            }

            if (recentFresh.isNotEmpty()) {
                alertSink.notifyNewNotices(recentFresh)
            }

            // Step 4: Logout after background check & notification so no dangling ERP session remains
            if (logoutAfterCheck && touchedErpSession) {
                loggedOut = withContext(NonCancellable) {
                    runCatching { adapter.logout() }.isSuccess
                }
            }

            val summary = buildString {
                append(if (reloggedIn) "Checked" else "Checked")
                append(" · ")
                append(
                    if (recentFresh.isEmpty()) "No new notices ($total)"
                    else "${recentFresh.size} new notice${if (recentFresh.size > 1) "s" else ""}"
                )
                if (loggedOut) append(" · Logged out")
            }
            storage.saveLastPollStatus(nowMs, summary)
            return PollExecutionResult(
                status = summary,
                totalNotices = total,
                newNotices = recentFresh.size,
                seeded = false,
                reloggedIn = reloggedIn,
                loggedOutAfter = loggedOut,
            )
        } catch (err: Throwable) {
            if (logoutAfterCheck && touchedErpSession) {
                withContext(NonCancellable) { runCatching { adapter.logout() } }
            }
            val errMsg = "Poll failed: ${(err.message ?: "Network error").take(90)}"
            storage.saveLastPollStatus(nowMs, errMsg)
            return PollExecutionResult(status = errMsg, skippedReason = "error")
        } finally {
            sessionMutex.unlock()
        }
    }

    private fun maybeNotifyAuthAttention(nowMs: Long, reason: String) {
        val lastAlert = storage.loadLastAuthAlertEpochMs()
        if (lastAlert == 0L || nowMs - lastAlert >= 6L * 3600_000L) {
            alertSink.notifyAuthAttentionNeeded(reason)
            storage.saveLastAuthAlertEpochMs(nowMs)
        }
    }
}
