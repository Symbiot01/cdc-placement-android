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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DoneAll
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.MarkEmailUnread
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.model.CompanyRole
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentKind
import `in`.ewrpkgp.cdc.data.model.ErpAttachmentRequest
import `in`.ewrpkgp.cdc.data.model.PlacementNotice
import `in`.ewrpkgp.cdc.ui.state.NoticeQuickFilter
import `in`.ewrpkgp.cdc.ui.theme.CdcBlue
import `in`.ewrpkgp.cdc.ui.theme.CdcEmerald
import `in`.ewrpkgp.cdc.ui.theme.CdcTextMuted
import `in`.ewrpkgp.cdc.ui.theme.CdcTextPrimary
import `in`.ewrpkgp.cdc.ui.theme.CdcViolet
import java.util.Locale

private val URL_TOKEN_RE = Regex("""https?://[^\s<>"']+""", RegexOption.IGNORE_CASE)
private val SAFE_HTTP_URL_RE = Regex("""^https?://[^\s<>"']+$""", RegexOption.IGNORE_CASE)

private val NOTICE_CATEGORY_BUCKETS = listOf("Shortlist", "Interview", "Test")

private fun matchesCategoryBucket(category: String, bucket: String): Boolean {
    val low = category.lowercase(Locale.US)
    return when (bucket) {
        "Shortlist" -> "shortlist" in low || "selection" in low || "offer" in low
        "Interview" -> "interview" in low || "gd" in low || "schedule" in low
        "Test" -> "test" in low || "assessment" in low || "coding" in low
        else -> false
    }
}

private fun openSafeNoticeUrl(context: Context, rawUrl: String) {
    val candidate = rawUrl.trim()
    if (!SAFE_HTTP_URL_RE.matches(candidate)) return
    val uri = runCatching { Uri.parse(candidate) }.getOrNull() ?: return
    val scheme = uri.scheme?.lowercase(Locale.US)
    if (scheme != "http" && scheme != "https") return
    if (uri.host.isNullOrBlank()) return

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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoticesTab(
    notices: List<PlacementNotice>,
    matchedAppliedById: Map<String, CompanyRole>,
    readIds: Set<String>,
    search: String,
    quickFilter: NoticeQuickFilter,
    onSearchChange: (String) -> Unit,
    onFilterChange: (NoticeQuickFilter) -> Unit,
    onMarkRead: (String) -> Unit,
    onMarkAllRead: () -> Unit,
    onOpenAttachment: (ErpAttachmentRequest) -> Unit,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    expandedIds: Set<String> = emptySet(),
    onToggleExpand: (String) -> Unit = {},
    onMarkUnread: (String) -> Unit = {},
    onOpenRole: (CompanyRole) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var selectedCategory by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current

    val unreadCount = remember(notices, readIds) { notices.count { it.id !in readIds } }
    val attachmentCount = remember(notices) { notices.count { it.hasAttachment } }
    val appliedNoticeCount = matchedAppliedById.size
    val categoryCounts = remember(notices) {
        NOTICE_CATEGORY_BUCKETS.mapNotNull { cat ->
            val count = notices.count { matchesCategoryBucket(it.category, cat) }
            if (count > 0) cat to count else null
        }
    }
    val activeCategory = selectedCategory?.takeIf { cat ->
        categoryCounts.any { it.first == cat }
    }

    val filtered = remember(notices, search, quickFilter, activeCategory, readIds, matchedAppliedById) {
        val q = search.trim().lowercase(Locale.US)
        notices.filter { n ->
            when (quickFilter) {
                NoticeQuickFilter.UNREAD -> if (n.id in readIds) return@filter false
                NoticeQuickFilter.ATTACHMENTS -> if (!n.hasAttachment) return@filter false
                NoticeQuickFilter.APPLIED -> if (!matchedAppliedById.containsKey(n.id)) return@filter false
                NoticeQuickFilter.ALL -> Unit
            }
            if (activeCategory != null && !matchesCategoryBucket(n.category, activeCategory)) {
                return@filter false
            }
            if (q.isEmpty()) return@filter true
            n.company.lowercase(Locale.US).contains(q) ||
                n.category.lowercase(Locale.US).contains(q) ||
                n.notice.lowercase(Locale.US).contains(q) ||
                ErpParsers.doesNoticeMatchCompany(n.company, q)
        }
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "notices_toolbar") {
                Surface(
                    color = Color.White,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = search,
                                onValueChange = onSearchChange,
                                placeholder = {
                                    Text(
                                        text = "Search ${notices.size} notices…",
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                textStyle = TextStyle(fontSize = 13.sp, color = CdcTextPrimary),
                                leadingIcon = {
                                    Icon(
                                        Icons.Default.Search,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                },
                                trailingIcon = {
                                    if (search.isNotEmpty()) {
                                        IconButton(onClick = { onSearchChange("") }) {
                                            Icon(
                                                Icons.Default.Close,
                                                contentDescription = "Clear search",
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                            )

                            OutlinedButton(
                                onClick = onMarkAllRead,
                                enabled = unreadCount > 0,
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 12.dp),
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Icon(
                                    Icons.Default.DoneAll,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (unreadCount > 0) "Read ($unreadCount)" else "All read",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val pills = listOf(
                                NoticeQuickFilter.ALL to "All (${notices.size})",
                                NoticeQuickFilter.UNREAD to "Unread ($unreadCount)",
                                NoticeQuickFilter.ATTACHMENTS to "With File ($attachmentCount)",
                                NoticeQuickFilter.APPLIED to "My Applied ($appliedNoticeCount)",
                            )
                            for ((id, label) in pills) {
                                FilterChip(
                                    selected = quickFilter == id,
                                    onClick = { onFilterChange(id) },
                                    label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                                    leadingIcon = if (id == NoticeQuickFilter.ATTACHMENTS) {
                                        {
                                            Icon(
                                                Icons.Default.AttachFile,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp),
                                            )
                                        }
                                    } else null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = CdcBlue,
                                        selectedLabelColor = Color.White,
                                        selectedLeadingIconColor = Color.White,
                                    ),
                                )
                            }

                            for ((category, count) in categoryCounts) {
                                val selectedBg = when (category) {
                                    "Shortlist" -> CdcEmerald
                                    "Interview" -> Color(0xFFB45309)
                                    "Test" -> CdcViolet
                                    else -> CdcBlue
                                }
                                FilterChip(
                                    selected = activeCategory == category,
                                    onClick = {
                                        selectedCategory = if (selectedCategory == category) null else category
                                    },
                                    label = {
                                        Text(
                                            text = "$category ($count)",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = selectedBg,
                                        selectedLabelColor = Color.White,
                                    ),
                                )
                            }
                        }
                    }
                }
            }

            if (search.isNotBlank()) {
                item(key = "notices_active_filter_banner") {
                    Surface(
                        color = Color(0xFFFFFBEB),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Default.FilterList,
                                contentDescription = null,
                                tint = Color(0xFFB45309),
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = "Filtering notices: \"${search.trim()}\"",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color(0xFF92400E),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                color = Color(0xFFFEF3C7),
                                shape = RoundedCornerShape(6.dp),
                                border = BorderStroke(1.dp, Color(0xFFF59E0B)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable { onSearchChange("") },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = null,
                                        tint = Color(0xFF92400E),
                                        modifier = Modifier.size(13.dp),
                                    )
                                    Text(
                                        text = "Clear",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF92400E),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (filtered.isEmpty()) {
                item(key = "notices_empty") {
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = "No placement notices match the current filter.",
                            color = Color(0xFF94A3B8),
                            fontSize = 13.sp,
                            modifier = Modifier.padding(20.dp),
                        )
                    }
                }
            } else {
                items(filtered, key = { "notice_${it.id}_${it.n}" }) { notice ->
                    val isUnread = notice.id !in readIds
                    val isExpanded = notice.id in expandedIds
                    val matchedApplied = matchedAppliedById[notice.id]

                    val borderColor = when {
                        matchedApplied != null -> Color(0xFF6EE7B7)
                        isUnread -> Color(0xFF93C5FD)
                        else -> Color(0xFFE2E8F0)
                    }
                    val bg = when {
                        matchedApplied != null -> Color(0xFFECFDF5).copy(alpha = 0.55f)
                        isUnread -> Color(0xFFEFF6FF).copy(alpha = 0.45f)
                        else -> Color.White
                    }

                    Surface(
                        color = bg,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, borderColor),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                if (isUnread) onMarkRead(notice.id)
                                onToggleExpand(notice.id)
                            },
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (isUnread) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(CdcBlue),
                                        )
                                    }
                                    Text(
                                        text = notice.company,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CdcTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }

                                Spacer(Modifier.width(8.dp))

                                Text(
                                    text = notice.whenText,
                                    fontSize = 11.sp,
                                    color = Color(0xFF64748B),
                                    maxLines = 1,
                                )
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                            ) {
                                if (matchedApplied != null) {
                                    Surface(
                                        color = Color(0xFFD1FAE5),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, Color(0xFF6EE7B7)),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { onOpenRole(matchedApplied) },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.CheckCircle,
                                                contentDescription = null,
                                                tint = CdcEmerald,
                                                modifier = Modifier.size(12.dp),
                                            )
                                            Text(
                                                text = if (matchedApplied.appliedCv != null) {
                                                    "Applied · CV${matchedApplied.appliedCv} · JD"
                                                } else {
                                                    "Applied · JD"
                                                },
                                                color = Color(0xFF065F46),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                            Icon(
                                                Icons.AutoMirrored.Filled.OpenInNew,
                                                contentDescription = "Open role JD",
                                                tint = Color(0xFF065F46),
                                                modifier = Modifier.size(11.dp),
                                            )
                                        }
                                    }
                                }

                                CategoryPill(notice.category)

                                if (notice.hasAttachment) {
                                    Surface(
                                        color = Color(0xFFEFF6FF),
                                        shape = RoundedCornerShape(6.dp),
                                        border = BorderStroke(1.dp, Color(0xFF93C5FD)),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable {
                                                if (isUnread) onMarkRead(notice.id)
                                                onOpenAttachment(
                                                    ErpAttachmentRequest(
                                                        kind = ErpAttachmentKind.NOTICE,
                                                        id = notice.id,
                                                        year = notice.attachmentYear,
                                                        title = "${notice.company} — ${notice.category}",
                                                        subtitle = "Placement Notice #${notice.id}${if (notice.whenText.isNotBlank()) " · ${notice.whenText}" else ""}",
                                                        filenameStem = "Notice_${notice.id}_${notice.company}_${notice.category}",
                                                    )
                                                )
                                            },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.Description,
                                                contentDescription = null,
                                                tint = Color(0xFF1E40AF),
                                                modifier = Modifier.size(13.dp),
                                            )
                                            Text(
                                                text = "Attachment",
                                                color = Color(0xFF1E40AF),
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.ExtraBold,
                                            )
                                        }
                                    }
                                }
                            }

                            if (isExpanded) {
                                Surface(
                                    color = Color(0xFFF8FAFC),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    LinkifiedNoticeText(
                                        text = notice.notice,
                                        onOpenUrl = { url -> openSafeNoticeUrl(context, url) },
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(
                                        text = if (notice.by.isNotBlank()) "Posted by ${notice.by}" else "",
                                        fontSize = 11.sp,
                                        color = Color(0xFF64748B),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(
                                        onClick = {
                                            onMarkUnread(notice.id)
                                            onToggleExpand(notice.id)
                                        },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                    ) {
                                        Icon(
                                            Icons.Default.MarkEmailUnread,
                                            contentDescription = null,
                                            tint = CdcBlue,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(Modifier.width(4.dp))
                                        Text(
                                            text = "Mark unread",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = CdcBlue,
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = notice.preview,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = CdcTextMuted,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryPill(category: String) {
    val low = category.lowercase(Locale.US)
    val (bg, fg) = when {
        "shortlist" in low || "selection" in low || "offer" in low -> Color(0xFFECFDF5) to Color(0xFF065F46)
        "interview" in low || "gd" in low || "schedule" in low -> Color(0xFFFFFBEB) to Color(0xFF78350F)
        "test" in low || "assessment" in low || "coding" in low -> Color(0xFFFAF5FF) to Color(0xFF6B21A8)
        "ppt" in low || "workshop" in low || "talk" in low -> Color(0xFFF0F9FF) to Color(0xFF075985)
        "urgent" in low || "deadline" in low -> Color(0xFFFEF2F2) to Color(0xFFB91C1C)
        else -> Color(0xFFF1F5F9) to Color(0xFF334155)
    }
    Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
        Text(
            text = category,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun LinkifiedNoticeText(
    text: String,
    onOpenUrl: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnOpenUrl by rememberUpdatedState(onOpenUrl)
    val annotated = remember(text) {
        buildAnnotatedString {
            append(text)
            for (match in URL_TOKEN_RE.findAll(text)) {
                val (cleanUrl, _) = ErpParsers.splitGluedUrl(match.value)
                if (cleanUrl.isEmpty() || !match.value.startsWith(cleanUrl)) continue
                if (!SAFE_HTTP_URL_RE.matches(cleanUrl)) continue
                val start = match.range.first
                val end = start + cleanUrl.length
                addLink(
                    url = LinkAnnotation.Url(
                        url = cleanUrl,
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = CdcBlue,
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = TextDecoration.Underline,
                            ),
                            pressedStyle = SpanStyle(
                                color = Color(0xFF1E3A8A),
                                fontWeight = FontWeight.SemiBold,
                                textDecoration = TextDecoration.Underline,
                                background = Color(0xFFDBEAFE),
                            ),
                        ),
                        linkInteractionListener = { annotation ->
                            val target = (annotation as? LinkAnnotation.Url)?.url ?: cleanUrl
                            currentOnOpenUrl(target)
                        },
                    ),
                    start = start,
                    end = end,
                )
            }
        }
    }
    Text(
        text = annotated,
        style = TextStyle(fontSize = 13.sp, lineHeight = 19.sp, color = CdcTextPrimary),
        modifier = modifier,
    )
}
