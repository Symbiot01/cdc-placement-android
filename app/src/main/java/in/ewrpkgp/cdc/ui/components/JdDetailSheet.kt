package `in`.ewrpkgp.cdc.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Business
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.model.CompanyRole
import `in`.ewrpkgp.cdc.data.model.CvDiffSummary
import `in`.ewrpkgp.cdc.data.model.CvNumber
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentKind
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentRequest
import `in`.ewrpkgp.cdc.data.model.JnfDetails
import `in`.ewrpkgp.cdc.data.model.RoleMatchRecommendation
import `in`.ewrpkgp.cdc.ui.theme.CdcAmber
import `in`.ewrpkgp.cdc.ui.theme.CdcBlue
import `in`.ewrpkgp.cdc.ui.theme.CdcEmerald
import `in`.ewrpkgp.cdc.ui.theme.CdcTextMuted
import `in`.ewrpkgp.cdc.ui.theme.CdcTextPrimary
import `in`.ewrpkgp.cdc.ui.theme.CdcViolet
import java.util.Locale

private val SAFE_HTTP_URL_RE = Regex("""^https?://[^\s<>"']+$""", RegexOption.IGNORE_CASE)

private val HIGHLIGHT_COMP_KEYS = listOf(
    Regex("""^1st\s+year\s+ctc$""", RegexOption.IGNORE_CASE) to "1st Year CTC",
    Regex("""^base\s+salary$""", RegexOption.IGNORE_CASE) to "Base Salary",
    Regex("""^gross\b""", RegexOption.IGNORE_CASE) to "Gross (Per Annum)",
    Regex("""^fixed\s+take\s+home""", RegexOption.IGNORE_CASE) to "Fixed Take Home",
    Regex("""^joining\s+bonus""", RegexOption.IGNORE_CASE) to "Joining Bonus",
    Regex("""^relocation\s+bonus""", RegexOption.IGNORE_CASE) to "Relocation Bonus",
    Regex("""^retention\s+bonus""", RegexOption.IGNORE_CASE) to "Retention Bonus",
)

private fun isSafeHttpUrl(raw: String): Boolean {
    val trimmed = raw.trim()
    if (!SAFE_HTTP_URL_RE.matches(trimmed)) return false
    val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return false
    val scheme = uri.scheme?.lowercase(Locale.US)
    return (scheme == "http" || scheme == "https") && !uri.host.isNullOrBlank()
}

private fun openSafeHttpUrl(context: Context, raw: String) {
    val trimmed = raw.trim()
    if (!isSafeHttpUrl(trimmed)) return
    val uri = runCatching { Uri.parse(trimmed) }.getOrNull() ?: return
    runCatching {
        CustomTabsIntent.Builder().build().launchUrl(context, uri)
    }.onFailure {
        runCatching {
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addCategory(Intent.CATEGORY_BROWSABLE)
            }
            context.startActivity(intent)
        }
    }
}

@Composable
fun JdDetailDialog(
    open: Boolean,
    role: CompanyRole?,
    details: JnfDetails?,
    loading: Boolean,
    recommendation: RoleMatchRecommendation?,
    recommendationLoading: Boolean,
    cvDiffs: CvDiffSummary?,
    onDismiss: () -> Unit,
    onApplyRole: (CompanyRole, CvNumber) -> Unit,
    onOpenAttachment: (ErpAttachmentRequest) -> Unit,
    pending: Boolean = false,
) {
    if (!open || role == null) return

    var tabIndex by remember(role.key) { mutableIntStateOf(0) }
    val context = LocalContext.current
    val ctcFmt = remember(role.ctc, role.currency) { ErpParsers.formatCtcDisplay(role.ctc, role.currency) }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 12.dp),
        ) {
            Column {
                // Header
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF8FAFC))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = "${role.company} — ${role.role}",
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = CdcTextPrimary,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (role.applied) {
                                    Surface(color = Color(0xFFD1FAE5), shape = RoundedCornerShape(6.dp)) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = CdcEmerald,
                                                modifier = Modifier.size(12.dp),
                                            )
                                            Text(
                                                text = if (role.appliedCv != null) "CV${role.appliedCv}" else "Applied",
                                                color = Color(0xFF065F46),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                        }
                                    }
                                }
                            }
                            Text(
                                text = "CTC: ${ctcFmt.primary}${if (ctcFmt.secondary.isNotEmpty()) " (${ctcFmt.secondary})" else ""} · ${role.deadlineBadge}",
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = CdcTextMuted,
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Default.Close, contentDescription = "Close")
                        }
                    }

                    // Official ERP document action chips
                    if (role.hasJnfDoc || role.hasComDoc || role.hasPptDoc) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .padding(top = 2.dp)
                                .horizontalScroll(rememberScrollState()),
                        ) {
                            if (role.hasJnfDoc) {
                                Surface(
                                    color = Color(0xFFEEF2FF),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Color(0xFFA5B4FC)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onOpenAttachment(
                                                ErpAttachmentRequest(
                                                    kind = ErpAttachmentKind.JNF,
                                                    comId = role.comId,
                                                    jnfId = role.jnfId,
                                                    year = role.yop,
                                                    title = "${role.company} — ${role.role}",
                                                    subtitle = "Official Job Notification Form / JD file from ERP",
                                                    filenameStem = "${role.company}_${role.role}_JD",
                                                )
                                            )
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Description,
                                            contentDescription = null,
                                            tint = Color(0xFF3730A3),
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "Open Role JD PDF",
                                            color = Color(0xFF3730A3),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                            if (role.hasComDoc) {
                                Surface(
                                    color = Color(0xFFECFDF5),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Color(0xFF6EE7B7)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onOpenAttachment(
                                                ErpAttachmentRequest(
                                                    kind = ErpAttachmentKind.COM,
                                                    comId = role.comId,
                                                    year = role.yop,
                                                    title = "${role.company} — Company Brochure",
                                                    subtitle = "Official company brochure uploaded on ERP",
                                                    filenameStem = "${role.company}_Brochure",
                                                )
                                            )
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Business,
                                            contentDescription = null,
                                            tint = Color(0xFF065F46),
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "Brochure",
                                            color = Color(0xFF065F46),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                            if (role.hasPptDoc) {
                                Surface(
                                    color = Color(0xFFFFFBEB),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Color(0xFFFCD34D)),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable {
                                            onOpenAttachment(
                                                ErpAttachmentRequest(
                                                    kind = ErpAttachmentKind.PPT,
                                                    comId = role.comId,
                                                    year = role.yop,
                                                    title = "${role.company} — Pre-Placement Deck",
                                                    subtitle = "Official PPT / presentation deck uploaded on ERP",
                                                    filenameStem = "${role.company}_PPT",
                                                )
                                            )
                                        },
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.Slideshow,
                                            contentDescription = null,
                                            tint = Color(0xFF78350F),
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "PPT Deck",
                                            color = Color(0xFF78350F),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Body
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    // AI Recommendation Banner
                    if (recommendation != null || recommendationLoading) {
                        Surface(
                            color = Color(0xFFF5F3FF),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, Color(0xFFDDD6FE)),
                        ) {
                            if (recommendationLoading && recommendation == null) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Default.AutoAwesome,
                                        contentDescription = null,
                                        tint = CdcViolet,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Text(
                                        text = "Analyzing which CV fits this JD best…",
                                        color = CdcViolet,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                            } else if (recommendation != null) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = CdcViolet,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Text(
                                            text = "AI Recommends CV${recommendation.cv}",
                                            color = Color(0xFF4C1D95),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                        )
                                        Surface(color = Color(0xFFDDD6FE), shape = RoundedCornerShape(99.dp)) {
                                            Text(
                                                text = "${(recommendation.confidence * 100).toInt()}% fit",
                                                color = Color(0xFF4C1D95),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    val focus = when (recommendation.cv) {
                                        1 -> cvDiffs?.cv1
                                        2 -> cvDiffs?.cv2
                                        else -> cvDiffs?.cv3
                                    }.orEmpty()
                                    if (focus.isNotBlank()) {
                                        Text(
                                            text = "CV${recommendation.cv}: $focus",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = CdcTextMuted,
                                        )
                                    }
                                    if (recommendation.reason.isNotBlank()) {
                                        Text(
                                            text = recommendation.reason,
                                            fontSize = 13.sp,
                                            lineHeight = 19.sp,
                                            color = CdcTextPrimary,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (loading) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(color = CdcBlue)
                            Text(
                                text = "Fetching JD + ERP More Details (CTC breakup, criteria & rounds)…",
                                fontSize = 13.sp,
                                color = CdcTextMuted,
                            )
                        }
                    } else if (details != null) {
                        val allowedDepts = details.allowedDepartments

                        TabRow(selectedTabIndex = tabIndex) {
                            Tab(
                                selected = tabIndex == 0,
                                onClick = { tabIndex = 0 },
                                text = {
                                    Text(
                                        text = "JD & More Details",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                            Tab(
                                selected = tabIndex == 1,
                                onClick = { tabIndex = 1 },
                                text = {
                                    Text(
                                        text = if (allowedDepts.isNotEmpty()) "Company (${allowedDepts.size})" else "Company",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                            )
                        }

                        if (tabIndex == 0) {
                            val compMap = details.compensationDetails.orEmpty()
                            val compEntries = compMap.entries.toList()
                            val usedKeys = mutableSetOf<String>()
                            val kpiCards = mutableListOf<Triple<String, String, String>>()
                            for ((pattern, title) in HIGHLIGHT_COMP_KEYS) {
                                val hit = compEntries.firstOrNull { pattern.containsMatchIn(it.key) }
                                if (hit != null) {
                                    usedKeys.add(hit.key)
                                    val clean = hit.value.trim()
                                    if (Regex("""^\d{4,12}(\.\d+)?$""").matches(clean)) {
                                        val fmt = ErpParsers.formatCtcDisplay(clean, role.currency)
                                        kpiCards.add(Triple(title, fmt.primary, fmt.secondary))
                                    } else {
                                        kpiCards.add(Triple(title, clean, ""))
                                    }
                                }
                            }
                            val narrativeComp = compEntries.filter { it.key !in usedKeys }

                            if (kpiCards.isNotEmpty()) {
                                SectionLabel("Compensation Breakdown")
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (pair in kpiCards.chunked(2)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            for ((title, primary, secondary) in pair) {
                                                Surface(
                                                    color = Color(0xFFECFDF5).copy(alpha = 0.6f),
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(12.dp),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                                    ) {
                                                        Text(
                                                            text = title.uppercase(Locale.US),
                                                            fontSize = 10.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = CdcTextMuted,
                                                        )
                                                        Text(
                                                            text = primary,
                                                            fontSize = 14.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = CdcTextPrimary,
                                                        )
                                                        if (secondary.isNotEmpty()) {
                                                            Text(
                                                                text = secondary,
                                                                fontSize = 11.sp,
                                                                color = Color(0xFF64748B),
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }

                            if (narrativeComp.isNotEmpty()) {
                                KeyValueBlock(narrativeComp.map { it.key to it.value })
                            }

                            val fieldEntries = details.fields.entries
                                .filter { (k, v) -> v.isNotBlank() && !(k.contains("cgpa", ignoreCase = true) && v.trim() == "0.0") }
                                .map { it.key to it.value }
                            if (fieldEntries.isNotEmpty()) {
                                SectionLabel("Job Profile")
                                KeyValueBlock(fieldEntries)
                            }

                            if (details.jdText.isNotBlank()) {
                                SectionLabel("Job Description")
                                Surface(
                                    color = Color(0xFFF8FAFC),
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    FormattedBulletLines(
                                        text = details.jdText,
                                        modifier = Modifier.padding(14.dp),
                                    )
                                }
                            }

                            val eligEntries = details.eligibilityDetails.orEmpty().entries.map { it.key to it.value }
                            if (eligEntries.isNotEmpty()) {
                                SectionLabel("Eligibility, Skills & Other Details")
                                KeyValueBlock(eligEntries)
                            }

                            val selEntries = details.selectionDetails.orEmpty().entries.toList()
                            if (selEntries.isNotEmpty()) {
                                SectionLabel("Selection Process")
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    for (pair in selEntries.chunked(2)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            for ((k, v) in pair) {
                                                val yes = v.trim().startsWith("yes", ignoreCase = true)
                                                Surface(
                                                    color = if (yes) Color(0xFFEFF6FF) else Color(0xFFF8FAFC),
                                                    shape = RoundedCornerShape(10.dp),
                                                    border = BorderStroke(1.dp, if (yes) Color(0xFFBFDBFE) else Color(0xFFE2E8F0)),
                                                    modifier = Modifier.weight(1f),
                                                ) {
                                                    Column(
                                                        modifier = Modifier.padding(10.dp),
                                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                                    ) {
                                                        Text(
                                                            text = k,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = CdcTextMuted,
                                                        )
                                                        Text(
                                                            text = v,
                                                            fontSize = 13.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = if (yes) Color(0xFF1E3A8A) else CdcTextMuted,
                                                        )
                                                    }
                                                }
                                            }
                                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                                        }
                                    }
                                }
                            }
                        } else {
                            val comEntries = details.companyDetails.orEmpty().entries.map { it.key to it.value }
                            if (comEntries.isNotEmpty()) {
                                SectionLabel("Company Overview")
                                Surface(
                                    color = Color.White,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(12.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        for ((k, v) in comEntries) {
                                            val trimmed = v.trim()
                                            val clickableUrl = isSafeHttpUrl(trimmed)
                                            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                Text(
                                                    text = k,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = CdcTextMuted,
                                                )
                                                if (clickableUrl) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                        modifier = Modifier.clickable {
                                                            openSafeHttpUrl(context, trimmed)
                                                        },
                                                    ) {
                                                        Text(
                                                            text = trimmed,
                                                            fontSize = 13.sp,
                                                            color = CdcBlue,
                                                            textDecoration = TextDecoration.Underline,
                                                            modifier = Modifier.weight(1f, fill = false),
                                                        )
                                                        Icon(
                                                            Icons.AutoMirrored.Filled.OpenInNew,
                                                            contentDescription = "Open link",
                                                            tint = CdcBlue,
                                                            modifier = Modifier.size(14.dp),
                                                        )
                                                    }
                                                } else {
                                                    Text(
                                                        text = v,
                                                        fontSize = 13.sp,
                                                        lineHeight = 19.sp,
                                                        color = CdcTextPrimary,
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (allowedDepts.isNotEmpty()) {
                                SectionLabel("Eligible Departments & Degrees (${allowedDepts.size})")
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    for (dept in allowedDepts) {
                                        Surface(
                                            color = Color(0xFFF8FAFC),
                                            shape = RoundedCornerShape(8.dp),
                                            border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Text(
                                                text = dept,
                                                fontSize = 12.sp,
                                                lineHeight = 17.sp,
                                                color = CdcTextPrimary,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        Text("Could not load JNF details.", color = Color(0xFF94A3B8), fontSize = 13.sp)
                    }
                }

                // Footer Quick Apply
                if (!role.applied && role.isOpen) {
                    HorizontalDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFFF8FAFC))
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (pending) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = CdcBlue,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Submitting…",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CdcBlue,
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (cv in listOf(1, 2, 3)) {
                                val isRec = recommendation?.cv == cv
                                Button(
                                    onClick = {
                                        if (!pending) {
                                            onApplyRole(role, cv)
                                            onDismiss()
                                        }
                                    },
                                    enabled = !pending,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isRec) CdcViolet else CdcBlue,
                                    ),
                                    border = if (isRec && !pending) BorderStroke(2.dp, CdcAmber) else null,
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(
                                        text = if (isRec) "★ CV$cv" else "Apply CV$cv",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text.uppercase(Locale.US),
        fontSize = 11.sp,
        fontWeight = FontWeight.ExtraBold,
        color = CdcTextMuted,
        letterSpacing = 0.6.sp,
    )
}

@Composable
private fun KeyValueBlock(entries: List<Pair<String, String>>) {
    Surface(
        color = Color.White,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            entries.forEachIndexed { idx, (k, v) ->
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(k, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = CdcTextMuted)
                    FormattedBulletLines(v)
                }
                if (idx < entries.lastIndex) {
                    HorizontalDivider(color = Color(0xFFF1F5F9))
                }
            }
        }
    }
}

@Composable
private fun FormattedBulletLines(text: String, modifier: Modifier = Modifier) {
    val lines = remember(text) { text.split('\n') }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(5.dp)) {
        for (raw in lines) {
            val trimmed = raw.trim()
            when {
                trimmed.isEmpty() -> Spacer(Modifier.height(4.dp))
                trimmed.startsWith("• ") || trimmed.startsWith("- ") -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("•", color = CdcBlue, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                        Text(trimmed.drop(2), fontSize = 13.sp, lineHeight = 19.sp, color = CdcTextPrimary)
                    }
                }
                trimmed.startsWith("◦ ") -> {
                    Row(
                        modifier = Modifier.padding(start = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text("◦", color = CdcTextMuted, fontSize = 13.sp)
                        Text(trimmed.drop(2), fontSize = 13.sp, lineHeight = 19.sp, color = CdcTextMuted)
                    }
                }
                else -> Text(trimmed, fontSize = 13.sp, lineHeight = 19.sp, color = CdcTextPrimary)
            }
        }
    }
}
