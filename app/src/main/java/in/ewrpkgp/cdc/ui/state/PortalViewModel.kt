package `in`.ewrpkgp.cdc.ui.state

import android.content.Context
import android.content.Intent
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import `in`.ewrpkgp.cdc.CdcApplication
import `in`.ewrpkgp.cdc.data.erp.ErpClient
import `in`.ewrpkgp.cdc.data.erp.ErpFailureCode
import `in`.ewrpkgp.cdc.data.erp.ErpFailureInfo
import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.erp.ErpSessionException
import `in`.ewrpkgp.cdc.data.erp.ErpSessionGuard
import `in`.ewrpkgp.cdc.data.erp.RecoveryAction
import `in`.ewrpkgp.cdc.data.gmail.GmailAuthException
import `in`.ewrpkgp.cdc.data.gmail.GmailAuthManager
import `in`.ewrpkgp.cdc.data.gmail.GmailOtpClient
import `in`.ewrpkgp.cdc.data.matcher.MatcherApiClient
import `in`.ewrpkgp.cdc.data.model.CompanyRole
import `in`.ewrpkgp.cdc.data.model.CvDiffSummary
import `in`.ewrpkgp.cdc.data.model.CvNumber
import `in`.ewrpkgp.cdc.data.model.CvPdfsPayload
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentRequest
import `in`.ewrpkgp.cdc.data.model.ErpStage
import `in`.ewrpkgp.cdc.data.model.GmailOtpAccount
import `in`.ewrpkgp.cdc.data.model.JnfDetails
import `in`.ewrpkgp.cdc.data.model.LocalAiCacheState
import `in`.ewrpkgp.cdc.data.model.LoginProfile
import `in`.ewrpkgp.cdc.data.model.PlacementNotice
import `in`.ewrpkgp.cdc.data.model.ResolvedErpAttachment
import `in`.ewrpkgp.cdc.data.model.RoleMatchInput
import `in`.ewrpkgp.cdc.data.model.RoleMatchRecommendation
import `in`.ewrpkgp.cdc.data.notifications.AndroidNoticeNotifier
import `in`.ewrpkgp.cdc.data.poller.ErpBackgroundPoller
import `in`.ewrpkgp.cdc.data.poller.ErpSyncScheduler
import `in`.ewrpkgp.cdc.data.security.SecureStorage
import `in`.ewrpkgp.cdc.ui.components.SmartApplyDecision
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger

enum class DashboardTab {
    ROLES,
    NOTICES,
}

enum class OpenSortMode {
    DEADLINE,
    CTC_DESC,
    COMPANY,
}

enum class NoticeQuickFilter {
    ALL,
    UNREAD,
    ATTACHMENTS,
    APPLIED,
}

data class PortalUiState(
    val profile: LoginProfile = LoginProfile(),
    val rememberSecrets: Boolean = true,
    val gmailAccount: GmailOtpAccount = GmailOtpAccount(),
    val gmailClientIdConfigured: Boolean = false,
    val gmailAuthorized: Boolean = false,
    val customGmailClientId: String = "",
    val stage: ErpStage = ErpStage.UNINITIALIZED,
    val resumingSession: Boolean = false,
    val sendingOtp: Boolean = false,
    val readingGmailOtp: Boolean = false,
    val verifyingOtp: Boolean = false,
    val recovering: Boolean = false,
    val isRefreshing: Boolean = false,
    val smartBusy: Boolean = false,
    val aiWarmingUp: Boolean = false,
    val suggestedOtp: String = "",
    val erpFailure: ErpFailureInfo? = null,
    val companies: List<CompanyRole> = emptyList(),
    val notices: List<PlacementNotice> = emptyList(),
    val noticeHitsByKey: Map<String, Int> = emptyMap(),
    val matchedAppliedByNoticeId: Map<String, CompanyRole> = emptyMap(),
    val selectedKeys: Set<String> = emptySet(),
    val readNoticeIds: Set<String> = emptySet(),
    val appliedCvMap: Map<String, Int> = emptyMap(),
    val switchedFromMap: Map<String, Int> = emptyMap(),
    val pendingRoleKeys: Set<String> = emptySet(),
    val serverConsent: Boolean? = null,
    val aiCache: LocalAiCacheState = LocalAiCacheState(),
    val activeTab: DashboardTab = DashboardTab.ROLES,
    val roleSearch: String = "",
    val roleSortMode: OpenSortMode = OpenSortMode.DEADLINE,
    val roleOnlyDocs: Boolean = false,
    val roleOnlyUrgent: Boolean = false,
    val rolesClosedExpanded: Boolean = false,
    val noticeSearch: String = "",
    val noticeFilter: NoticeQuickFilter = NoticeQuickFilter.ALL,
    val expandedNoticeIds: Set<String> = emptySet(),
    val loginModalOpen: Boolean = false,
    val consentModalOpen: Boolean = false,
    val smartReviewOpen: Boolean = false,
    val smartReviewRoles: List<CompanyRole> = emptyList(),
    val smartSubmitting: Boolean = false,
    val jdModalOpen: Boolean = false,
    val activeJdRole: CompanyRole? = null,
    val activeJdDetails: JnfDetails? = null,
    val jdLoading: Boolean = false,
    val jdRecLoading: Boolean = false,
    val attachmentModalOpen: Boolean = false,
    val attachmentRequest: ErpAttachmentRequest? = null,
    val attachmentResolved: ResolvedErpAttachment? = null,
    val attachmentLoading: Boolean = false,
    val attachmentError: String? = null,
    val gmailConnecting: Boolean = false,
    val statusDetail: String = "",
    val backgroundSyncEnabled: Boolean = true,
    val notificationsPermissionGranted: Boolean = false,
    val notifBannerDismissed: Boolean = false,
    val lastSyncedEpochMs: Long = 0L,
    val lastPollEpochMs: Long = 0L,
    val lastPollSummary: String = "",
    val pollingNow: Boolean = false,
) {
    val activeRollno: String
        get() = profile.rollno

    val hasSavedLogin: Boolean
        get() = profile.hasUsableCredentials()

    val gmailAutoReady: Boolean
        get() = gmailAccount.enabled && gmailAccount.email.isNotBlank() && gmailClientIdConfigured && gmailAuthorized

    val unreadNoticeCount: Int
        get() = notices.count { it.id !in readNoticeIds }

    val openRoleCount: Int
        get() = companies.count { !it.applied && it.isOpen }
}

class PortalViewModel(
    private val appContext: Context,
    private val storage: SecureStorage,
    private val erpClient: ErpClient,
    private val gmailOtpClient: GmailOtpClient,
    private val gmailAuthManager: GmailAuthManager,
    private val matcherApi: MatcherApiClient,
    private val noticeNotifier: AndroidNoticeNotifier,
    private val backgroundPoller: ErpBackgroundPoller,
    private val erpSessionMutex: Mutex,
) : ViewModel() {

    private val _uiState = MutableStateFlow(PortalUiState())
    val uiState: StateFlow<PortalUiState> = _uiState.asStateFlow()

    private val _toastMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val toastMessages: SharedFlow<String> = _toastMessages.asSharedFlow()

    private var otpJob: Job? = null
    private var keepaliveJob: Job? = null
    private var hydrateJob: Job? = null
    private var aiSyncJob: Job? = null
    private var aiSyncDeferred: CompletableDeferred<Unit>? = null
    private var pendingConsentAction: (() -> Unit)? = null
    private val sessionGen = AtomicInteger(0)
    private val attachmentGen = AtomicInteger(0)

    private var lastOtpAttemptNotBeforeMs: Long? = null
    private var lastOtpBaselineIds: Set<String> = emptySet()

    @Volatile
    private var userExplicitlyLoggedOut: Boolean = false

    @Volatile
    private var autoLoginAttemptedSinceForeground: Boolean = false

    init {
        initializeAndAttemptResume()
    }

    private fun toast(msg: String) {
        _toastMessages.tryEmit(msg)
    }

    fun showMessage(msg: String) {
        _toastMessages.tryEmit(msg)
    }

    private fun initializeAndAttemptResume() {
        val gen = sessionGen.get()
        _uiState.update { it.copy(resumingSession = true) }

        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    LoadedInitialPrefs(
                        profile = storage.loadLoginProfile(),
                        rememberSecrets = storage.loadRememberSecrets(),
                        gmailAccount = storage.loadGmailAccount(),
                        gmailConfigured = gmailAuthManager.isConfigured(),
                        gmailAuthorized = gmailAuthManager.hasAuthorizedSession(),
                        customClientId = storage.loadCustomGmailClientId(),
                        readNoticeIds = storage.loadReadNoticeIds(),
                        appliedCvMap = storage.loadAppliedCvMap(),
                        switchedFromMap = storage.loadSwitchedFromMap(),
                        serverConsent = storage.loadServerDataConsent(),
                        aiCache = storage.loadAiCache(),
                        bgSyncEnabled = storage.loadBackgroundSyncEnabled(),
                        notifBannerDismissed = storage.isNotifBannerDismissed(),
                        lastPollEpochMs = storage.loadLastPollEpochMs(),
                        lastPollSummary = storage.loadLastPollSummary(),
                    )
                }

                if (gen == sessionGen.get()) {
                    _uiState.update { state ->
                        state.copy(
                            profile = loaded.profile,
                            rememberSecrets = loaded.rememberSecrets,
                            gmailAccount = loaded.gmailAccount,
                            gmailClientIdConfigured = loaded.gmailConfigured,
                            gmailAuthorized = loaded.gmailAuthorized,
                            customGmailClientId = loaded.customClientId,
                            readNoticeIds = loaded.readNoticeIds,
                            appliedCvMap = loaded.appliedCvMap,
                            switchedFromMap = loaded.switchedFromMap,
                            serverConsent = loaded.serverConsent,
                            aiCache = loaded.aiCache,
                            backgroundSyncEnabled = loaded.bgSyncEnabled,
                            notifBannerDismissed = loaded.notifBannerDismissed,
                            lastPollEpochMs = loaded.lastPollEpochMs,
                            lastPollSummary = loaded.lastPollSummary,
                        )
                    }
                    if (loaded.bgSyncEnabled && loaded.profile.hasUsableCredentials()) {
                        ErpSyncScheduler.syncSchedule(appContext, true)
                    }
                }

                val resumed = erpSessionMutex.withLock {
                    erpClient.tryResumeSession(loaded.profile.rollno)
                }
                if (resumed != null && gen == sessionGen.get()) {
                    applyAuthenticatedData(
                        rollno = resumed.rollno,
                        companies = resumed.companies,
                        notices = resumed.notices,
                        notifyIfNew = false,
                    )
                    toast("Resumed CDC session as ${resumed.rollno} (${resumed.companies.size} roles).")
                } else if (gen == sessionGen.get() &&
                    !userExplicitlyLoggedOut &&
                    loaded.profile.hasUsableCredentials()
                ) {
                    val gmailReady = loaded.gmailAccount.enabled &&
                        loaded.gmailAccount.email.isNotBlank() &&
                        loaded.gmailConfigured &&
                        loaded.gmailAuthorized
                    autoLoginAttemptedSinceForeground = true
                    _uiState.update { it.copy(resumingSession = false) }
                    sendOtp(
                        forceManual = !gmailReady,
                        profileOverride = loaded.profile,
                        skipResumeProbe = true,
                    )
                }
            } finally {
                if (gen == sessionGen.get()) {
                    _uiState.update { it.copy(resumingSession = false) }
                }
            }
        }
    }

    private data class LoadedInitialPrefs(
        val profile: LoginProfile,
        val rememberSecrets: Boolean,
        val gmailAccount: GmailOtpAccount,
        val gmailConfigured: Boolean,
        val gmailAuthorized: Boolean,
        val customClientId: String,
        val readNoticeIds: Set<String>,
        val appliedCvMap: Map<String, Int>,
        val switchedFromMap: Map<String, Int>,
        val serverConsent: Boolean?,
        val aiCache: LocalAiCacheState,
        val bgSyncEnabled: Boolean,
        val notifBannerDismissed: Boolean,
        val lastPollEpochMs: Long,
        val lastPollSummary: String,
    )

    private fun isAuthFlowBusy(state: PortalUiState = _uiState.value): Boolean =
        state.resumingSession ||
            state.sendingOtp ||
            state.readingGmailOtp ||
            state.verifyingOtp ||
            state.recovering

    fun onAppBackgrounded() {
        autoLoginAttemptedSinceForeground = false
        keepaliveJob?.cancel()
        (appContext as? CdcApplication)?.scheduleSessionRelease()
    }

    fun onAppForegrounded() {
        (appContext as? CdcApplication)?.cancelSessionRelease()
        refreshPollTelemetry()
        val state = _uiState.value
        if (state.stage == ErpStage.AUTHENTICATED) {
            // If the 15-min background worker logged out while app was backgrounded,
            // quietly transition to uninitialized and auto-login without an error banner.
            if (erpClient.getSessionState().stage != ErpStage.AUTHENTICATED) {
                quietlyResetToUninitialized()
                maybeAutoLoginOnForeground()
                return
            }
            viewModelScope.launch {
                val alive = erpSessionMutex.withLock { erpClient.isSessionAlive() }
                if (!alive && _uiState.value.stage == ErpStage.AUTHENTICATED) {
                    quietlyResetToUninitialized()
                    maybeAutoLoginOnForeground()
                }
            }
        } else if (state.stage == ErpStage.UNINITIALIZED) {
            maybeAutoLoginOnForeground()
        }
    }

    private fun quietlyResetToUninitialized() {
        keepaliveJob?.cancel()
        hydrateJob?.cancel()
        aiSyncJob?.cancel()
        _uiState.update {
            it.copy(
                stage = ErpStage.UNINITIALIZED,
                companies = emptyList(),
                notices = emptyList(),
                noticeHitsByKey = emptyMap(),
                matchedAppliedByNoticeId = emptyMap(),
                selectedKeys = emptySet(),
                suggestedOtp = "",
                erpFailure = null,
                lastSyncedEpochMs = 0L,
                smartReviewOpen = false,
            )
        }
    }

    private fun maybeAutoLoginOnForeground() {
        val state = _uiState.value
        if (userExplicitlyLoggedOut || autoLoginAttemptedSinceForeground) return
        if (!state.hasSavedLogin || state.loginModalOpen || state.erpFailure != null) return
        if (isAuthFlowBusy(state) || state.stage != ErpStage.UNINITIALIZED) return

        autoLoginAttemptedSinceForeground = true
        sendOtp(forceManual = !state.gmailAutoReady)
    }

    private fun refreshPollTelemetry() {
        viewModelScope.launch(Dispatchers.IO) {
            val epoch = storage.loadLastPollEpochMs()
            val summary = storage.loadLastPollSummary()
            _uiState.update { it.copy(lastPollEpochMs = epoch, lastPollSummary = summary) }
        }
    }

    fun updateNotificationPermission(granted: Boolean) {
        _uiState.update { it.copy(notificationsPermissionGranted = granted) }
    }

    fun setBackgroundSyncEnabled(enabled: Boolean) {
        storage.saveBackgroundSyncEnabled(enabled)
        _uiState.update { it.copy(backgroundSyncEnabled = enabled) }
        ErpSyncScheduler.syncSchedule(appContext, enabled && _uiState.value.hasSavedLogin)
        toast(
            if (enabled) "15-min background sync & notice alerts enabled."
            else "15-min background sync paused."
        )
    }

    fun runBackgroundPollNow() {
        if (_uiState.value.pollingNow) return
        viewModelScope.launch {
            _uiState.update { it.copy(pollingNow = true) }
            try {
                val stayLoggedIn = _uiState.value.stage == ErpStage.AUTHENTICATED
                val res = withContext(Dispatchers.IO) {
                    backgroundPoller.pollOnce(logoutAfterCheck = !stayLoggedIn)
                }
                refreshPollTelemetry()
                toast(res.status)
            } finally {
                _uiState.update { it.copy(pollingNow = false) }
            }
        }
    }

    fun dismissNotifBanner() {
        storage.setNotifBannerDismissed(true)
        _uiState.update { it.copy(notifBannerDismissed = true) }
    }

    fun openNoticesFromNotification(noticeId: String?, query: String?) {
        val cleanId = noticeId?.trim().orEmpty()
        if (cleanId.isNotEmpty()) {
            noticeNotifier.cancelNoticeNotification(cleanId)
            viewModelScope.launch(Dispatchers.IO) {
                storage.claimUnnotifiedNoticeKeys(
                    keys = listOf(cleanId),
                    nowMs = System.currentTimeMillis(),
                    markSeeded = true,
                )
            }
        }
        _uiState.update { state ->
            val nextRead = if (cleanId.isNotEmpty()) state.readNoticeIds + cleanId else state.readNoticeIds
            if (nextRead !== state.readNoticeIds) {
                storage.saveReadNoticeIds(nextRead)
            }
            val nextExpanded = if (cleanId.isNotEmpty()) {
                state.expandedNoticeIds + cleanId
            } else {
                state.expandedNoticeIds
            }
            state.copy(
                activeTab = DashboardTab.NOTICES,
                noticeFilter = NoticeQuickFilter.ALL,
                noticeSearch = query.orEmpty(),
                readNoticeIds = nextRead,
                expandedNoticeIds = nextExpanded,
            )
        }
    }

    private fun startKeepaliveLoop() {
        keepaliveJob?.cancel()
        keepaliveJob = viewModelScope.launch {
            while (isActive && _uiState.value.stage == ErpStage.AUTHENTICATED) {
                delay(25 * 60_000L)
                if (_uiState.value.stage != ErpStage.AUTHENTICATED) break
                try {
                    erpSessionMutex.withLock { erpClient.keepalive() }
                } catch (err: Throwable) {
                    val failure = reportErpFailure(err)
                    if (failure.code == ErpFailureCode.AUTH_LANDING) {
                        toast("Your ERP session expired. Sign in again to keep working.")
                    }
                    break
                }
            }
        }
    }

    private fun mergeAppliedCvs(
        rows: List<CompanyRole>,
        cvMap: Map<String, Int>,
        switchedMap: Map<String, Int> = _uiState.value.switchedFromMap,
    ): List<CompanyRole> = rows.map { r ->
        val resolvedCv = if (r.applied) r.appliedCv ?: cvMap[r.key] else null
        val savedPrev = switchedMap[r.key]?.takeIf { it in 1..3 && it != resolvedCv }
        r.copy(
            appliedCv = resolvedCv,
            switchedFrom = if (r.applied) r.switchedFrom ?: savedPrev else null,
        )
    }

    /**
     * Atomically records fetched notices in the persistent timestamp-ordered ledger.
     * Under the silent-in-app policy, opening or using the app never fires OS push alerts;
     * instead, brand-new recent notices are marked seen atomically (preventing background
     * worker races) and surfaced via a concise in-app snackbar when [notifyIfNew] is true.
     */
    private suspend fun reconcileNoticeLedger(
        notices: List<PlacementNotice>,
        notifyIfNew: Boolean,
    ) {
        if (notices.isEmpty()) return
        val recentFreshCount = withContext(Dispatchers.IO) {
            val nowMs = System.currentTimeMillis()
            val keyByNotice = notices.associateWith { ErpParsers.noticeDedupKey(it) }
            if (!storage.isNoticePollerSeeded()) {
                storage.claimUnnotifiedNoticeKeys(
                    keys = keyByNotice.values,
                    nowMs = nowMs,
                    markSeeded = true,
                )
                storage.saveLastPollStatus(nowMs, "Session active · Seeded ${notices.size} notices")
                0
            } else {
                val newlyClaimed = storage.claimUnnotifiedNoticeKeys(
                    keys = keyByNotice.values,
                    nowMs = nowMs,
                    markSeeded = true,
                )
                val fresh = notices.filter { keyByNotice[it] in newlyClaimed }
                val recentFresh = fresh.filter {
                    ErpParsers.isNoticeWithinRecentWindow(it.whenText, nowMs)
                }
                val summary = if (recentFresh.isNotEmpty()) {
                    "Synced · ${recentFresh.size} new notice${if (recentFresh.size > 1) "s" else ""}"
                } else if (fresh.isNotEmpty()) {
                    "Session active · No recent notices (${notices.size})"
                } else {
                    "Session active · No new notices (${notices.size})"
                }
                storage.saveLastPollStatus(nowMs, summary)
                recentFresh.size
            }
        }
        if (notifyIfNew && recentFreshCount > 0) {
            toast("$recentFreshCount new placement notice${if (recentFreshCount > 1) "s" else ""} loaded.")
        }
        refreshPollTelemetry()
    }

    private suspend fun applyAuthenticatedData(
        rollno: String,
        companies: List<CompanyRole>,
        notices: List<PlacementNotice>,
        notifyIfNew: Boolean,
    ) {
        val cvMap = _uiState.value.appliedCvMap
        val switchedMap = _uiState.value.switchedFromMap
        val (merged, hitsByKey, matchedApplied) = withContext(Dispatchers.Default) {
            val m = mergeAppliedCvs(companies, cvMap, switchedMap)
            val hits = ErpParsers.computeNoticeHitsByRoleKey(m, notices)
            val matched = ErpParsers.computeMatchedAppliedByNoticeId(notices, m)
            Triple(m, hits, matched)
        }

        _uiState.update { state ->
            val nextProfile = if (state.profile.rollno.isBlank() && rollno.isNotBlank()) {
                state.profile.copy(rollno = rollno)
            } else state.profile
            state.copy(
                profile = nextProfile,
                stage = ErpStage.AUTHENTICATED,
                suggestedOtp = "",
                erpFailure = null,
                companies = merged,
                notices = notices,
                noticeHitsByKey = hitsByKey,
                matchedAppliedByNoticeId = matchedApplied,
                lastSyncedEpochMs = System.currentTimeMillis(),
                statusDetail = "",
            )
        }
        reconcileNoticeLedger(notices, notifyIfNew = notifyIfNew)
        startKeepaliveLoop()
        hydrateAppliedCvNumbersInBackground(merged, cvMap)
        if (_uiState.value.serverConsent == true) {
            syncToBackendIfConsented(merged, notices)
        }
    }

    private fun hydrateAppliedCvNumbersInBackground(
        rows: List<CompanyRole>,
        currentMap: Map<String, Int>,
    ) {
        hydrateJob?.cancel()
        val missing = rows.filter {
            it.applied && it.appliedCv == null && !currentMap.containsKey(it.key) &&
                it.comId.isNotEmpty() && it.jnfId.isNotEmpty()
        }
        if (missing.isEmpty()) return

        val gen = sessionGen.get()
        hydrateJob = viewModelScope.launch(Dispatchers.IO) {
            val sem = Semaphore(3)
            val pairs = missing.map { r ->
                async {
                    sem.withPermit {
                        if (!isActive || gen != sessionGen.get()) return@async null
                        runCatching {
                            val details = erpClient.fetchJnf(r.comId, r.jnfId, r.yop)
                            details.appliedCv?.let { r.key to it }
                        }.getOrNull()
                    }
                }
            }.awaitAll().filterNotNull()

            if (pairs.isEmpty() || !isActive || gen != sessionGen.get()) return@launch

            val updated = _uiState.value.appliedCvMap.toMutableMap()
            var changed = false
            for ((k, cv) in pairs) {
                if (updated[k] != cv) {
                    updated[k] = cv
                    changed = true
                }
            }
            if (!changed) return@launch

            storage.saveAppliedCvMap(updated)
            val updatedCompanies = withContext(Dispatchers.Default) {
                mergeAppliedCvs(_uiState.value.companies, updated)
            }
            val matchedApplied = withContext(Dispatchers.Default) {
                ErpParsers.computeMatchedAppliedByNoticeId(_uiState.value.notices, updatedCompanies)
            }
            if (gen == sessionGen.get()) {
                _uiState.update { state ->
                    state.copy(
                        appliedCvMap = updated,
                        companies = updatedCompanies,
                        matchedAppliedByNoticeId = matchedApplied,
                    )
                }
            }
        }
    }

    private fun downgradeToLoggedOut(failure: ErpFailureInfo) {
        keepaliveJob?.cancel()
        hydrateJob?.cancel()
        aiSyncJob?.cancel()
        _uiState.update {
            it.copy(
                stage = ErpStage.UNINITIALIZED,
                companies = emptyList(),
                notices = emptyList(),
                noticeHitsByKey = emptyMap(),
                matchedAppliedByNoticeId = emptyMap(),
                selectedKeys = emptySet(),
                suggestedOtp = "",
                erpFailure = failure,
                lastSyncedEpochMs = 0L,
                smartReviewOpen = false,
            )
        }
    }

    private fun reportErpFailure(err: Throwable): ErpFailureInfo {
        val failure = ErpSessionGuard.classifyErpError(err)
        _uiState.update { it.copy(erpFailure = failure) }
        if (failure.code == ErpFailureCode.AUTH_LANDING || failure.code == ErpFailureCode.SESSION_STALE) {
            downgradeToLoggedOut(failure)
        }
        return failure
    }

    fun dismissErpFailure() {
        _uiState.update { it.copy(erpFailure = null) }
    }

    // ---- One-Tap Sign In & OTP Flow ----

    fun sendOtp(
        forceManual: Boolean = false,
        profileOverride: LoginProfile? = null,
        skipResumeProbe: Boolean = false,
    ) {
        val activeProfile = profileOverride ?: _uiState.value.profile
        if (!activeProfile.hasUsableCredentials()) {
            _uiState.update { it.copy(loginModalOpen = true) }
            return
        }

        userExplicitlyLoggedOut = false
        val stateSnapshot = _uiState.value
        val useGmail = !forceManual && stateSnapshot.gmailAutoReady

        otpJob?.cancel()
        val gen = sessionGen.incrementAndGet()
        _uiState.update {
            it.copy(
                sendingOtp = true,
                erpFailure = null,
                statusDetail = if (skipResumeProbe) "Requesting ERP OTP…" else "Checking existing ERP session…",
            )
        }
        otpJob = viewModelScope.launch {
            var otpRequested = false
            try {
                if (!skipResumeProbe && _uiState.value.stage == ErpStage.UNINITIALIZED) {
                    val resumed = erpSessionMutex.withLock {
                        runCatching { erpClient.tryResumeSession(activeProfile.rollno) }.getOrNull()
                    }
                    if (resumed != null && gen == sessionGen.get()) {
                        _uiState.update { it.copy(sendingOtp = false) }
                        applyAuthenticatedData(
                            resumed.rollno,
                            resumed.companies,
                            resumed.notices,
                            notifyIfNew = true,
                        )
                        toast("Already signed in as ${resumed.rollno}. Loaded ${resumed.companies.size} roles.")
                        return@launch
                    }
                }

                var accessToken = ""
                var baselineIds = emptySet<String>()
                if (useGmail) {
                    _uiState.update { it.copy(sendingOtp = true, statusDetail = "Authorizing Gmail Auto-OTP…") }
                    accessToken = gmailAuthManager.obtainFreshAccessToken()
                    baselineIds = runCatching {
                        gmailOtpClient.snapshotRecentOtpMessageIds(accessToken)
                    }.getOrDefault(emptySet())
                }

                _uiState.update { it.copy(sendingOtp = true, statusDetail = "Answering security question & requesting OTP…") }
                val sendStartedMs = System.currentTimeMillis()
                val otpRes = erpSessionMutex.withLock { erpClient.sendOtp(activeProfile) }
                if (gen != sessionGen.get()) return@launch
                otpRequested = true

                val notBeforeMs = sendStartedMs - 15_000L
                lastOtpAttemptNotBeforeMs = notBeforeMs
                lastOtpBaselineIds = baselineIds

                _uiState.update {
                    it.copy(
                        stage = ErpStage.OTP_SENT,
                        sendingOtp = false,
                        statusDetail = if (useGmail) "Waiting for ERP OTP email in ${stateSnapshot.gmailAccount.email}…" else "",
                    )
                }

                if (!useGmail || accessToken.isEmpty()) {
                    toast(otpRes.message.ifEmpty { "OTP requested for ${otpRes.rollno}. Check your email." })
                    return@launch
                }

                _uiState.update { it.copy(readingGmailOtp = true) }
                val otp = gmailOtpClient.pollForErpOtp(
                    accessToken = accessToken,
                    notBeforeMs = notBeforeMs,
                    excludeMessageIds = baselineIds,
                )
                if (gen != sessionGen.get()) return@launch

                _uiState.update { it.copy(suggestedOtp = otp, readingGmailOtp = false) }
                verifyOtpInternal(otp, activeProfile, gen)
            } catch (err: Throwable) {
                if (err is CancellationException) return@launch
                if (err is GmailAuthException) {
                    _uiState.update { it.copy(loginModalOpen = true) }
                    toast(err.message ?: "Reconnect Gmail in Edit login.")
                    return@launch
                }
                val failure = reportErpFailure(err)
                if (!otpRequested && failure.rawMessage.contains("Edit login", ignoreCase = true)) {
                    _uiState.update { it.copy(loginModalOpen = true) }
                }
                if (failure.action == RecoveryAction.NONE) {
                    toast(failure.title)
                }
            } finally {
                if (gen == sessionGen.get()) {
                    _uiState.update {
                        it.copy(sendingOtp = false, readingGmailOtp = false, statusDetail = "")
                    }
                }
            }
        }
    }

    fun recheckGmailOtp() {
        val state = _uiState.value
        if (state.stage != ErpStage.OTP_SENT || !state.gmailAutoReady) return

        otpJob?.cancel()
        val gen = sessionGen.incrementAndGet()
        otpJob = viewModelScope.launch {
            try {
                _uiState.update {
                    it.copy(readingGmailOtp = true, statusDetail = "Re-checking Gmail for OTP…")
                }
                val accessToken = gmailAuthManager.obtainFreshAccessToken()
                val otp = gmailOtpClient.pollForErpOtp(
                    accessToken = accessToken,
                    notBeforeMs = lastOtpAttemptNotBeforeMs ?: (System.currentTimeMillis() - 5 * 60_000L),
                    excludeMessageIds = lastOtpBaselineIds,
                    timeoutMs = 30_000L,
                )
                if (gen != sessionGen.get()) return@launch
                _uiState.update { it.copy(suggestedOtp = otp, readingGmailOtp = false) }
                verifyOtpInternal(otp, state.profile, gen)
            } catch (err: Throwable) {
                if (err is CancellationException) return@launch
                if (err is GmailAuthException) {
                    _uiState.update { it.copy(loginModalOpen = true) }
                }
                toast(err.message ?: "Could not read OTP from Gmail.")
            } finally {
                if (gen == sessionGen.get()) {
                    _uiState.update { it.copy(readingGmailOtp = false, statusDetail = "") }
                }
            }
        }
    }

    fun verifyOtp(otp: String) {
        userExplicitlyLoggedOut = false
        val gen = sessionGen.incrementAndGet()
        otpJob?.cancel()
        val activeProfile = _uiState.value.profile
        viewModelScope.launch {
            verifyOtpInternal(otp, activeProfile, gen)
        }
    }

    private suspend fun verifyOtpInternal(otp: String, profile: LoginProfile, gen: Int) {
        _uiState.update {
            it.copy(
                verifyingOtp = true,
                resumingSession = false,
                statusDetail = "Verifying OTP & opening CDC Placement…",
            )
        }
        try {
            val res = erpSessionMutex.withLock {
                erpClient.verifyOtpAndOpenCdc(profile, otp)
            }
            if (gen != sessionGen.get()) return
            applyAuthenticatedData(
                res.rollno,
                res.companies,
                res.notices,
                notifyIfNew = true,
            )
            toast("Logged into CDC as ${res.rollno}. Loaded ${res.companies.size} roles.")
        } catch (err: Throwable) {
            if (err is CancellationException) return
            val failure = reportErpFailure(err)
            if (failure.action == RecoveryAction.NONE) {
                toast(failure.title)
            }
        } finally {
            if (gen == sessionGen.get()) {
                _uiState.update { it.copy(verifyingOtp = false, statusDetail = "") }
            }
        }
    }

    fun recoverErp(action: RecoveryAction) {
        if (_uiState.value.recovering) return
        userExplicitlyLoggedOut = false
        sessionGen.incrementAndGet()
        otpJob?.cancel()
        hydrateJob?.cancel()
        aiSyncJob?.cancel()

        viewModelScope.launch {
            _uiState.update { it.copy(recovering = true, statusDetail = "Resetting ERP session…") }
            try {
                val released = erpSessionMutex.withLock { erpClient.resetSession() }
                if (!released) {
                    toast("ERP is still signed in on this phone, so the laptop cannot sign in yet.")
                    return@launch
                }
                if (action == RecoveryAction.RESEND_OTP || action == RecoveryAction.CLEAN_LOGIN) {
                    keepaliveJob?.cancel()
                    _uiState.update {
                        it.copy(
                            stage = ErpStage.UNINITIALIZED,
                            companies = emptyList(),
                            notices = emptyList(),
                            noticeHitsByKey = emptyMap(),
                            matchedAppliedByNoticeId = emptyMap(),
                            selectedKeys = emptySet(),
                            suggestedOtp = "",
                        )
                    }
                    lastOtpAttemptNotBeforeMs = null
                    lastOtpBaselineIds = emptySet()
                } else if (action == RecoveryAction.SIGN_IN) {
                    _uiState.update {
                        it.copy(stage = ErpStage.UNINITIALIZED, suggestedOtp = "")
                    }
                }
                _uiState.update { it.copy(erpFailure = null) }

                val current = _uiState.value
                if (!current.hasSavedLogin) {
                    _uiState.update { it.copy(loginModalOpen = true) }
                } else {
                    sendOtp(forceManual = !current.gmailAutoReady)
                }
            } catch (err: Throwable) {
                _uiState.update { it.copy(erpFailure = ErpSessionGuard.classifyErpError(err)) }
            } finally {
                _uiState.update { it.copy(recovering = false, statusDetail = "") }
            }
        }
    }

    fun refresh() {
        if (_uiState.value.isRefreshing) return
        val gen = sessionGen.get()
        viewModelScope.launch {
            _uiState.update { it.copy(isRefreshing = true) }
            try {
                val (freshCompanies, freshNotices) = erpSessionMutex.withLock {
                    val c = erpClient.fetchCompanies()
                    val n = erpClient.fetchNotices(100, true)
                    c to n
                }
                if (gen != sessionGen.get()) return@launch

                val cvMap = _uiState.value.appliedCvMap
                val switchedMap = _uiState.value.switchedFromMap
                val (merged, hitsByKey, matchedApplied) = withContext(Dispatchers.Default) {
                    val m = mergeAppliedCvs(freshCompanies, cvMap, switchedMap)
                    val hits = ErpParsers.computeNoticeHitsByRoleKey(m, freshNotices)
                    val matched = ErpParsers.computeMatchedAppliedByNoticeId(freshNotices, m)
                    Triple(m, hits, matched)
                }

                _uiState.update {
                    it.copy(
                        companies = merged,
                        notices = freshNotices,
                        noticeHitsByKey = hitsByKey,
                        matchedAppliedByNoticeId = matchedApplied,
                        lastSyncedEpochMs = System.currentTimeMillis(),
                        erpFailure = null,
                    )
                }
                reconcileNoticeLedger(freshNotices, notifyIfNew = true)
                toast("Synced live placement data from ERP.")
                hydrateAppliedCvNumbersInBackground(merged, cvMap)
                if (_uiState.value.serverConsent == true) {
                    syncToBackendIfConsented(merged, freshNotices)
                }
            } catch (err: Throwable) {
                val failure = reportErpFailure(err)
                if (failure.action == RecoveryAction.NONE) {
                    toast("Refresh failed: ${failure.rawMessage.ifEmpty { failure.detail }}")
                }
            } finally {
                _uiState.update { it.copy(isRefreshing = false) }
            }
        }
    }

    fun logout() {
        sessionGen.incrementAndGet()
        otpJob?.cancel()
        keepaliveJob?.cancel()
        hydrateJob?.cancel()
        aiSyncJob?.cancel()
        viewModelScope.launch {
            val released = erpSessionMutex.withLock { erpClient.logout() }
            if (!released) {
                toast("ERP is still signed in on this phone, so the laptop cannot sign in yet.")
                return@launch
            }
            userExplicitlyLoggedOut = true
            _uiState.update {
                it.copy(
                    stage = ErpStage.UNINITIALIZED,
                    resumingSession = false,
                    companies = emptyList(),
                    notices = emptyList(),
                    noticeHitsByKey = emptyMap(),
                    matchedAppliedByNoticeId = emptyMap(),
                    selectedKeys = emptySet(),
                    erpFailure = null,
                    suggestedOtp = "",
                    lastSyncedEpochMs = 0L,
                    smartReviewOpen = false,
                )
            }
            toast("Logged out of ERP. You can sign in on the laptop.")
        }
    }

    // ---- Login Setup & Gmail OAuth ----

    fun openLoginModal() = _uiState.update { it.copy(loginModalOpen = true) }
    fun closeLoginModal() = _uiState.update { it.copy(loginModalOpen = false) }

    suspend fun fetchSecurityQuestions(rollno: String): List<String> =
        erpSessionMutex.withLock { erpClient.fetchAllSecurityQuestions(rollno) }

    fun saveLoginProfile(profile: LoginProfile, rememberSecrets: Boolean, andLogin: Boolean) {
        val saved = storage.saveLoginProfile(profile, rememberSecrets)
        val bgEnabled = _uiState.value.backgroundSyncEnabled
        ErpSyncScheduler.syncSchedule(appContext, bgEnabled && saved.hasUsableCredentials())
        _uiState.update {
            it.copy(
                profile = saved,
                rememberSecrets = rememberSecrets,
                loginModalOpen = false,
            )
        }
        if (andLogin) {
            sendOtp(profileOverride = saved)
        } else {
            toast(
                if (rememberSecrets) "Login saved securely in Android Keystore."
                else "Login saved for this session only."
            )
        }
    }

    fun clearSavedSecrets() {
        storage.clearAllLoginSecrets()
        storage.resetNotifiedNoticesLedger()
        ErpSyncScheduler.syncSchedule(appContext, false)
        _uiState.update {
            it.copy(
                profile = LoginProfile(),
                rememberSecrets = false,
            )
        }
        toast("Cleared saved ERP credentials from this device.")
    }

    fun updateCustomGmailClientId(clientId: String) {
        storage.saveCustomGmailClientId(clientId)
        _uiState.update {
            it.copy(
                customGmailClientId = clientId.trim(),
                gmailClientIdConfigured = gmailAuthManager.isConfigured(),
            )
        }
    }

    fun buildGmailAuthIntent(): Intent? {
        return try {
            _uiState.update { it.copy(gmailConnecting = true) }
            gmailAuthManager.buildAuthorizationIntent(_uiState.value.gmailAccount.email.ifBlank { null })
        } catch (err: Throwable) {
            _uiState.update { it.copy(gmailConnecting = false) }
            toast(err.message ?: "Could not start Google sign-in.")
            null
        }
    }

    fun handleGmailAuthResult(data: Intent?) {
        viewModelScope.launch {
            try {
                val account = gmailAuthManager.handleAuthorizationResult(data)
                _uiState.update {
                    it.copy(
                        gmailAccount = account,
                        gmailAuthorized = gmailAuthManager.hasAuthorizedSession(),
                    )
                }
                toast("Connected ${account.email} for Gmail Auto-OTP.")
            } catch (err: Throwable) {
                toast(err.message ?: "Gmail connection failed.")
            } finally {
                _uiState.update { it.copy(gmailConnecting = false) }
            }
        }
    }

    fun toggleGmailEnabled(enabled: Boolean) {
        val current = _uiState.value.gmailAccount
        val saved = storage.saveGmailAccount(current.copy(enabled = enabled))
        _uiState.update { it.copy(gmailAccount = saved) }
    }

    fun disconnectGmail() {
        viewModelScope.launch {
            val cleared = gmailAuthManager.disconnect()
            _uiState.update { it.copy(gmailAccount = cleared, gmailAuthorized = false) }
            toast("Gmail disconnected from this device.")
        }
    }

    // ---- Role Selection, Apply, Switch, Cancel, Smart Apply ----

    fun toggleRoleSelected(key: String, checked: Boolean) {
        _uiState.update { state ->
            val next = state.selectedKeys.toMutableSet()
            if (checked) next.add(key) else next.remove(key)
            state.copy(selectedKeys = next)
        }
    }

    fun toggleAllOpenRoles(keys: List<String>, checked: Boolean) {
        _uiState.update { state ->
            val next = state.selectedKeys.toMutableSet()
            if (checked) next.addAll(keys) else next.removeAll(keys.toSet())
            state.copy(selectedKeys = next)
        }
    }

    fun applyRole(role: CompanyRole, cv: CvNumber, prevCvOnSwitch: CvNumber? = null) {
        viewModelScope.launch {
            applyRoleInternal(role, cv, prevCvOnSwitch, silent = false)
        }
    }

    private suspend fun applyRoleInternal(
        role: CompanyRole,
        cv: CvNumber,
        prevCvOnSwitch: CvNumber? = null,
        silent: Boolean = false,
    ): Boolean {
        if (role.key in _uiState.value.pendingRoleKeys) return false
        val nextMap = _uiState.value.appliedCvMap.toMutableMap()
        nextMap[role.key] = cv
        storage.saveAppliedCvMap(nextMap)

        _uiState.update { state ->
            val updatedCompanies = state.companies.map { r ->
                if (r.key == role.key) {
                    r.copy(
                        applied = true,
                        status = "Y",
                        appliedCv = cv,
                        switchedFrom = prevCvOnSwitch ?: r.switchedFrom,
                    )
                } else r
            }
            state.copy(
                appliedCvMap = nextMap,
                selectedKeys = state.selectedKeys - role.key,
                pendingRoleKeys = state.pendingRoleKeys + role.key,
                companies = updatedCompanies,
            )
        }
        recomputeMatchedAppliedNoticesAsync()
        if (!silent) toast("Submitting CV$cv for ${role.company}…")

        return try {
            val (verified, appliedCv) = erpClient.applyRole(role.comId, role.jnfId, cv, role.yop)
            if (!verified) throw IllegalStateException("ERP did not confirm the application")
            if (!silent) toast("Applied to ${role.company} (${role.role}) with CV${appliedCv ?: cv}.")
            true
        } catch (err: Throwable) {
            val failure = reportErpFailure(err)
            toast("Apply failed on ${role.company}: ${failure.detail}")
            refresh()
            false
        } finally {
            _uiState.update { it.copy(pendingRoleKeys = it.pendingRoleKeys - role.key) }
        }
    }

    fun switchCv(role: CompanyRole, newCv: CvNumber, prevCv: CvNumber?) {
        if (role.key in _uiState.value.pendingRoleKeys) return
        _uiState.update { state ->
            state.copy(
                pendingRoleKeys = state.pendingRoleKeys + role.key,
                companies = state.companies.map { r ->
                    if (r.key == role.key) {
                        r.copy(applied = true, appliedCv = newCv, switchedFrom = prevCv)
                    } else r
                },
            )
        }
        recomputeMatchedAppliedNoticesAsync()
        toast(
            if (prevCv != null) "Switching ${role.company} to CV$newCv…"
            else "Reverting ${role.company} to CV$newCv…"
        )

        viewModelScope.launch {
            try {
                erpClient.cancelRole(role.comId, role.jnfId, role.yop)
                val (verified, _) = erpClient.applyRole(role.comId, role.jnfId, newCv, role.yop)
                if (!verified) throw IllegalStateException("ERP did not confirm re-application")
                val nextMap = _uiState.value.appliedCvMap.toMutableMap()
                nextMap[role.key] = newCv
                storage.saveAppliedCvMap(nextMap)

                val nextSwitched = _uiState.value.switchedFromMap.toMutableMap()
                if (prevCv != null && prevCv != newCv && prevCv in 1..3) {
                    nextSwitched[role.key] = prevCv
                } else {
                    nextSwitched.remove(role.key)
                }
                storage.saveSwitchedFromMap(nextSwitched)

                _uiState.update {
                    it.copy(
                        appliedCvMap = nextMap,
                        switchedFromMap = nextSwitched,
                    )
                }
                toast(
                    if (prevCv != null) "Switched ${role.company} to CV$newCv. Tap Undo to revert."
                    else "Reverted ${role.company} back to CV$newCv."
                )
            } catch (err: Throwable) {
                val failure = reportErpFailure(err)
                toast("Switch failed on ${role.company}: ${failure.detail}")
                refresh()
            } finally {
                _uiState.update { it.copy(pendingRoleKeys = it.pendingRoleKeys - role.key) }
            }
        }
    }

    fun cancelRole(role: CompanyRole) {
        if (role.key in _uiState.value.pendingRoleKeys) return
        _uiState.update { state ->
            state.copy(
                pendingRoleKeys = state.pendingRoleKeys + role.key,
                companies = state.companies.map { r ->
                    if (r.key == role.key) {
                        r.copy(applied = false, status = "", appliedCv = null, switchedFrom = null)
                    } else r
                },
            )
        }
        recomputeMatchedAppliedNoticesAsync()
        toast("Withdrawing application for ${role.company}…")

        viewModelScope.launch {
            try {
                val cancelled = erpClient.cancelRole(role.comId, role.jnfId, role.yop)
                if (!cancelled) throw IllegalStateException("ERP still marks this role as applied")
                val nextMap = _uiState.value.appliedCvMap.toMutableMap()
                nextMap.remove(role.key)
                storage.saveAppliedCvMap(nextMap)

                val nextSwitched = _uiState.value.switchedFromMap.toMutableMap()
                nextSwitched.remove(role.key)
                storage.saveSwitchedFromMap(nextSwitched)

                _uiState.update {
                    it.copy(
                        appliedCvMap = nextMap,
                        switchedFromMap = nextSwitched,
                    )
                }
                toast("Withdrew application for ${role.company}.")
            } catch (err: Throwable) {
                val failure = reportErpFailure(err)
                toast("Withdraw failed on ${role.company}: ${failure.detail}")
                refresh()
            } finally {
                _uiState.update { it.copy(pendingRoleKeys = it.pendingRoleKeys - role.key) }
            }
        }
    }

    private fun recomputeMatchedAppliedNoticesAsync() {
        viewModelScope.launch(Dispatchers.Default) {
            val state = _uiState.value
            val matched = ErpParsers.computeMatchedAppliedByNoticeId(state.notices, state.companies)
            _uiState.update { it.copy(matchedAppliedByNoticeId = matched) }
        }
    }

    // ---- AI Consent, Caching & Smart Apply ----

    fun openConsentModal() = _uiState.update { it.copy(consentModalOpen = true) }
    fun closeConsentModal() = _uiState.update { it.copy(consentModalOpen = false) }

    fun decideConsent(granted: Boolean) {
        storage.saveServerDataConsent(granted)
        _uiState.update { it.copy(serverConsent = granted, consentModalOpen = false) }
        if (granted) {
            toast("AI CV Match permission granted.")
            val pending = pendingConsentAction
            pendingConsentAction = null
            if (pending != null) {
                pending()
            } else if (_uiState.value.stage == ErpStage.AUTHENTICATED) {
                val state = _uiState.value
                syncToBackendIfConsented(state.companies, state.notices)
            }
        } else {
            pendingConsentAction = null
            toast("Server data sharing disabled. You can still apply manually with CV1/CV2/CV3.")
        }
    }

    private fun mergeServerAiPayload(
        cvsetHash: String,
        cvCached: Boolean?,
        sessionToken: String?,
        cvDiffs: CvDiffSummary?,
        recommendations: List<RoleMatchRecommendation>,
    ) {
        _uiState.update { state ->
            val prev = state.aiCache
            val sameHash = prev.cvsetHash == cvsetHash
            val baseRecs = if (sameHash) prev.recommendations.toMutableMap() else mutableMapOf()
            for (rec in recommendations) {
                if (rec.key.isNotEmpty()) baseRecs[rec.key] = rec
            }
            val next = LocalAiCacheState(
                cvsetHash = cvsetHash,
                serverCvCached = cvCached ?: (if (sameHash) prev.serverCvCached else false),
                sessionToken = sessionToken ?: (if (sameHash) prev.sessionToken else null),
                cvDiffs = cvDiffs ?: (if (sameHash) prev.cvDiffs else null),
                recommendations = baseRecs,
            )
            storage.saveAiCache(next)
            state.copy(aiCache = next)
        }
    }

    private suspend fun prepareConsentedCvSyncPayload(): Triple<String, String?, CvPdfsPayload?> {
        val cached = withContext(Dispatchers.IO) { storage.loadAiCache() }
        if (cached.cvsetHash.isNotEmpty() && !cached.sessionToken.isNullOrBlank()) {
            val fast = runCatching {
                matcherApi.fetchCvSetStatus(cached.cvsetHash, cached.sessionToken)
            }.getOrNull()
            if (fast != null && fast.cvCached && !fast.sessionToken.isNullOrBlank()) {
                mergeServerAiPayload(
                    cvsetHash = cached.cvsetHash,
                    cvCached = true,
                    sessionToken = fast.sessionToken,
                    cvDiffs = fast.cvDiffs,
                    recommendations = fast.recommendations,
                )
                return Triple(cached.cvsetHash, fast.sessionToken, null)
            }
        }

        val (cv1, cv2, cv3) = erpClient.fetchAllThreeCvPdfsBase64()
        val cvsetHash = matcherApi.computeCvSetSha256(cv1, cv2, cv3)
        val existingToken = if (_uiState.value.aiCache.cvsetHash == cvsetHash) {
            _uiState.value.aiCache.sessionToken
        } else null

        val probe = runCatching { matcherApi.fetchCvSetStatus(cvsetHash, existingToken) }.getOrNull()
        if (probe != null) {
            mergeServerAiPayload(
                cvsetHash = cvsetHash,
                cvCached = probe.cvCached,
                sessionToken = probe.sessionToken,
                cvDiffs = probe.cvDiffs,
                recommendations = probe.recommendations,
            )
            if (probe.cvCached && !probe.sessionToken.isNullOrBlank()) {
                return Triple(cvsetHash, probe.sessionToken, null)
            }
        }
        return Triple(cvsetHash, null, CvPdfsPayload(cv1, cv2, cv3))
    }

    private fun syncToBackendIfConsented(
        rows: List<CompanyRole>,
        noticeRows: List<PlacementNotice>,
    ) {
        if (_uiState.value.serverConsent != true) return
        if (aiSyncDeferred != null) return

        val gen = sessionGen.get()
        val deferred = CompletableDeferred<Unit>()
        aiSyncDeferred = deferred
        aiSyncJob = viewModelScope.launch(Dispatchers.IO) {
            _uiState.update { it.copy(aiWarmingUp = true) }
            try {
                val (cvsetHash, sessionToken, cvPdfs) = prepareConsentedCvSyncPayload()
                if (!isActive || gen != sessionGen.get()) return@launch

                val currentRecs = _uiState.value.aiCache.recommendations
                val openUncached = rows.filter { it.isOpen && !currentRecs.containsKey(it.key) }

                val jds = if (openUncached.isNotEmpty()) {
                    val sem = Semaphore(4)
                    coroutineScope {
                        openUncached.map { r ->
                            async {
                                sem.withPermit {
                                    val text = runCatching {
                                        val jnf = erpClient.fetchJnf(r.comId, r.jnfId, r.yop)
                                        jnf.jdText.ifEmpty { jnf.rawText }
                                    }.getOrDefault("")
                                    r.key to text
                                }
                            }
                        }.awaitAll().toMap()
                    }
                } else emptyMap()

                if (!isActive || gen != sessionGen.get()) return@launch
                val needPrecompute = openUncached.isNotEmpty() || _uiState.value.aiCache.cvDiffs == null
                val syncRes = matcherApi.syncConsentedCdcSnapshot(
                    cvsetHash = cvsetHash,
                    sessionToken = sessionToken,
                    cvPdfs = cvPdfs,
                    roles = rows,
                    jds = jds,
                    notices = noticeRows,
                    precomputeMatches = needPrecompute,
                )
                if (gen == sessionGen.get()) {
                    mergeServerAiPayload(
                        cvsetHash = cvsetHash,
                        cvCached = syncRes.cvCached,
                        sessionToken = syncRes.sessionToken,
                        cvDiffs = syncRes.cvDiffs,
                        recommendations = syncRes.recommendations,
                    )
                }
            } catch (_: Throwable) {
                // Non-blocking AI warmup
            } finally {
                _uiState.update { it.copy(aiWarmingUp = false) }
                aiSyncDeferred = null
                deferred.complete(Unit)
            }
        }
    }

    fun smartApplySelected() {
        if (_uiState.value.serverConsent != true) {
            pendingConsentAction = { openSmartApplyReview() }
            _uiState.update { it.copy(consentModalOpen = true) }
            return
        }
        openSmartApplyReview()
    }

    fun closeSmartApplyReview() {
        if (_uiState.value.smartSubmitting) return
        _uiState.update { it.copy(smartReviewOpen = false) }
    }

    fun confirmSmartApply(decisions: List<SmartApplyDecision>) {
        if (decisions.isEmpty() || _uiState.value.smartSubmitting) return
        viewModelScope.launch {
            _uiState.update { it.copy(smartSubmitting = true) }
            var succeeded = 0
            try {
                for (decision in decisions) {
                    if (applyRoleInternal(decision.role, decision.cv, prevCvOnSwitch = null, silent = true)) {
                        succeeded += 1
                    }
                }
                _uiState.update { it.copy(smartReviewOpen = false) }
                if (succeeded == decisions.size) {
                    toast("Submitted $succeeded application${if (succeeded > 1) "s" else ""} to ERP.")
                } else if (succeeded > 0) {
                    toast("Submitted $succeeded of ${decisions.size} applications.")
                }
            } finally {
                _uiState.update { it.copy(smartSubmitting = false) }
            }
        }
    }

    private fun openSmartApplyReview() {
        val state = _uiState.value
        val selectedRoles = state.companies.filter {
            it.key in state.selectedKeys && it.isOpen && !it.applied
        }
        if (selectedRoles.isEmpty()) {
            toast("Select at least one open role first.")
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(smartBusy = true) }
            try {
                aiSyncDeferred?.await()
                val currentRecs = _uiState.value.aiCache.recommendations.toMutableMap()
                val uncached = selectedRoles.filter { !currentRecs.containsKey(it.key) }

                if (uncached.isNotEmpty()) {
                    toast("Matching uncached roles via AI…")
                    val (cvsetHash, sessionToken, cvPdfs) = prepareConsentedCvSyncPayload()
                    currentRecs.putAll(_uiState.value.aiCache.recommendations)
                    val stillUncached = selectedRoles.filter { !currentRecs.containsKey(it.key) }

                    if (stillUncached.isNotEmpty()) {
                        val sem = Semaphore(4)
                        val roleInputs = coroutineScope {
                            stillUncached.map { r ->
                                async(Dispatchers.IO) {
                                    sem.withPermit {
                                        val jdText = runCatching {
                                            val jnf = erpClient.fetchJnf(r.comId, r.jnfId, r.yop)
                                            jnf.jdText.ifEmpty { jnf.rawText }
                                        }.getOrDefault("")
                                        RoleMatchInput(
                                            comId = r.comId,
                                            jnfId = r.jnfId,
                                            yop = r.yop,
                                            company = r.company,
                                            role = r.role,
                                            ctc = r.ctc,
                                            deadline = r.deadline,
                                            jdText = jdText,
                                            isOpen = r.isOpen,
                                        )
                                    }
                                }
                            }.awaitAll()
                        }

                        val matchRes = matcherApi.requestServerCvMatches(
                            cvsetHash = cvsetHash,
                            sessionToken = sessionToken,
                            cvPdfs = cvPdfs,
                            roles = roleInputs,
                        )
                        mergeServerAiPayload(
                            cvsetHash = cvsetHash,
                            cvCached = true,
                            sessionToken = matchRes.sessionToken,
                            cvDiffs = matchRes.cvDiffs,
                            recommendations = matchRes.recommendations,
                        )
                        for (rec in matchRes.recommendations) {
                            currentRecs[rec.key] = rec
                        }
                    }
                }

                _uiState.update {
                    it.copy(
                        smartReviewRoles = selectedRoles,
                        smartReviewOpen = true,
                    )
                }
            } catch (err: Throwable) {
                toast("Smart AI match failed: ${err.message ?: "Unknown error"}")
            } finally {
                _uiState.update { it.copy(smartBusy = false) }
            }
        }
    }

    // ---- JD Detail Sheet ----

    fun openJd(role: CompanyRole) {
        _uiState.update {
            it.copy(
                jdModalOpen = true,
                activeJdRole = role,
                activeJdDetails = null,
                jdLoading = true,
                jdRecLoading = false,
            )
        }

        viewModelScope.launch {
            var loaded: JnfDetails? = null
            try {
                loaded = erpClient.fetchJnf(
                    comId = role.comId,
                    jnfId = role.jnfId,
                    yop = role.yop,
                    forceRefresh = false,
                    includeExtended = true,
                )
                _uiState.update { it.copy(activeJdDetails = loaded) }
            } catch (err: Throwable) {
                toast("Failed to load JD: ${err.message ?: "Error"}")
            } finally {
                _uiState.update { it.copy(jdLoading = false) }
            }

            if (_uiState.value.serverConsent == true &&
                !_uiState.value.aiCache.recommendations.containsKey(role.key)
            ) {
                _uiState.update { it.copy(jdRecLoading = true) }
                try {
                    aiSyncDeferred?.await()
                    if (!_uiState.value.aiCache.recommendations.containsKey(role.key)) {
                        val (cvsetHash, sessionToken, cvPdfs) = prepareConsentedCvSyncPayload()
                        if (!_uiState.value.aiCache.recommendations.containsKey(role.key)) {
                            val res = matcherApi.requestServerCvMatches(
                                cvsetHash = cvsetHash,
                                sessionToken = sessionToken,
                                cvPdfs = cvPdfs,
                                roles = listOf(
                                    RoleMatchInput(
                                        comId = role.comId,
                                        jnfId = role.jnfId,
                                        yop = role.yop,
                                        company = role.company,
                                        role = role.role,
                                        ctc = role.ctc,
                                        deadline = role.deadline,
                                        jdText = loaded?.jdText?.ifEmpty { loaded.rawText }.orEmpty(),
                                        isOpen = role.isOpen,
                                    )
                                ),
                            )
                            mergeServerAiPayload(
                                cvsetHash = cvsetHash,
                                cvCached = true,
                                sessionToken = res.sessionToken,
                                cvDiffs = res.cvDiffs,
                                recommendations = res.recommendations,
                            )
                        }
                    }
                } catch (_: Throwable) {
                    // Non-fatal inside JD sheet
                } finally {
                    _uiState.update { it.copy(jdRecLoading = false) }
                }
            }
        }
    }

    fun closeJd() = _uiState.update { it.copy(jdModalOpen = false) }

    // ---- Attachment Viewer ----

    fun openAttachment(req: ErpAttachmentRequest) {
        val gen = attachmentGen.incrementAndGet()
        _uiState.update {
            it.copy(
                attachmentModalOpen = true,
                attachmentRequest = req,
                attachmentResolved = null,
                attachmentLoading = true,
                attachmentError = null,
            )
        }

        viewModelScope.launch {
            try {
                val resolved = erpClient.fetchAttachment(req)
                if (gen == attachmentGen.get()) {
                    _uiState.update { it.copy(attachmentResolved = resolved) }
                }
            } catch (err: Throwable) {
                if (gen == attachmentGen.get()) {
                    _uiState.update { it.copy(attachmentError = err.message ?: "Failed to load attachment") }
                }
            } finally {
                if (gen == attachmentGen.get()) {
                    _uiState.update { it.copy(attachmentLoading = false) }
                }
            }
        }
    }

    fun retryAttachment() {
        _uiState.value.attachmentRequest?.let { openAttachment(it) }
    }

    fun closeAttachmentModal() {
        attachmentGen.incrementAndGet()
        _uiState.update {
            it.copy(
                attachmentModalOpen = false,
                attachmentLoading = false,
            )
        }
    }

    // ---- Filters & Navigation ----

    fun selectTab(tab: DashboardTab) = _uiState.update { it.copy(activeTab = tab) }
    fun updateRoleSearch(q: String) = _uiState.update { it.copy(roleSearch = q) }
    fun updateRoleSortMode(mode: OpenSortMode) = _uiState.update { it.copy(roleSortMode = mode) }
    fun toggleRoleOnlyDocs() = _uiState.update { it.copy(roleOnlyDocs = !it.roleOnlyDocs) }
    fun toggleRoleOnlyUrgent() = _uiState.update { it.copy(roleOnlyUrgent = !it.roleOnlyUrgent) }
    fun toggleRolesClosedExpanded() = _uiState.update { it.copy(rolesClosedExpanded = !it.rolesClosedExpanded) }
    fun updateNoticeSearch(q: String) = _uiState.update { it.copy(noticeSearch = q) }
    fun updateNoticeFilter(filter: NoticeQuickFilter) = _uiState.update { it.copy(noticeFilter = filter) }

    fun toggleNoticeExpanded(id: String) {
        _uiState.update { state ->
            val next = if (id in state.expandedNoticeIds) {
                state.expandedNoticeIds - id
            } else {
                state.expandedNoticeIds + id
            }
            state.copy(expandedNoticeIds = next)
        }
    }

    fun filterNoticesByCompany(company: String) {
        _uiState.update {
            it.copy(
                noticeSearch = company,
                noticeFilter = NoticeQuickFilter.ALL,
                activeTab = DashboardTab.NOTICES,
            )
        }
    }

    fun markNoticeRead(id: String) {
        noticeNotifier.cancelNoticeNotification(id)
        if (id in _uiState.value.readNoticeIds) return
        val next = _uiState.value.readNoticeIds + id
        storage.saveReadNoticeIds(next)
        _uiState.update { it.copy(readNoticeIds = next) }
    }

    fun markNoticeUnread(id: String) {
        if (id !in _uiState.value.readNoticeIds) return
        val next = _uiState.value.readNoticeIds - id
        storage.saveReadNoticeIds(next)
        _uiState.update { it.copy(readNoticeIds = next) }
    }

    fun markAllNoticesRead() {
        val ids = _uiState.value.notices.map { it.id }
        ids.forEach { noticeNotifier.cancelNoticeNotification(it) }
        val next = _uiState.value.readNoticeIds + ids
        storage.saveReadNoticeIds(next)
        _uiState.update { it.copy(readNoticeIds = next) }
    }

    class Factory(private val app: CdcApplication) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PortalViewModel(
                appContext = app.applicationContext,
                storage = app.secureStorage,
                erpClient = app.erpClient,
                gmailOtpClient = app.gmailOtpClient,
                gmailAuthManager = app.gmailAuthManager,
                matcherApi = app.matcherApiClient,
                noticeNotifier = app.noticeNotifier,
                backgroundPoller = app.backgroundPoller,
                erpSessionMutex = app.erpSessionMutex,
            ) as T
        }
    }
}
