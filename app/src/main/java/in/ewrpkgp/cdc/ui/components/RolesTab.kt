package `in`.ewrpkgp.cdc.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.model.CompanyRole
import `in`.ewrpkgp.cdc.data.model.CvDiffSummary
import `in`.ewrpkgp.cdc.data.model.CvNumber
import `in`.ewrpkgp.cdc.data.model.DeadlineUrgency
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentKind
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentRequest
import `in`.ewrpkgp.cdc.data.model.RoleMatchRecommendation
import `in`.ewrpkgp.cdc.ui.state.OpenSortMode
import `in`.ewrpkgp.cdc.ui.theme.CdcAmber
import `in`.ewrpkgp.cdc.ui.theme.CdcBlue
import `in`.ewrpkgp.cdc.ui.theme.CdcEmerald
import `in`.ewrpkgp.cdc.ui.theme.CdcRed
import `in`.ewrpkgp.cdc.ui.theme.CdcTextMuted
import `in`.ewrpkgp.cdc.ui.theme.CdcTextPrimary
import `in`.ewrpkgp.cdc.ui.theme.CdcViolet

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RolesTab(
    companies: List<CompanyRole>,
    noticeHitsByKey: Map<String, Int>,
    selectedKeys: Set<String>,
    smartBusy: Boolean,
    aiWarmingUp: Boolean,
    cvDiffs: CvDiffSummary?,
    recommendations: Map<String, RoleMatchRecommendation>,
    search: String,
    sortMode: OpenSortMode,
    onlyDocs: Boolean,
    onSearchChange: (String) -> Unit,
    onSortModeChange: (OpenSortMode) -> Unit,
    onToggleOnlyDocs: () -> Unit,
    onToggleKey: (String, Boolean) -> Unit,
    onToggleAllOpen: (List<String>, Boolean) -> Unit,
    onApplyRole: (CompanyRole, CvNumber) -> Unit,
    onSwitchCv: (CompanyRole, CvNumber, CvNumber?) -> Unit,
    onCancelRole: (CompanyRole) -> Unit,
    onSmartApplySelected: () -> Unit,
    onOpenJd: (CompanyRole) -> Unit,
    onOpenAttachment: (ErpAttachmentRequest) -> Unit,
    onFilterNoticesByCompany: (String) -> Unit,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    closedExpanded: Boolean = false,
    onToggleClosedExpanded: () -> Unit = {},
    onlyUrgent: Boolean = false,
    onToggleOnlyUrgent: () -> Unit = {},
    pendingRoleKeys: Set<String> = emptySet(),
    modifier: Modifier = Modifier,
) {
    var sortMenuOpen by remember { mutableStateOf(false) }
    var pendingWithdrawRole by remember { mutableStateOf<CompanyRole?>(null) }

    val docsCount = remember(companies) {
        companies.count { it.hasJnfDoc || it.hasComDoc || it.hasPptDoc }
    }

    val urgentCount = remember(companies) {
        companies.count {
            !it.applied && it.isOpen &&
                (it.urgency == DeadlineUrgency.CRITICAL || it.urgency == DeadlineUrgency.SOON)
        }
    }

    val filtered = remember(companies, search, onlyDocs, onlyUrgent) {
        val q = search.trim().lowercase()
        companies.filter { r ->
            if (onlyDocs && !r.hasJnfDoc && !r.hasComDoc && !r.hasPptDoc) return@filter false
            if (onlyUrgent && r.urgency != DeadlineUrgency.CRITICAL && r.urgency != DeadlineUrgency.SOON) {
                return@filter false
            }
            if (q.isEmpty()) return@filter true
            r.company.lowercase().contains(q) ||
                r.role.lowercase().contains(q) ||
                r.ctc.lowercase().contains(q) ||
                r.currency.lowercase().contains(q)
        }
    }

    val categorized = remember(filtered) { ErpParsers.categorizeCompanies(filtered) }

    val unappliedOpen = remember(categorized.unappliedOpen, sortMode) {
        when (sortMode) {
            OpenSortMode.DEADLINE -> categorized.unappliedOpen
            OpenSortMode.CTC_DESC -> categorized.unappliedOpen.sortedWith(
                compareByDescending<CompanyRole> {
                    ErpParsers.formatCtcDisplay(it.ctc, it.currency).inrSortValue
                }.thenBy { it.secondsRemaining ?: 1_000_000_000L }
            )
            OpenSortMode.COMPANY -> categorized.unappliedOpen.sortedBy { it.company.lowercase() }
        }
    }

    val openKeys = remember(unappliedOpen) { unappliedOpen.map { it.key } }
    val selectableOpenKeys = remember(openKeys, pendingRoleKeys) {
        openKeys.filter { it !in pendingRoleKeys }
    }
    val selectedOpenCount = remember(openKeys, selectedKeys) { openKeys.count { it in selectedKeys } }
    val allOpenSelected = selectableOpenKeys.isNotEmpty() && selectableOpenKeys.all { it in selectedKeys }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Search + Controls Header Card
            item(key = "roles_toolbar") {
                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        OutlinedTextField(
                            value = search,
                            onValueChange = onSearchChange,
                            placeholder = {
                                Text(
                                    text = "Search ${companies.size} roles, companies, CTC…",
                                    fontSize = 13.sp,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            textStyle = TextStyle(fontSize = 13.sp, color = CdcTextPrimary),
                            leadingIcon = {
                                Icon(
                                    Icons.Default.Search,
                                    contentDescription = null,
                                    tint = Color(0xFF64748B),
                                    modifier = Modifier.size(18.dp),
                                )
                            },
                            trailingIcon = {
                                if (search.isNotEmpty()) {
                                    IconButton(onClick = { onSearchChange("") }) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Clear",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(10.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = CdcBlue,
                                unfocusedBorderColor = Color(0xFFCBD5E1),
                                focusedContainerColor = Color.White,
                                unfocusedContainerColor = Color(0xFFF8FAFC),
                            ),
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (urgentCount > 0 || onlyUrgent) {
                                FilterChip(
                                    selected = onlyUrgent,
                                    onClick = onToggleOnlyUrgent,
                                    label = {
                                        Text(
                                            text = "Closing < 24h ($urgentCount)",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    },
                                    leadingIcon = {
                                        Icon(
                                            Icons.Default.Schedule,
                                            contentDescription = null,
                                            modifier = Modifier.size(14.dp),
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CdcRed,
                                        selectedLabelColor = Color.White,
                                        selectedLeadingIconColor = Color.White,
                                    ),
                                )
                            }

                            if (docsCount > 0 || onlyDocs) {
                                FilterChip(
                                    selected = onlyDocs,
                                    onClick = onToggleOnlyDocs,
                                    label = { Text("Has PDF ($docsCount)", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                                    leadingIcon = {
                                        Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(14.dp))
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = Color(0xFF4F46E5),
                                        selectedLabelColor = Color.White,
                                        selectedLeadingIconColor = Color.White,
                                    ),
                                )
                            }

                            Box {
                                OutlinedButton(
                                    onClick = { sortMenuOpen = true },
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                                    shape = RoundedCornerShape(8.dp),
                                ) {
                                    Text(
                                        text = when (sortMode) {
                                            OpenSortMode.DEADLINE -> "Closing soonest"
                                            OpenSortMode.CTC_DESC -> "Highest CTC"
                                            OpenSortMode.COMPANY -> "Company A–Z"
                                        },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                                DropdownMenu(
                                    expanded = sortMenuOpen,
                                    onDismissRequest = { sortMenuOpen = false },
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Closing soonest") },
                                        onClick = {
                                            sortMenuOpen = false
                                            onSortModeChange(OpenSortMode.DEADLINE)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Highest CTC") },
                                        onClick = {
                                            sortMenuOpen = false
                                            onSortModeChange(OpenSortMode.CTC_DESC)
                                        },
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Company A–Z") },
                                        onClick = {
                                            sortMenuOpen = false
                                            onSortModeChange(OpenSortMode.COMPANY)
                                        },
                                    )
                                }
                            }

                            // Smart Apply Button
                            val canSmart = selectedOpenCount > 0 && !smartBusy
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (canSmart) {
                                            Brush.horizontalGradient(listOf(CdcBlue, CdcViolet))
                                        } else {
                                            Brush.horizontalGradient(listOf(Color(0xFF94A3B8), Color(0xFF94A3B8)))
                                        }
                                    )
                                    .clickable(enabled = canSmart) { onSmartApplySelected() }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = if (smartBusy) "Matching AI…" else "Smart Apply ($selectedOpenCount)",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }

                        if (aiWarmingUp) {
                            Surface(
                                color = Color(0xFFF5F3FF),
                                shape = RoundedCornerShape(99.dp),
                                border = BorderStroke(1.dp, Color(0xFFDDD6FE)),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = CdcViolet,
                                        modifier = Modifier.size(12.dp),
                                    )
                                    Text(
                                        text = "AI analyzing CVs & caching recommendations…",
                                        color = CdcViolet,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section 1: Open — Not Applied
            item(key = "hdr_open") {
                SectionHeaderRow(
                    title = "OPEN — NOT APPLIED (${unappliedOpen.size})",
                    bgColor = Color(0xFFEFF6FF),
                    fgColor = Color(0xFF1E3A8A),
                    trailingContent = if (selectableOpenKeys.isNotEmpty()) {
                        {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable {
                                    onToggleAllOpen(selectableOpenKeys, !allOpenSelected)
                                },
                            ) {
                                Checkbox(
                                    checked = allOpenSelected,
                                    onCheckedChange = { onToggleAllOpen(selectableOpenKeys, it) },
                                )
                                Text(
                                    text = "All",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFF1E3A8A),
                                    modifier = Modifier.padding(end = 4.dp),
                                )
                            }
                        }
                    } else null,
                )
            }

            if (unappliedOpen.isEmpty()) {
                item(key = "empty_open") {
                    EmptySectionMessage("No open unapplied roles match the current filter.")
                }
            } else {
                items(unappliedOpen, key = { "open_${it.key}_${it.n}" }) { role ->
                    val isPending = role.key in pendingRoleKeys
                    OpenRoleCard(
                        role = role,
                        checked = role.key in selectedKeys,
                        isPending = isPending,
                        recommendation = recommendations[role.key],
                        noticeHits = noticeHitsByKey[role.key] ?: 0,
                        cvDiffs = cvDiffs,
                        onToggleChecked = { checked ->
                            if (!isPending) onToggleKey(role.key, checked)
                        },
                        onApplyCv = { cv ->
                            if (!isPending) onApplyRole(role, cv)
                        },
                        onOpenJd = { onOpenJd(role) },
                        onOpenAttachment = onOpenAttachment,
                        onFilterNotices = { onFilterNoticesByCompany(role.company) },
                    )
                }
            }

            // Section 2: Applied
            item(key = "hdr_applied") {
                SectionHeaderRow(
                    title = "APPLIED (${categorized.applied.size})",
                    bgColor = Color(0xFFECFDF5),
                    fgColor = Color(0xFF065F46),
                )
            }

            if (categorized.applied.isEmpty()) {
                item(key = "empty_applied") {
                    EmptySectionMessage("No applied roles yet.")
                }
            } else {
                items(categorized.applied, key = { "applied_${it.key}_${it.n}" }) { role ->
                    val isPending = role.key in pendingRoleKeys
                    AppliedRoleCard(
                        role = role,
                        isPending = isPending,
                        noticeHits = noticeHitsByKey[role.key] ?: 0,
                        onSwitchCv = { newCv, prevCv ->
                            if (!isPending) onSwitchCv(role, newCv, prevCv)
                        },
                        onRequestWithdraw = {
                            if (!isPending) pendingWithdrawRole = role
                        },
                        onOpenJd = { onOpenJd(role) },
                        onOpenAttachment = onOpenAttachment,
                        onFilterNotices = { onFilterNoticesByCompany(role.company) },
                    )
                }
            }

            // Section 3: Closed — Not Applied
            item(key = "hdr_closed") {
                Surface(
                    color = Color(0xFFE2E8F0),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onToggleClosedExpanded() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (closedExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = null,
                                tint = Color(0xFF334155),
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "CLOSED — NOT APPLIED (${categorized.unappliedClosed.size})",
                                color = Color(0xFF334155),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                        Text(
                            text = if (closedExpanded) "Collapse" else "Tap to inspect",
                            color = Color(0xFF64748B),
                            fontSize = 11.sp,
                        )
                    }
                }
            }

            if (closedExpanded) {
                items(categorized.unappliedClosed, key = { "closed_${it.key}_${it.n}" }) { role ->
                    ClosedRoleCard(
                        role = role,
                        onOpenJd = { onOpenJd(role) },
                        onOpenAttachment = onOpenAttachment,
                    )
                }
            }
        }
    }

    pendingWithdrawRole?.let { target ->
        val targetPending = target.key in pendingRoleKeys
        AlertDialog(
            onDismissRequest = { pendingWithdrawRole = null },
            title = { Text("Withdraw application?", fontWeight = FontWeight.Bold) },
            text = { Text("Withdraw your application for ${target.company} (${target.role}) on ERP?") },
            confirmButton = {
                Button(
                    onClick = {
                        if (targetPending) return@Button
                        val r = target
                        pendingWithdrawRole = null
                        onCancelRole(r)
                    },
                    enabled = !targetPending,
                    colors = ButtonDefaults.buttonColors(containerColor = CdcRed),
                ) {
                    Text("Withdraw")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingWithdrawRole = null }) {
                    Text("Keep")
                }
            },
        )
    }
}

@Composable
private fun SectionHeaderRow(
    title: String,
    bgColor: Color,
    fgColor: Color,
    trailingContent: (@Composable () -> Unit)? = null,
) {
    Surface(
        color = bgColor,
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = 12.dp,
                vertical = if (trailingContent != null) 2.dp else 8.dp,
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = title,
                color = fgColor,
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp,
            )
            trailingContent?.invoke()
        }
    }
}

@Composable
private fun EmptySectionMessage(msg: String) {
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = msg,
            color = Color(0xFF94A3B8),
            fontSize = 12.sp,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
private fun OpenRoleCard(
    role: CompanyRole,
    checked: Boolean,
    isPending: Boolean,
    recommendation: RoleMatchRecommendation?,
    noticeHits: Int,
    cvDiffs: CvDiffSummary?,
    onToggleChecked: (Boolean) -> Unit,
    onApplyCv: (CvNumber) -> Unit,
    onOpenJd: () -> Unit,
    onOpenAttachment: (ErpAttachmentRequest) -> Unit,
    onFilterNotices: () -> Unit,
) {
    val ctcFmt = remember(role.ctc, role.currency) { ErpParsers.formatCtcDisplay(role.ctc, role.currency) }
    val bgColor = if (role.urgency == DeadlineUrgency.CRITICAL) Color(0xFFFEF2F2) else Color.White

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            if (role.urgency == DeadlineUrgency.CRITICAL) Color(0xFFFECACA) else Color(0xFFE2E8F0),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = onToggleChecked,
                    enabled = !isPending,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = role.company,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = CdcTextPrimary,
                            modifier = Modifier.weight(1f, fill = false),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (noticeHits > 0) {
                            Surface(
                                color = Color(0xFFFEF3C7),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.clickable { onFilterNotices() },
                            ) {
                                Text(
                                    text = "$noticeHits notice${if (noticeHits > 1) "s" else ""}",
                                    color = Color(0xFF78350F),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }

                    Text(
                        text = role.role,
                        color = CdcBlue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable { onOpenJd() },
                    )
                }

                Box(modifier = Modifier.padding(top = 4.dp)) {
                    DeadlineBadge(urgency = role.urgency, badge = role.deadlineBadge)
                }
            }

            // CTC & Deadline row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = ctcFmt.primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = CdcTextPrimary,
                    )
                    if (ctcFmt.secondary.isNotEmpty()) {
                        Text(
                            text = ctcFmt.secondary,
                            fontSize = 11.sp,
                            color = Color(0xFF64748B),
                        )
                    }
                }
                if (role.deadline.isNotEmpty()) {
                    Text(
                        text = role.deadline,
                        fontSize = 11.sp,
                        color = Color(0xFF64748B),
                    )
                }
            }

            // Official doc chips
            RoleDocChips(role = role, onOpenAttachment = onOpenAttachment)

            // AI Recommendation pill + reason
            if (recommendation != null) {
                Surface(
                    color = Color(0xFFF5F3FF),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Color(0xFFDDD6FE)),
                ) {
                    Column(modifier = Modifier.padding(8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(color = Color(0xFFEDE9FE), shape = RoundedCornerShape(4.dp)) {
                                Text(
                                    text = "AI → CV${recommendation.cv} · ${(recommendation.confidence * 100).toInt()}%",
                                    color = CdcViolet,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
                            val focus = when (recommendation.cv) {
                                1 -> cvDiffs?.cv1
                                2 -> cvDiffs?.cv2
                                else -> cvDiffs?.cv3
                            }.orEmpty()
                            if (focus.isNotBlank()) {
                                Text(
                                    text = focus,
                                    fontSize = 10.sp,
                                    color = Color(0xFF5B21B6),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (recommendation.reason.isNotBlank()) {
                            Text(
                                text = recommendation.reason,
                                fontSize = 11.sp,
                                lineHeight = 15.sp,
                                color = CdcTextMuted,
                                modifier = Modifier.padding(top = 3.dp),
                            )
                        }
                    }
                }
            }

            if (isPending) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CircularProgressIndicator(
                        color = CdcBlue,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Submitting…",
                        color = CdcBlue,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            // Apply CV1 / CV2 / CV3 buttons
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (cv in listOf(1, 2, 3)) {
                    val isRec = recommendation?.cv == cv
                    val (bg, fg, border) = when (cv) {
                        1 -> Triple(Color(0xFFEFF6FF), Color(0xFF1D4ED8), Color(0xFF2563EB))
                        2 -> Triple(Color(0xFFFAF5FF), Color(0xFF7E22CE), Color(0xFF9333EA))
                        else -> Triple(Color(0xFFF0FDFA), Color(0xFF0F766E), Color(0xFF0D9488))
                    }
                    Surface(
                        color = bg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(if (isRec) 2.dp else 1.dp, if (isRec) CdcAmber else border),
                        modifier = Modifier
                            .weight(1f)
                            .alpha(if (isPending) 0.45f else 1f)
                            .clickable(enabled = !isPending) { onApplyCv(cv) },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 8.dp),
                        ) {
                            Text(
                                text = if (isRec) "★ CV$cv" else "Apply CV$cv",
                                color = fg,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AppliedRoleCard(
    role: CompanyRole,
    isPending: Boolean,
    noticeHits: Int,
    onSwitchCv: (CvNumber, CvNumber?) -> Unit,
    onRequestWithdraw: () -> Unit,
    onOpenJd: () -> Unit,
    onOpenAttachment: (ErpAttachmentRequest) -> Unit,
    onFilterNotices: () -> Unit,
) {
    val curCv = role.appliedCv
    val ctcFmt = remember(role.ctc, role.currency) { ErpParsers.formatCtcDisplay(role.ctc, role.currency) }

    Surface(
        color = Color(0xFFF0FDF4).copy(alpha = 0.55f),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, Color(0xFFBBF7D0)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = role.company,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = CdcTextPrimary,
                            modifier = Modifier.weight(1f, fill = false),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (noticeHits > 0) {
                            Surface(
                                color = Color(0xFFFEF3C7),
                                shape = RoundedCornerShape(4.dp),
                                modifier = Modifier.clickable { onFilterNotices() },
                            ) {
                                Text(
                                    text = "$noticeHits notice${if (noticeHits > 1) "s" else ""}",
                                    color = Color(0xFF78350F),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    Text(
                        text = role.role,
                        color = CdcBlue,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        textDecoration = TextDecoration.Underline,
                        modifier = Modifier.clickable { onOpenJd() },
                    )
                    if (role.interviewStatus.isNotBlank()) {
                        Text(
                            text = "Status: ${role.interviewStatus}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = CdcEmerald,
                        )
                    }
                }
                DeadlineBadge(urgency = role.urgency, badge = role.deadlineBadge)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = ctcFmt.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = CdcTextPrimary,
                )
                val badgeBg = when (curCv) {
                    1 -> Color(0xFF1D4ED8)
                    2 -> Color(0xFF7E22CE)
                    3 -> Color(0xFF0F766E)
                    else -> CdcEmerald
                }
                Surface(color = badgeBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                        text = if (curCv != null) "✓ CV$curCv" else "✓ Applied",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }

            RoleDocChips(role = role, onOpenAttachment = onOpenAttachment)

            if (isPending) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    CircularProgressIndicator(
                        color = CdcEmerald,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(14.dp),
                    )
                    Text(
                        text = "Updating…",
                        color = CdcEmerald,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }

            if (role.isOpen) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for (cv in listOf(1, 2, 3).filter { it != curCv }) {
                        OutlinedButton(
                            onClick = { onSwitchCv(cv, curCv) },
                            enabled = !isPending,
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(6.dp),
                        ) {
                            Text("→ CV$cv", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    val switchedFrom = role.switchedFrom
                    if (switchedFrom != null && switchedFrom != curCv) {
                        Surface(
                            color = Color(0xFFFFFBEB),
                            shape = RoundedCornerShape(6.dp),
                            border = BorderStroke(1.dp, CdcAmber),
                            modifier = Modifier
                                .alpha(if (isPending) 0.45f else 1f)
                                .clickable(enabled = !isPending) { onSwitchCv(switchedFrom, null) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(13.dp), tint = Color(0xFF78350F))
                                Text("Undo CV$switchedFrom", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = Color(0xFF78350F))
                            }
                        }
                    }

                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, Color(0xFFFECACA)),
                        modifier = Modifier
                            .alpha(if (isPending) 0.45f else 1f)
                            .clickable(enabled = !isPending) { onRequestWithdraw() },
                    ) {
                        Text(
                            text = "Withdraw",
                            color = CdcRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ClosedRoleCard(
    role: CompanyRole,
    onOpenJd: () -> Unit,
    onOpenAttachment: (ErpAttachmentRequest) -> Unit,
) {
    val ctcFmt = remember(role.ctc, role.currency) { ErpParsers.formatCtcDisplay(role.ctc, role.currency) }
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = role.company,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF334155),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = ctcFmt.primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF64748B),
                )
            }
            Text(
                text = role.role,
                fontSize = 12.sp,
                color = CdcBlue,
                modifier = Modifier.clickable { onOpenJd() },
            )
            RoleDocChips(role = role, onOpenAttachment = onOpenAttachment)
        }
    }
}

@Composable
private fun RoleDocChips(
    role: CompanyRole,
    onOpenAttachment: (ErpAttachmentRequest) -> Unit,
) {
    if (!role.hasJnfDoc && !role.hasComDoc && !role.hasPptDoc) return
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        if (role.hasJnfDoc) {
            DocChip(
                label = "JD PDF",
                icon = Icons.Default.Description,
                bg = Color(0xFFEEF2FF),
                fg = Color(0xFF4338CA),
                border = Color(0xFFC7D2FE),
                onClick = {
                    onOpenAttachment(
                        ErpAttachmentRequest(
                            kind = ErpAttachmentKind.JNF,
                            comId = role.comId,
                            jnfId = role.jnfId,
                            year = role.yop,
                            title = "${role.company} — ${role.role}",
                            subtitle = "Official JNF / JD attachment from ERP",
                            filenameStem = "${role.company}_${role.role}_JD",
                        )
                    )
                },
            )
        }
        if (role.hasComDoc) {
            DocChip(
                label = "Brochure",
                icon = Icons.Default.Business,
                bg = Color(0xFFECFDF5),
                fg = Color(0xFF047857),
                border = Color(0xFFA7F3D0),
                onClick = {
                    onOpenAttachment(
                        ErpAttachmentRequest(
                            kind = ErpAttachmentKind.COM,
                            comId = role.comId,
                            year = role.yop,
                            title = "${role.company} — Company Brochure",
                            subtitle = "Official company overview document from ERP",
                            filenameStem = "${role.company}_Brochure",
                        )
                    )
                },
            )
        }
        if (role.hasPptDoc) {
            DocChip(
                label = "PPT",
                icon = Icons.Default.Slideshow,
                bg = Color(0xFFFFFBEB),
                fg = Color(0xFF92400E),
                border = Color(0xFFFDE68A),
                onClick = {
                    onOpenAttachment(
                        ErpAttachmentRequest(
                            kind = ErpAttachmentKind.PPT,
                            comId = role.comId,
                            year = role.yop,
                            title = "${role.company} — Pre-Placement Deck",
                            subtitle = "Official PPT / presentation file from ERP",
                            filenameStem = "${role.company}_PPT",
                        )
                    )
                },
            )
        }
    }
}

@Composable
private fun DocChip(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    bg: Color,
    fg: Color,
    border: Color,
    onClick: () -> Unit,
) {
    Surface(
        color = bg,
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, border),
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(12.dp))
            Text(label, color = fg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
internal fun DeadlineBadge(urgency: DeadlineUrgency, badge: String) {
    val (bg, fg, border) = when (urgency) {
        DeadlineUrgency.CRITICAL -> Triple(Color(0xFFFEF2F2), Color(0xFFB91C1C), Color(0xFFFECACA))
        DeadlineUrgency.SOON -> Triple(Color(0xFFFFFBEB), Color(0xFF92400E), Color(0xFFFDE68A))
        DeadlineUrgency.OPEN -> Triple(Color(0xFFECFDF5), Color(0xFF047857), Color(0xFFA7F3D0))
        DeadlineUrgency.UPCOMING -> Triple(Color(0xFFEFF6FF), Color(0xFF1D4ED8), Color(0xFFBFDBFE))
        DeadlineUrgency.CLOSED,
        DeadlineUrgency.UNKNOWN -> Triple(Color(0xFFF1F5F9), Color(0xFF64748B), Color(0xFFE2E8F0))
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(99.dp),
        border = BorderStroke(1.dp, border),
    ) {
        Text(
            text = badge,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}
