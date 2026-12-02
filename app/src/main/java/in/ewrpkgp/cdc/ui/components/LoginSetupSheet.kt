package `in`.ewrpkgp.cdc.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import `in`.ewrpkgp.cdc.data.erp.ErpParsers
import `in`.ewrpkgp.cdc.data.model.GmailOtpAccount
import `in`.ewrpkgp.cdc.data.model.LoginProfile
import `in`.ewrpkgp.cdc.data.model.SecuritySlot
import `in`.ewrpkgp.cdc.ui.theme.CdcBlue
import `in`.ewrpkgp.cdc.ui.theme.CdcCardBorder
import `in`.ewrpkgp.cdc.ui.theme.CdcEmerald
import `in`.ewrpkgp.cdc.ui.theme.CdcNavy
import `in`.ewrpkgp.cdc.ui.theme.CdcNavyLight
import `in`.ewrpkgp.cdc.ui.theme.CdcRed
import `in`.ewrpkgp.cdc.ui.theme.CdcTextMuted
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun LoginSetupDialog(
    open: Boolean,
    initialProfile: LoginProfile,
    initialRememberSecrets: Boolean,
    gmailAccount: GmailOtpAccount,
    gmailClientIdConfigured: Boolean,
    customGmailClientId: String,
    gmailConnecting: Boolean,
    backgroundSyncEnabled: Boolean,
    notificationsPermissionGranted: Boolean,
    lastPollEpochMs: Long,
    lastPollSummary: String,
    pollingNow: Boolean,
    onDismiss: () -> Unit,
    onFetchQuestions: suspend (String) -> List<String>,
    onSaveProfile: (LoginProfile, Boolean, Boolean) -> Unit,
    onClearSecrets: () -> Unit,
    onConnectGmail: () -> Unit,
    onDisconnectGmail: () -> Unit,
    onToggleGmail: (Boolean) -> Unit,
    onUpdateCustomClientId: (String) -> Unit,
    onToggleBackgroundSync: (Boolean) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRunPollNow: () -> Unit,
    onNotify: (String) -> Unit,
) {
    if (!open) return

    val focusManager = LocalFocusManager.current
    var rollno by remember(open, initialProfile) { mutableStateOf(initialProfile.rollno) }
    var password by remember(open, initialProfile) { mutableStateOf(initialProfile.password) }
    var showPassword by remember(open) { mutableStateOf(false) }
    var slots by remember(open, initialProfile) {
        mutableStateOf(
            initialProfile.slots.let { list ->
                val padded = list.toMutableList()
                while (padded.size < 3) padded.add(SecuritySlot())
                padded.take(3)
            }
        )
    }
    var showAnswers by remember(open) { mutableStateOf(List(3) { false }) }
    var rememberSecrets by remember(open, initialRememberSecrets) {
        mutableStateOf(initialRememberSecrets)
    }
    var fetching by remember { mutableStateOf(false) }
    var showAdvancedClientId by remember(open) { mutableStateOf(false) }
    var clientIdInput by remember(customGmailClientId) { mutableStateOf(customGmailClientId) }
    val scope = rememberCoroutineScope()

    fun fetchQuestions() {
        val cleanRoll = rollno.trim()
        if (cleanRoll.isEmpty()) {
            onNotify("Enter a roll number first.")
            return
        }
        scope.launch {
            fetching = true
            try {
                val questions = onFetchQuestions(cleanRoll)
                if (questions.size < 3) {
                    onNotify("ERP did not return all 3 security questions.")
                    return@launch
                }
                slots = questions.take(3).map { q ->
                    val cleanQ = ErpParsers.normalizeQuestion(q)
                    val existing = slots.firstOrNull {
                        ErpParsers.normalizeQuestion(it.question).equals(cleanQ, ignoreCase = true)
                    }
                    SecuritySlot(
                        question = cleanQ,
                        answer = existing?.answer.orEmpty(),
                        use = existing?.use ?: true,
                    )
                }
                onNotify("Fetched all 3 security questions from ERP.")
            } catch (err: Throwable) {
                onNotify("Question fetch failed: ${err.message ?: "Error"}")
            } finally {
                fetching = false
            }
        }
    }

    fun buildValidated(): LoginProfile? {
        val cleanRoll = rollno.trim()
        if (cleanRoll.isEmpty() || password.isEmpty()) {
            onNotify("Roll number and password are required.")
            return null
        }
        if (slots.count { it.question.isNotBlank() } < 3) {
            onNotify("Tap Fetch Qs to load all 3 security questions first.")
            return null
        }
        if (slots.none { it.use && it.answer.isNotBlank() }) {
            onNotify("At least one question must be marked Use and have an answer.")
            return null
        }
        val missing = slots.firstOrNull { it.use && it.question.isNotBlank() && it.answer.isBlank() }
        if (missing != null) {
            onNotify("A used question has no answer. Fill it or uncheck Use to skip it.")
            return null
        }
        return LoginProfile(rollno = cleanRoll, password = password, slots = slots)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            Column {
                // Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CdcNavyLight)
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Android Keystore Encrypted (Never sent to server)",
                            color = Color(0xFF93C5FD),
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "ERP Login & Auto-OTP Setup",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                // Scrollable Body
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    // STEP 1: ERP Credentials & Security Questions
                    StepSectionHeader(
                        stepLabel = "STEP 1",
                        title = "ERP Credentials & Security Questions",
                    )

                    // Roll Number + Fetch Questions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = rollno,
                            onValueChange = { rollno = it },
                            label = { Text("Roll Number") },
                            placeholder = { Text("e.g. 22NA30028") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Next) }
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedButton(
                            onClick = { fetchQuestions() },
                            enabled = !fetching,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .padding(top = 6.dp)
                                .height(52.dp),
                        ) {
                            if (fetching) {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(15.dp))
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (fetching) "Fetching" else "Fetch Qs",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                            )
                        }
                    }

                    // ERP Password
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text("ERP Password") },
                        singleLine = true,
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Next) }
                        ),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showPassword) "Hide ERP password" else "Show ERP password",
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text(
                        text = "ERP rotates 3 security questions. Toggle Use off for any question you want login to skip.",
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = CdcTextMuted,
                    )

                    // 3 Security Question Slots
                    slots.forEachIndexed { idx, slot ->
                        val isAnswerVisible = showAnswers.getOrElse(idx) { false }
                        val slotStatus = when {
                            !slot.use -> SlotStatus.SKIPPED
                            slot.question.isNotBlank() && slot.answer.isNotBlank() -> SlotStatus.READY
                            else -> SlotStatus.NEEDS_ANSWER
                        }

                        Surface(
                            color = Color(0xFFF8FAFC),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(1.dp, CdcCardBorder),
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = slot.question.ifBlank { "Question ${idx + 1} — tap Fetch Qs" },
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (slot.question.isNotBlank()) CdcNavyLight else Color(0xFF94A3B8),
                                        modifier = Modifier.weight(1f),
                                    )
                                    SlotStatusPill(status = slotStatus)
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    OutlinedTextField(
                                        value = slot.answer,
                                        onValueChange = { ans ->
                                            slots = slots.mapIndexed { i, s ->
                                                if (i == idx) s.copy(answer = ans) else s
                                            }
                                        },
                                        placeholder = { Text("Security answer", fontSize = 12.sp) },
                                        singleLine = true,
                                        visualTransformation = if (isAnswerVisible) {
                                            VisualTransformation.None
                                        } else {
                                            PasswordVisualTransformation()
                                        },
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.Password,
                                            imeAction = if (idx < 2) ImeAction.Next else ImeAction.Done,
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onNext = { focusManager.moveFocus(FocusDirection.Next) },
                                            onDone = { focusManager.clearFocus() },
                                        ),
                                        trailingIcon = {
                                            IconButton(
                                                onClick = {
                                                    showAnswers = showAnswers.mapIndexed { i, visible ->
                                                        if (i == idx) !visible else visible
                                                    }
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = if (isAnswerVisible) {
                                                        Icons.Default.VisibilityOff
                                                    } else {
                                                        Icons.Default.Visibility
                                                    },
                                                    contentDescription = if (isAnswerVisible) {
                                                        "Hide security answer ${idx + 1}"
                                                    } else {
                                                        "Show security answer ${idx + 1}"
                                                    },
                                                )
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .clickable {
                                                slots = slots.mapIndexed { i, s ->
                                                    if (i == idx) s.copy(use = !s.use) else s
                                                }
                                            }
                                            .padding(horizontal = 2.dp),
                                    ) {
                                        Checkbox(
                                            checked = slot.use,
                                            onCheckedChange = { chk ->
                                                slots = slots.mapIndexed { i, s ->
                                                    if (i == idx) s.copy(use = chk) else s
                                                }
                                            },
                                        )
                                        Text(
                                            text = "Use",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (slot.use) CdcNavy else CdcTextMuted,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Remember secrets checkbox
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { rememberSecrets = !rememberSecrets },
                    ) {
                        Checkbox(checked = rememberSecrets, onCheckedChange = { rememberSecrets = it })
                        Text(
                            text = "Remember password & answers securely in Android Keystore",
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = CdcNavy,
                        )
                    }

                    HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp), color = CdcCardBorder)

                    // STEP 2: Optional Automation & Alerts
                    StepSectionHeader(
                        stepLabel = "STEP 2",
                        title = "Optional Automation & Alerts",
                    )

                    // Gmail Auto-OTP Card
                    Surface(
                        color = Color(0xFFF8FAFC),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CdcCardBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "Gmail Auto-OTP (PKCE OAuth)",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CdcNavy,
                                    )
                                    Text(
                                        text = "Reads only recent ERP 6-digit OTPs. Token stays encrypted on-device.",
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        color = CdcTextMuted,
                                    )
                                }
                                Switch(
                                    checked = gmailAccount.enabled,
                                    onCheckedChange = { checked ->
                                        if (checked && gmailAccount.email.isBlank()) {
                                            onConnectGmail()
                                        } else {
                                            onToggleGmail(checked)
                                        }
                                    },
                                    enabled = !gmailConnecting && gmailClientIdConfigured,
                                )
                            }

                            if (gmailAccount.email.isNotBlank()) {
                                Text(
                                    text = "Connected: ${gmailAccount.email}",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CdcNavyLight,
                                )
                            }

                            if (gmailClientIdConfigured) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = onConnectGmail,
                                        enabled = !gmailConnecting,
                                        colors = ButtonDefaults.buttonColors(containerColor = CdcBlue),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        Icon(Icons.Default.Mail, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = when {
                                                gmailConnecting -> "Waiting for Google…"
                                                gmailAccount.email.isNotBlank() -> "Change account"
                                                else -> "Connect Gmail"
                                            },
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                    if (gmailAccount.email.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = onDisconnectGmail,
                                            enabled = !gmailConnecting,
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                        ) {
                                            Text("Disconnect", fontSize = 12.sp)
                                        }
                                    }
                                }
                            } else {
                                Surface(
                                    color = Color(0xFFFFFBEB),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                                ) {
                                    Text(
                                        text = "Manual OTP works out of the box. Gmail Auto-OTP needs an Android OAuth Client ID (not bundled in this build).",
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        color = Color(0xFF92400E),
                                        modifier = Modifier.padding(10.dp),
                                    )
                                }
                            }

                            // Collapsed "Advanced" toggle for Override Android Client ID
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clickable { showAdvancedClientId = !showAdvancedClientId }
                                    .padding(vertical = 2.dp),
                            ) {
                                Text(
                                    text = "Advanced",
                                    fontSize = 11.sp,
                                    color = CdcBlue,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.width(2.dp))
                                Icon(
                                    imageVector = if (showAdvancedClientId) {
                                        Icons.Default.ExpandLess
                                    } else {
                                        Icons.Default.ExpandMore
                                    },
                                    contentDescription = if (showAdvancedClientId) {
                                        "Collapse advanced OAuth settings"
                                    } else {
                                        "Expand advanced OAuth settings"
                                    },
                                    tint = CdcBlue,
                                    modifier = Modifier.size(16.dp),
                                )
                            }

                            if (showAdvancedClientId) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    OutlinedTextField(
                                        value = clientIdInput,
                                        onValueChange = { clientIdInput = it },
                                        label = { Text("Override Android Client ID", fontSize = 11.sp) },
                                        singleLine = true,
                                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                        keyboardActions = KeyboardActions(
                                            onDone = {
                                                focusManager.clearFocus()
                                                onUpdateCustomClientId(clientIdInput.trim())
                                            }
                                        ),
                                        modifier = Modifier.weight(1f),
                                    )
                                    OutlinedButton(
                                        onClick = {
                                            focusManager.clearFocus()
                                            onUpdateCustomClientId(clientIdInput.trim())
                                        },
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                    ) {
                                        Text("Apply", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }

                    // Background 15-min Notice Poller Card
                    Surface(
                        color = Color(0xFFF8FAFC),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, CdcCardBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                    Text(
                                        text = "15-min Auto-Check & Alerts",
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = CdcNavy,
                                    )
                                    Text(
                                        text = "Checks ERP every 15 mins (re-logs in via Gmail Auto-OTP if needed, notifies on new notices, then logs out cleanly).",
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        color = CdcTextMuted,
                                    )
                                }
                                Switch(
                                    checked = backgroundSyncEnabled,
                                    onCheckedChange = { checked ->
                                        if (checked && !notificationsPermissionGranted) {
                                            onRequestNotificationPermission()
                                        }
                                        onToggleBackgroundSync(checked)
                                    },
                                )
                            }

                            if (!notificationsPermissionGranted) {
                                OutlinedButton(
                                    onClick = onRequestNotificationPermission,
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                ) {
                                    Text("Allow Notification Permission", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Text(
                                    text = "Notifications: Allowed",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = CdcEmerald,
                                )
                            }

                            if (lastPollEpochMs > 0L || lastPollSummary.isNotBlank()) {
                                val timeLabel = if (lastPollEpochMs > 0L) {
                                    SimpleDateFormat("dd MMM, hh:mm a", Locale.ENGLISH).format(Date(lastPollEpochMs))
                                } else ""
                                Text(
                                    text = buildString {
                                        if (timeLabel.isNotEmpty()) append("Last check $timeLabel")
                                        if (lastPollSummary.isNotBlank()) {
                                            if (isNotEmpty()) append(" · ")
                                            append(lastPollSummary)
                                        }
                                    },
                                    fontSize = 11.sp,
                                    color = CdcTextMuted,
                                )
                            }

                            OutlinedButton(
                                onClick = onRunPollNow,
                                enabled = !pollingNow,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            ) {
                                if (pollingNow) {
                                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(13.dp))
                                    Spacer(Modifier.width(6.dp))
                                }
                                Text(
                                    text = if (pollingNow) "Checking ERP…" else "Check notices now",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }

                    // Danger button at the bottom
                    if (initialProfile.hasUsableCredentials()) {
                        TextButton(
                            onClick = onClearSecrets,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                        ) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = null,
                                tint = CdcRed,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text("Wipe saved credentials from device", color = CdcRed, fontSize = 12.sp)
                        }
                    }
                }

                HorizontalDivider(color = CdcCardBorder)

                // Footer Actions
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onDismiss,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Text("Close", maxLines = 1)
                    }
                    Spacer(Modifier.width(6.dp))
                    OutlinedButton(
                        onClick = {
                            focusManager.clearFocus()
                            buildValidated()?.let { onSaveProfile(it, rememberSecrets, false) }
                        },
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text("Save", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    Spacer(Modifier.width(6.dp))
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            buildValidated()?.let { onSaveProfile(it, rememberSecrets, true) }
                        },
                        enabled = !fetching,
                        colors = ButtonDefaults.buttonColors(containerColor = CdcBlue),
                        shape = RoundedCornerShape(8.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text("Save & Open CDC", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

private enum class SlotStatus {
    READY,
    SKIPPED,
    NEEDS_ANSWER,
}

@Composable
private fun StepSectionHeader(
    stepLabel: String,
    title: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Surface(
            color = Color(0xFFDBEAFE),
            shape = RoundedCornerShape(6.dp),
        ) {
            Text(
                text = stepLabel,
                color = CdcBlue,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Text(
            text = title,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            color = CdcNavy,
        )
    }
}

@Composable
private fun SlotStatusPill(status: SlotStatus) {
    val (label, bg, fg) = when (status) {
        SlotStatus.READY -> Triple("Ready", Color(0xFFECFDF5), CdcEmerald)
        SlotStatus.SKIPPED -> Triple("Skipped", Color(0xFFF1F5F9), CdcTextMuted)
        SlotStatus.NEEDS_ANSWER -> Triple("Needs answer", Color(0xFFFFFBEB), Color(0xFFB45309))
    }
    Surface(
        color = bg,
        shape = RoundedCornerShape(999.dp),
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
