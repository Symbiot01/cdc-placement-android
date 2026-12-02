package `in`.ewrpkgp.cdc.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.ewrpkgp.cdc.data.model.CvDiffSummary
import `in`.ewrpkgp.cdc.data.model.CvNumber
import `in`.ewrpkgp.cdc.data.model.ErpStage
import `in`.ewrpkgp.cdc.ui.theme.CdcAmber
import `in`.ewrpkgp.cdc.ui.theme.CdcBlue
import `in`.ewrpkgp.cdc.ui.theme.CdcCardBorder
import `in`.ewrpkgp.cdc.ui.theme.CdcNavy
import `in`.ewrpkgp.cdc.ui.theme.CdcRed
import `in`.ewrpkgp.cdc.ui.theme.CdcTextMuted
import `in`.ewrpkgp.cdc.ui.theme.CdcTextPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun TopBar(
    rollno: String,
    stage: ErpStage,
    hasSavedLogin: Boolean,
    serverConsent: Boolean?,
    backgroundSyncEnabled: Boolean,
    notificationsPermissionGranted: Boolean,
    isRefreshing: Boolean,
    cvDiffs: CvDiffSummary?,
    onOpenCv: (CvNumber) -> Unit,
    onOpenGuidelines: () -> Unit,
    onRefresh: () -> Unit,
    onEditLogin: () -> Unit,
    onOpenConsent: () -> Unit,
    onToggleBackgroundSync: () -> Unit,
    onLogout: () -> Unit,
    lastSyncedEpochMs: Long = 0L,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    var cvFocusDialogOpen by remember { mutableStateOf(false) }
    val isAuth = stage == ErpStage.AUTHENTICATED

    val syncedTimeLabel = remember(lastSyncedEpochMs) {
        if (lastSyncedEpochMs > 0L) {
            SimpleDateFormat("HH:mm", Locale.ENGLISH).format(Date(lastSyncedEpochMs))
        } else {
            ""
        }
    }

    val subtitleText = remember(rollno, isAuth, syncedTimeLabel) {
        buildString {
            if (rollno.isNotBlank()) append(rollno)
            if (isAuth && syncedTimeLabel.isNotEmpty()) {
                if (isNotEmpty()) append(" · ")
                append("Synced ")
                append(syncedTimeLabel)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(CdcNavy)
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 6.dp),
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(CdcAmber)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "CDC",
                        color = CdcNavy,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    Text(
                        text = "Placement 2026–27",
                        color = Color.White,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitleText.isNotEmpty()) {
                        Text(
                            text = subtitleText,
                            color = Color(0xFFCBD5E1),
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                val (badgeBg, badgeFg, badgeText) = when (stage) {
                    ErpStage.AUTHENTICATED -> Triple(Color(0xFFDCFCE7), Color(0xFF166534), "ON")
                    ErpStage.OTP_SENT -> Triple(Color(0xFFFEF3C7), Color(0xFF92400E), "OTP")
                    ErpStage.UNINITIALIZED -> Triple(Color(0xFFFEE2E2), Color(0xFF991B1B), "OFF")
                }
                Box(
                    modifier = Modifier
                        .padding(end = 2.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(badgeBg)
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = badgeText,
                        color = badgeFg,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                    )
                }

                if (isAuth) {
                    IconButton(
                        onClick = onRefresh,
                        enabled = !isRefreshing,
                        modifier = Modifier.size(44.dp),
                    ) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Refresh ERP",
                                tint = Color.White,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }

                Box {
                    IconButton(
                        onClick = { menuExpanded = true },
                        modifier = Modifier.size(44.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "Menu",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    if (serverConsent == true) "AI Sync: On" else "AI Sync: Ask",
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.Shield, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onOpenConsent()
                            },
                        )

                        DropdownMenuItem(
                            text = {
                                Text(
                                    when {
                                        !notificationsPermissionGranted -> "Alerts: Allow permission"
                                        backgroundSyncEnabled -> "15-min Alerts: On"
                                        else -> "15-min Alerts: Off"
                                    },
                                    fontWeight = FontWeight.SemiBold,
                                )
                            },
                            leadingIcon = {
                                Icon(Icons.Default.NotificationsActive, contentDescription = null)
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleBackgroundSync()
                            },
                        )

                        if (hasSavedLogin || isAuth) {
                            DropdownMenuItem(
                                text = { Text("Edit ERP Login & Gmail") },
                                leadingIcon = {
                                    Icon(Icons.Default.Key, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onEditLogin()
                                },
                            )
                        }

                        if (isAuth) {
                            DropdownMenuItem(
                                text = { Text("CDC Guidelines PDF") },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null)
                                },
                                onClick = {
                                    menuExpanded = false
                                    onOpenGuidelines()
                                },
                            )
                            HorizontalDivider()
                            DropdownMenuItem(
                                text = { Text("Logout of ERP", color = CdcRed) },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.Logout,
                                        contentDescription = null,
                                        tint = CdcRed,
                                    )
                                },
                                onClick = {
                                    menuExpanded = false
                                    onLogout()
                                },
                            )
                        }
                    }
                }
            }
        }

        // Quick CV1 / CV2 / CV3, CV Focus & AI Sync strip when authenticated
        if (isAuth) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp)
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val chipShape = RoundedCornerShape(6.dp)
                for (cv in listOf(1, 2, 3)) {
                    Surface(
                        color = Color.White.copy(alpha = 0.12f),
                        shape = chipShape,
                        modifier = Modifier
                            .clip(chipShape)
                            .border(1.dp, Color.White.copy(alpha = 0.22f), chipShape)
                            .clickable { onOpenCv(cv) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Description,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "CV$cv",
                                color = Color.White,
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }

                if (cvDiffs != null) {
                    Surface(
                        color = CdcAmber.copy(alpha = 0.20f),
                        shape = chipShape,
                        modifier = Modifier
                            .clip(chipShape)
                            .border(1.dp, CdcAmber.copy(alpha = 0.55f), chipShape)
                            .clickable { cvFocusDialogOpen = true },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Info,
                                contentDescription = null,
                                tint = Color(0xFFFDE68A),
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = "CV Focus",
                                color = Color(0xFFFEF3C7),
                                fontSize = 11.sp,
                                lineHeight = 14.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Surface(
                    color = if (serverConsent == true) {
                        Color(0xFF10B981).copy(alpha = 0.22f)
                    } else {
                        Color.White.copy(alpha = 0.10f)
                    },
                    shape = chipShape,
                    modifier = Modifier
                        .clip(chipShape)
                        .border(
                            1.dp,
                            if (serverConsent == true) Color(0xFF34D399).copy(alpha = 0.5f)
                            else Color.White.copy(alpha = 0.22f),
                            chipShape,
                        )
                        .clickable { onOpenConsent() },
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = if (serverConsent == true) Color(0xFFA7F3D0) else Color(0xFFE2E8F0),
                            modifier = Modifier.size(13.dp),
                        )
                        Text(
                            text = if (serverConsent == true) "AI Sync: On" else "AI Sync: Off",
                            color = if (serverConsent == true) Color(0xFFD1FAE5) else Color(0xFFE2E8F0),
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Signature 2dp Amber underline
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .background(CdcAmber)
        )
    }

    if (cvFocusDialogOpen && cvDiffs != null) {
        CvFocusDialog(
            cvDiffs = cvDiffs,
            onPreviewCv = { cv ->
                cvFocusDialogOpen = false
                onOpenCv(cv)
            },
            onDismiss = { cvFocusDialogOpen = false },
        )
    }
}

@Composable
private fun CvFocusDialog(
    cvDiffs: CvDiffSummary,
    onPreviewCv: (CvNumber) -> Unit,
    onDismiss: () -> Unit,
) {
    val entries = listOf(
        1 to cvDiffs.cv1,
        2 to cvDiffs.cv2,
        3 to cvDiffs.cv3,
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Color.White,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = CdcBlue,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "CV Focus Summary",
                    color = CdcNavy,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for ((cvNo, description) in entries) {
                    Surface(
                        color = Color(0xFFF8FAFC),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CdcCardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Surface(
                                    color = Color(0xFFDBEAFE),
                                    shape = RoundedCornerShape(6.dp),
                                ) {
                                    Text(
                                        text = "CV$cvNo",
                                        color = Color(0xFF1E3A8A),
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                    )
                                }

                                OutlinedButton(
                                    onClick = { onPreviewCv(cvNo) },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                    border = BorderStroke(1.dp, CdcCardBorder),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Description,
                                        contentDescription = null,
                                        tint = CdcBlue,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "Preview CV$cvNo",
                                        color = CdcBlue,
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                    )
                                }
                            }

                            Text(
                                text = description.trim().ifEmpty {
                                    "No focus summary available for CV$cvNo."
                                },
                                color = if (description.isNotBlank()) CdcTextPrimary else CdcTextMuted,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Close",
                    color = CdcBlue,
                    fontWeight = FontWeight.Bold,
                )
            }
        },
    )
}
