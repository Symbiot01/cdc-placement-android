package `in`.ewrpkgp.cdc.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.model.CompanyRole
import `in`.ewrpkgp.cdc.data.model.CvDiffSummary
import `in`.ewrpkgp.cdc.data.model.CvNumber
import `in`.ewrpkgp.cdc.data.model.RoleMatchRecommendation
import `in`.ewrpkgp.cdc.ui.theme.CdcAmber
import `in`.ewrpkgp.cdc.ui.theme.CdcBlue
import `in`.ewrpkgp.cdc.ui.theme.CdcNavy
import `in`.ewrpkgp.cdc.ui.theme.CdcTextMuted
import `in`.ewrpkgp.cdc.ui.theme.CdcTextPrimary
import `in`.ewrpkgp.cdc.ui.theme.CdcViolet

data class SmartApplyDecision(
    val role: CompanyRole,
    val cv: CvNumber,
)

@Composable
fun SmartApplyReviewDialog(
    open: Boolean,
    roles: List<CompanyRole>,
    recommendations: Map<String, RoleMatchRecommendation>,
    cvDiffs: CvDiffSummary?,
    submitting: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (List<SmartApplyDecision>) -> Unit,
) {
    if (!open) return

    var includedByKey by remember(open, roles, recommendations) {
        mutableStateOf(roles.associate { it.key to true })
    }
    var selectedCvByKey by remember(open, roles, recommendations) {
        mutableStateOf(
            roles.associate { role ->
                val defaultCv = recommendations[role.key]?.cv?.takeIf { it in 1..3 } ?: 1
                role.key to defaultCv
            }
        )
    }

    val includedCount = remember(roles, includedByKey) {
        roles.count { includedByKey[it.key] == true }
    }

    val hasCvSummary = remember(cvDiffs) {
        cvDiffs != null && (cvDiffs.cv1.isNotBlank() || cvDiffs.cv2.isNotBlank() || cvDiffs.cv3.isNotBlank())
    }

    Dialog(
        onDismissRequest = { if (!submitting) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            dismissOnBackPress = !submitting,
            dismissOnClickOutside = !submitting,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .padding(horizontal = 10.dp),
        ) {
            Column {
                // Navy Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CdcNavy)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = CdcAmber,
                            modifier = Modifier.size(18.dp),
                        )
                        Column {
                            Text(
                                text = "Review Smart Apply Plan",
                                color = Color.White,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                text = "$includedCount of ${roles.size} role${if (roles.size == 1) "" else "s"} selected · Override any CV before submitting",
                                color = Color(0xFFCBD5E1),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        enabled = !submitting,
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = if (submitting) Color(0xFF64748B) else Color.White,
                        )
                    }
                }

                // Optional compact CV legend so user can quickly reference CV1/CV2/CV3 focus
                if (hasCvSummary && cvDiffs != null) {
                    Surface(
                        color = Color(0xFFF8FAFC),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            listOf(1 to cvDiffs.cv1, 2 to cvDiffs.cv2, 3 to cvDiffs.cv3).forEach { (num, desc) ->
                                if (desc.isNotBlank()) {
                                    Text(
                                        text = "CV$num: $desc",
                                        fontSize = 11.sp,
                                        color = CdcTextMuted,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = Color(0xFFE2E8F0))
                }

                // Scrollable Role List
                if (roles.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "No open roles selected to submit.",
                            color = CdcTextMuted,
                            fontSize = 13.sp,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .background(Color(0xFFF1F5F9)),
                        contentPadding = PaddingValues(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(roles, key = { "review_${it.key}_${it.n}" }) { role ->
                            val included = includedByKey[role.key] == true
                            val rec = recommendations[role.key]?.takeIf { it.cv in 1..3 }
                            val selectedCv = (selectedCvByKey[role.key] ?: rec?.cv ?: 1).coerceIn(1, 3)

                            SmartApplyRoleRow(
                                role = role,
                                included = included,
                                selectedCv = selectedCv,
                                recommendation = rec,
                                cvDiffs = cvDiffs,
                                submitting = submitting,
                                onToggleIncluded = { checked ->
                                    if (!submitting) {
                                        includedByKey = includedByKey + (role.key to checked)
                                    }
                                },
                                onSelectCv = { cv ->
                                    if (!submitting && cv in 1..3) {
                                        selectedCvByKey = selectedCvByKey + (role.key to cv)
                                    }
                                },
                            )
                        }
                    }
                }

                HorizontalDivider(color = Color(0xFFE2E8F0))

                // Sticky Footer
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF8FAFC))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedButton(
                        onClick = onDismiss,
                        enabled = !submitting,
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text(
                            text = "Cancel",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }

                    Button(
                        onClick = {
                            if (submitting) return@Button
                            val decisions = roles.mapNotNull { role ->
                                if (includedByKey[role.key] != true) return@mapNotNull null
                                val cv = (selectedCvByKey[role.key] ?: 1).coerceIn(1, 3)
                                SmartApplyDecision(role = role, cv = cv)
                            }
                            if (decisions.isNotEmpty()) {
                                onConfirm(decisions)
                            }
                        },
                        enabled = includedCount > 0 && !submitting,
                        colors = ButtonDefaults.buttonColors(containerColor = CdcBlue),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        if (submitting) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "Submitting ($includedCount)…",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                            )
                        } else {
                            Text(
                                text = "Confirm & Submit ($includedCount)",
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
private fun SmartApplyRoleRow(
    role: CompanyRole,
    included: Boolean,
    selectedCv: CvNumber,
    recommendation: RoleMatchRecommendation?,
    cvDiffs: CvDiffSummary?,
    submitting: Boolean,
    onToggleIncluded: (Boolean) -> Unit,
    onSelectCv: (CvNumber) -> Unit,
) {
    val ctcFmt = remember(role.ctc, role.currency) {
        ErpParsers.formatCtcDisplay(role.ctc, role.currency)
    }

    Surface(
        color = if (included) Color.White else Color(0xFFF8FAFC),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (included) Color(0xFFCBD5E1) else Color(0xFFE2E8F0),
        ),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (included) 1f else 0.65f),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Top Row: Checkbox + Company / Role / CTC + Deadline Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Checkbox(
                    checked = included,
                    onCheckedChange = onToggleIncluded,
                    enabled = !submitting,
                )

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(top = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = role.company,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = CdcTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = role.role,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = CdcBlue,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = ctcFmt.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = CdcTextPrimary,
                        )
                        if (ctcFmt.secondary.isNotEmpty()) {
                            Text(
                                text = ctcFmt.secondary,
                                fontSize = 10.sp,
                                color = Color(0xFF64748B),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }

                Box(modifier = Modifier.padding(top = 4.dp)) {
                    DeadlineBadge(urgency = role.urgency, badge = role.deadlineBadge)
                }
            }

            // AI Recommendation Pill + Reason OR Manual Pick Warning
            if (recommendation != null) {
                val pct = (recommendation.confidence * 100).toInt().coerceIn(0, 100)
                val focus = when (recommendation.cv) {
                    1 -> cvDiffs?.cv1
                    2 -> cvDiffs?.cv2
                    else -> cvDiffs?.cv3
                }.orEmpty()

                Surface(
                    color = Color(0xFFF5F3FF),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Color(0xFFDDD6FE)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Surface(color = Color(0xFFEDE9FE), shape = RoundedCornerShape(4.dp)) {
                                Text(
                                    text = "AI → CV${recommendation.cv} · $pct% fit",
                                    color = CdcViolet,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                )
                            }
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
                            )
                        }
                    }
                }
            } else {
                Surface(
                    color = Color(0xFFFFFBEB),
                    shape = RoundedCornerShape(8.dp),
                    border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = null,
                            tint = Color(0xFFB45309),
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "No AI match — pick CV manually",
                            color = Color(0xFF92400E),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }

            // Interactive CV1 / CV2 / CV3 Selector Chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (cv in listOf(1, 2, 3)) {
                    val isSelected = selectedCv == cv
                    val isRecommended = recommendation?.cv == cv
                    val (selectedBg, unselectedBg, accentColor) = when (cv) {
                        1 -> Triple(Color(0xFF1D4ED8), Color(0xFFEFF6FF), Color(0xFF1D4ED8))
                        2 -> Triple(Color(0xFF7E22CE), Color(0xFFFAF5FF), Color(0xFF7E22CE))
                        else -> Triple(Color(0xFF0F766E), Color(0xFFF0FDFA), Color(0xFF0F766E))
                    }
                    Surface(
                        color = if (isSelected) selectedBg else unselectedBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(
                            width = if (isSelected || isRecommended) 1.5.dp else 1.dp,
                            color = if (isRecommended && !isSelected) CdcAmber else accentColor,
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .alpha(if (submitting) 0.5f else 1f)
                            .clickable(enabled = !submitting) { onSelectCv(cv) },
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(vertical = 8.dp),
                        ) {
                            Text(
                                text = when {
                                    isSelected && isRecommended -> "✓ ★ CV$cv"
                                    isSelected -> "✓ CV$cv"
                                    isRecommended -> "★ CV$cv"
                                    else -> "CV$cv"
                                },
                                color = if (isSelected) Color.White else accentColor,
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
