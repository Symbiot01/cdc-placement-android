package `in`.ewrpkgp.cdc.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Work
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import `in`.ewrpkgp.cdc.data.erp.RecoveryAction
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentKind
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentRequest
import `in`.ewrpkgp.cdc.data.model.ErpStage
import `in`.ewrpkgp.cdc.ui.components.AttachmentViewerDialog
import `in`.ewrpkgp.cdc.ui.components.AuthHeroCard
import `in`.ewrpkgp.cdc.ui.components.DataConsentDialog
import `in`.ewrpkgp.cdc.ui.components.JdDetailDialog
import `in`.ewrpkgp.cdc.ui.components.LoginSetupDialog
import `in`.ewrpkgp.cdc.ui.components.NoticesTab
import `in`.ewrpkgp.cdc.ui.components.RolesTab
import `in`.ewrpkgp.cdc.ui.components.SessionRecoveryBanner
import `in`.ewrpkgp.cdc.ui.components.SmartApplyReviewDialog
import `in`.ewrpkgp.cdc.ui.components.TopBar
import `in`.ewrpkgp.cdc.ui.state.DashboardTab
import `in`.ewrpkgp.cdc.ui.state.PortalViewModel
import `in`.ewrpkgp.cdc.ui.theme.CdcBlue
import `in`.ewrpkgp.cdc.ui.theme.CdcSlateBg
import `in`.ewrpkgp.cdc.ui.theme.CdcTheme

@Composable
fun CdcPortalApp(
    viewModel: PortalViewModel,
    onLaunchGmailAuth: (Intent) -> Unit,
    onRequestNotificationPermission: () -> Unit,
) {
    CdcTheme {
        val state by viewModel.uiState.collectAsStateWithLifecycle()
        val currentState by rememberUpdatedState(state)
        val snackbarHostState = remember { SnackbarHostState() }
        val context = LocalContext.current
        val isTablet = LocalConfiguration.current.screenWidthDp >= 840
        val rolesListState = rememberLazyListState()
        val noticesListState = rememberLazyListState()

        LaunchedEffect(Unit) {
            viewModel.toastMessages.collect { msg ->
                if (
                    currentState.loginModalOpen ||
                    currentState.jdModalOpen ||
                    currentState.attachmentModalOpen ||
                    currentState.consentModalOpen ||
                    currentState.smartReviewOpen
                ) {
                    android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(msg)
                }
            }
        }

        val isAuthenticated = state.stage == ErpStage.AUTHENTICATED

        val canHandleBack = isAuthenticated && (
            (!isTablet && state.activeTab == DashboardTab.NOTICES) ||
                (state.activeTab == DashboardTab.NOTICES && state.noticeSearch.isNotBlank()) ||
                (state.activeTab == DashboardTab.ROLES && state.roleSearch.isNotBlank())
            )
        BackHandler(enabled = canHandleBack) {
            when {
                state.activeTab == DashboardTab.NOTICES && state.noticeSearch.isNotBlank() ->
                    viewModel.updateNoticeSearch("")
                !isTablet && state.activeTab == DashboardTab.NOTICES ->
                    viewModel.selectTab(DashboardTab.ROLES)
                state.activeTab == DashboardTab.ROLES && state.roleSearch.isNotBlank() ->
                    viewModel.updateRoleSearch("")
            }
        }

        Scaffold(
            containerColor = CdcSlateBg,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopBar(
                    rollno = state.activeRollno,
                    stage = state.stage,
                    hasSavedLogin = state.hasSavedLogin,
                    serverConsent = state.serverConsent,
                    backgroundSyncEnabled = state.backgroundSyncEnabled,
                    notificationsPermissionGranted = state.notificationsPermissionGranted,
                    isRefreshing = state.isRefreshing,
                    cvDiffs = if (state.serverConsent == true) state.aiCache.cvDiffs else null,
                    onOpenCv = { cv ->
                        val roll = state.activeRollno
                        viewModel.openAttachment(
                            ErpAttachmentRequest(
                                kind = ErpAttachmentKind.CV,
                                cv = cv,
                                title = "CV$cv Preview${if (roll.isNotBlank()) " ($roll)" else ""}",
                                subtitle = "Generated directly from IIT KGP ERP",
                                filenameStem = "${roll.ifBlank { "Student" }}_CV$cv",
                            )
                        )
                    },
                    onOpenGuidelines = {
                        viewModel.openAttachment(
                            ErpAttachmentRequest(
                                kind = ErpAttachmentKind.GUID,
                                title = "CDC Placement Guidelines (2026–2027)",
                                subtitle = "Official Career Development Centre guidelines document",
                                filenameStem = "CDC_Placement_Guidelines_2026_2027",
                            )
                        )
                    },
                    onRefresh = { viewModel.refresh() },
                    onEditLogin = { viewModel.openLoginModal() },
                    onOpenConsent = { viewModel.openConsentModal() },
                    onToggleBackgroundSync = {
                        if (!state.notificationsPermissionGranted) {
                            onRequestNotificationPermission()
                        } else {
                            viewModel.setBackgroundSyncEnabled(!state.backgroundSyncEnabled)
                        }
                    },
                    onLogout = { viewModel.logout() },
                    lastSyncedEpochMs = state.lastSyncedEpochMs,
                )
            },
            bottomBar = {
                if (isAuthenticated && !isTablet) {
                    NavigationBar(containerColor = Color.White) {
                        NavigationBarItem(
                            selected = state.activeTab == DashboardTab.ROLES,
                            onClick = { viewModel.selectTab(DashboardTab.ROLES) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (state.openRoleCount > 0) {
                                            Badge { Text("${state.openRoleCount}", fontSize = 10.sp) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Work, contentDescription = "Roles")
                                }
                            },
                            label = { Text("Roles", fontWeight = FontWeight.Bold) },
                        )
                        NavigationBarItem(
                            selected = state.activeTab == DashboardTab.NOTICES,
                            onClick = { viewModel.selectTab(DashboardTab.NOTICES) },
                            icon = {
                                BadgedBox(
                                    badge = {
                                        if (state.unreadNoticeCount > 0) {
                                            Badge { Text("${state.unreadNoticeCount}", fontSize = 10.sp) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.Notifications, contentDescription = "Notices")
                                }
                            },
                            label = { Text("Notices", fontWeight = FontWeight.Bold) },
                        )
                    }
                }
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                val busy = state.recovering || state.sendingOtp || state.verifyingOtp || state.readingGmailOtp
                SessionRecoveryBanner(
                    failure = state.erpFailure,
                    busy = busy,
                    onRecover = { action -> viewModel.recoverErp(action) },
                    onDismiss = { viewModel.dismissErpFailure() },
                )

                if (state.hasSavedLogin && !state.notificationsPermissionGranted && !state.notifBannerDismissed) {
                    Surface(
                        color = Color(0xFFEFF6FF),
                        border = BorderStroke(1.dp, Color(0xFFBFDBFE)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                Icons.Default.NotificationsActive,
                                contentDescription = null,
                                tint = CdcBlue,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Allow notifications for 15-min background CDC notice alerts.",
                                fontSize = 12.sp,
                                color = Color(0xFF1E3A8A),
                                modifier = Modifier.weight(1f),
                            )
                            Button(
                                onClick = onRequestNotificationPermission,
                                colors = ButtonDefaults.buttonColors(containerColor = CdcBlue),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text("Enable", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            IconButton(
                                onClick = { viewModel.dismissNotifBanner() },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Dismiss notification banner",
                                    tint = Color(0xFF1E3A8A),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }

                if (!isAuthenticated) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState()),
                    ) {
                        AuthHeroCard(
                            state = state,
                            onSetupLogin = { viewModel.openLoginModal() },
                            onSignIn = { forceManual -> viewModel.sendOtp(forceManual = forceManual) },
                            onRecheckGmail = { viewModel.recheckGmailOtp() },
                            onVerifyOtp = { otp -> viewModel.verifyOtp(otp) },
                            onResetSession = {
                                viewModel.recoverErp(RecoveryAction.CLEAN_LOGIN)
                            },
                        )
                    }
                } else {
                    val activeRecommendations =
                        if (state.serverConsent == true) state.aiCache.recommendations else emptyMap()
                    val activeCvDiffs =
                        if (state.serverConsent == true) state.aiCache.cvDiffs else null

                    if (isTablet) {
                        Row(modifier = Modifier.fillMaxSize()) {
                            RolesTab(
                                companies = state.companies,
                                noticeHitsByKey = state.noticeHitsByKey,
                                selectedKeys = state.selectedKeys,
                                smartBusy = state.smartBusy,
                                aiWarmingUp = state.aiWarmingUp,
                                cvDiffs = activeCvDiffs,
                                recommendations = activeRecommendations,
                                search = state.roleSearch,
                                sortMode = state.roleSortMode,
                                onlyDocs = state.roleOnlyDocs,
                                onSearchChange = viewModel::updateRoleSearch,
                                onSortModeChange = viewModel::updateRoleSortMode,
                                onToggleOnlyDocs = viewModel::toggleRoleOnlyDocs,
                                onToggleKey = viewModel::toggleRoleSelected,
                                onToggleAllOpen = viewModel::toggleAllOpenRoles,
                                onApplyRole = { r, cv -> viewModel.applyRole(r, cv) },
                                onSwitchCv = viewModel::switchCv,
                                onCancelRole = viewModel::cancelRole,
                                onSmartApplySelected = viewModel::smartApplySelected,
                                onOpenJd = viewModel::openJd,
                                onOpenAttachment = viewModel::openAttachment,
                                onFilterNoticesByCompany = viewModel::filterNoticesByCompany,
                                isRefreshing = state.isRefreshing,
                                onRefresh = viewModel::refresh,
                                listState = rolesListState,
                                closedExpanded = state.rolesClosedExpanded,
                                onToggleClosedExpanded = viewModel::toggleRolesClosedExpanded,
                                onlyUrgent = state.roleOnlyUrgent,
                                onToggleOnlyUrgent = viewModel::toggleRoleOnlyUrgent,
                                pendingRoleKeys = state.pendingRoleKeys,
                                modifier = Modifier.weight(1f),
                            )
                            VerticalDivider(modifier = Modifier.background(Color(0xFFE2E8F0)))
                            NoticesTab(
                                notices = state.notices,
                                matchedAppliedById = state.matchedAppliedByNoticeId,
                                readIds = state.readNoticeIds,
                                search = state.noticeSearch,
                                quickFilter = state.noticeFilter,
                                onSearchChange = viewModel::updateNoticeSearch,
                                onFilterChange = viewModel::updateNoticeFilter,
                                onMarkRead = viewModel::markNoticeRead,
                                onMarkAllRead = viewModel::markAllNoticesRead,
                                onOpenAttachment = viewModel::openAttachment,
                                isRefreshing = state.isRefreshing,
                                onRefresh = viewModel::refresh,
                                listState = noticesListState,
                                expandedIds = state.expandedNoticeIds,
                                onToggleExpand = viewModel::toggleNoticeExpanded,
                                onMarkUnread = viewModel::markNoticeUnread,
                                onOpenRole = viewModel::openJd,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    } else {
                        when (state.activeTab) {
                            DashboardTab.ROLES -> RolesTab(
                                companies = state.companies,
                                noticeHitsByKey = state.noticeHitsByKey,
                                selectedKeys = state.selectedKeys,
                                smartBusy = state.smartBusy,
                                aiWarmingUp = state.aiWarmingUp,
                                cvDiffs = activeCvDiffs,
                                recommendations = activeRecommendations,
                                search = state.roleSearch,
                                sortMode = state.roleSortMode,
                                onlyDocs = state.roleOnlyDocs,
                                onSearchChange = viewModel::updateRoleSearch,
                                onSortModeChange = viewModel::updateRoleSortMode,
                                onToggleOnlyDocs = viewModel::toggleRoleOnlyDocs,
                                onToggleKey = viewModel::toggleRoleSelected,
                                onToggleAllOpen = viewModel::toggleAllOpenRoles,
                                onApplyRole = { r, cv -> viewModel.applyRole(r, cv) },
                                onSwitchCv = viewModel::switchCv,
                                onCancelRole = viewModel::cancelRole,
                                onSmartApplySelected = viewModel::smartApplySelected,
                                onOpenJd = viewModel::openJd,
                                onOpenAttachment = viewModel::openAttachment,
                                onFilterNoticesByCompany = viewModel::filterNoticesByCompany,
                                isRefreshing = state.isRefreshing,
                                onRefresh = viewModel::refresh,
                                listState = rolesListState,
                                closedExpanded = state.rolesClosedExpanded,
                                onToggleClosedExpanded = viewModel::toggleRolesClosedExpanded,
                                onlyUrgent = state.roleOnlyUrgent,
                                onToggleOnlyUrgent = viewModel::toggleRoleOnlyUrgent,
                                pendingRoleKeys = state.pendingRoleKeys,
                            )

                            DashboardTab.NOTICES -> NoticesTab(
                                notices = state.notices,
                                matchedAppliedById = state.matchedAppliedByNoticeId,
                                readIds = state.readNoticeIds,
                                search = state.noticeSearch,
                                quickFilter = state.noticeFilter,
                                onSearchChange = viewModel::updateNoticeSearch,
                                onFilterChange = viewModel::updateNoticeFilter,
                                onMarkRead = viewModel::markNoticeRead,
                                onMarkAllRead = viewModel::markAllNoticesRead,
                                onOpenAttachment = viewModel::openAttachment,
                                isRefreshing = state.isRefreshing,
                                onRefresh = viewModel::refresh,
                                listState = noticesListState,
                                expandedIds = state.expandedNoticeIds,
                                onToggleExpand = viewModel::toggleNoticeExpanded,
                                onMarkUnread = viewModel::markNoticeUnread,
                                onOpenRole = viewModel::openJd,
                            )
                        }
                    }
                }
            }
        }

        LoginSetupDialog(
            open = state.loginModalOpen,
            initialProfile = state.profile,
            initialRememberSecrets = state.rememberSecrets,
            gmailAccount = state.gmailAccount,
            gmailClientIdConfigured = state.gmailClientIdConfigured,
            customGmailClientId = state.customGmailClientId,
            gmailConnecting = state.gmailConnecting,
            backgroundSyncEnabled = state.backgroundSyncEnabled,
            notificationsPermissionGranted = state.notificationsPermissionGranted,
            lastPollEpochMs = state.lastPollEpochMs,
            lastPollSummary = state.lastPollSummary,
            pollingNow = state.pollingNow,
            onDismiss = { viewModel.closeLoginModal() },
            onFetchQuestions = { roll -> viewModel.fetchSecurityQuestions(roll) },
            onSaveProfile = { profile, remember, andLogin ->
                viewModel.saveLoginProfile(profile, remember, andLogin)
            },
            onClearSecrets = { viewModel.clearSavedSecrets() },
            onConnectGmail = {
                viewModel.buildGmailAuthIntent()?.let(onLaunchGmailAuth)
            },
            onDisconnectGmail = { viewModel.disconnectGmail() },
            onToggleGmail = { enabled -> viewModel.toggleGmailEnabled(enabled) },
            onUpdateCustomClientId = { id -> viewModel.updateCustomGmailClientId(id) },
            onToggleBackgroundSync = { enabled -> viewModel.setBackgroundSyncEnabled(enabled) },
            onRequestNotificationPermission = onRequestNotificationPermission,
            onRunPollNow = { viewModel.runBackgroundPollNow() },
            onNotify = { msg -> viewModel.showMessage(msg) },
        )

        DataConsentDialog(
            open = state.consentModalOpen,
            currentConsent = state.serverConsent,
            onDismiss = { viewModel.closeConsentModal() },
            onDecide = { granted -> viewModel.decideConsent(granted) },
        )

        JdDetailDialog(
            open = state.jdModalOpen,
            role = state.activeJdRole,
            details = state.activeJdDetails,
            loading = state.jdLoading,
            recommendation = if (state.serverConsent == true && state.activeJdRole != null) {
                state.aiCache.recommendations[state.activeJdRole!!.key]
            } else null,
            recommendationLoading = state.jdRecLoading,
            cvDiffs = if (state.serverConsent == true) state.aiCache.cvDiffs else null,
            onDismiss = { viewModel.closeJd() },
            onApplyRole = { r, cv -> viewModel.applyRole(r, cv) },
            onOpenAttachment = viewModel::openAttachment,
            pending = state.activeJdRole?.key?.let { it in state.pendingRoleKeys } == true,
        )

        SmartApplyReviewDialog(
            open = state.smartReviewOpen,
            roles = state.smartReviewRoles,
            recommendations = if (state.serverConsent == true) state.aiCache.recommendations else emptyMap(),
            cvDiffs = if (state.serverConsent == true) state.aiCache.cvDiffs else null,
            submitting = state.smartSubmitting,
            onDismiss = { viewModel.closeSmartApplyReview() },
            onConfirm = { decisions -> viewModel.confirmSmartApply(decisions) },
        )

        AttachmentViewerDialog(
            open = state.attachmentModalOpen,
            request = state.attachmentRequest,
            resolved = state.attachmentResolved,
            loading = state.attachmentLoading,
            error = state.attachmentError,
            onDismiss = { viewModel.closeAttachmentModal() },
            onRetry = { viewModel.retryAttachment() },
            onNotify = { msg -> viewModel.showMessage(msg) },
        )
    }
}
