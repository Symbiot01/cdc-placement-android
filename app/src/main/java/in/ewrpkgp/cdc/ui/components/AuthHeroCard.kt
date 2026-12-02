package `in`.ewrpkgp.cdc.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mail
import androidx.compose.material.icons.filled.NotificationsPaused
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.ewrpkgp.cdc.data.model.ErpStage
import `in`.ewrpkgp.cdc.ui.state.PortalUiState
import `in`.ewrpkgp.cdc.ui.theme.CdcAmber
import `in`.ewrpkgp.cdc.ui.theme.CdcBlue
import `in`.ewrpkgp.cdc.ui.theme.CdcCardBorder
import `in`.ewrpkgp.cdc.ui.theme.CdcEmerald
import `in`.ewrpkgp.cdc.ui.theme.CdcNavy
import `in`.ewrpkgp.cdc.ui.theme.CdcTextMuted
import `in`.ewrpkgp.cdc.ui.theme.CdcTextPrimary

@Composable
fun AuthHeroCard(
    state: PortalUiState,
    onSetupLogin: () -> Unit,
    onSignIn: (forceManual: Boolean) -> Unit,
    onRecheckGmail: () -> Unit,
    onVerifyOtp: (String) -> Unit,
    onResetSession: () -> Unit,
) {
    var otpInput by remember { mutableStateOf("") }
    var manualOverride by remember { mutableStateOf(false) }

    LaunchedEffect(state.suggestedOtp) {
        if (state.suggestedOtp.isNotEmpty()) {
            otpInput = state.suggestedOtp
        }
    }

    val busy = state.resumingSession || state.sendingOtp || state.readingGmailOtp ||
        state.verifyingOtp || state.recovering

    val showManualForm = state.hasSavedLogin && (
        !state.gmailAutoReady ||
            manualOverride ||
            (state.stage == ErpStage.OTP_SENT && !state.readingGmailOtp && !state.verifyingOtp)
        )

    val statusText = when {
        state.statusDetail.isNotBlank() -> state.statusDetail
        state.resumingSession -> "Checking active ERP session…"
        state.recovering -> "Starting a clean ERP session…"
        !state.hasSavedLogin -> "Set up your ERP roll number, password & security answers once. Stored encrypted in Android Keystore."
        state.readingGmailOtp -> "Waiting for ERP OTP email in ${state.gmailAccount.email}…"
        state.verifyingOtp -> "Verifying OTP and opening CDC Placement…"
        state.stage == ErpStage.OTP_SENT && state.gmailAutoReady ->
            "OTP sent. Check ${state.gmailAccount.email} again or enter the 6-digit code below."
        state.stage == ErpStage.OTP_SENT ->
            "Enter the 6-digit OTP from your email to open CDC."
        state.gmailAutoReady ->
            "One-tap Auto-OTP ready. Tap below to open CDC Placement."
        else ->
            "Tap Send OTP, or connect Gmail Auto-OTP in Edit login."
    }

    Surface(
        color = Color.White,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, CdcCardBorder),
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    color = Color(0xFFECFDF5),
                    shape = RoundedCornerShape(99.dp),
                    border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = CdcEmerald,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "Direct HTTPS to ERP · Zero Extension",
                            color = CdcEmerald,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = if (state.hasSavedLogin) "One-Tap CDC Sign In" else "Welcome to CDC Placement",
                    fontSize = 17.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = CdcNavy,
                )
                Text(
                    text = statusText,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = CdcTextMuted,
                )
            }

            ReadinessChecklist(state = state)

            if (!state.hasSavedLogin) {
                Button(
                    onClick = onSetupLogin,
                    enabled = !state.resumingSession,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CdcBlue),
                ) {
                    Icon(Icons.Default.Key, contentDescription = null, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (state.resumingSession) "Checking session…" else "Set up ERP Login",
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else {
                // Primary single-button sign-in
                Button(
                    onClick = {
                        if (state.gmailAutoReady) {
                            manualOverride = false
                            onSignIn(false)
                        } else {
                            onSignIn(true)
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CdcBlue),
                ) {
                    if (busy) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    } else {
                        Icon(
                            imageVector = if (state.gmailAutoReady) Icons.Default.Bolt else Icons.Default.Mail,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                    }

                    val label = when {
                        state.resumingSession -> "Checking session…"
                        state.recovering -> "Resetting session…"
                        state.sendingOtp -> "Requesting OTP…"
                        state.readingGmailOtp -> "Reading Gmail OTP…"
                        state.verifyingOtp -> "Opening CDC…"
                        state.gmailAutoReady -> "Sign in to CDC"
                        else -> "Send OTP"
                    }
                    Text(
                        text = label,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }

                if (state.gmailAutoReady && state.stage == ErpStage.OTP_SENT &&
                    !state.readingGmailOtp && !state.verifyingOtp
                ) {
                    OutlinedButton(
                        onClick = onRecheckGmail,
                        enabled = !busy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp),
                        shape = RoundedCornerShape(10.dp),
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Check Gmail again",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                if (showManualForm) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = otpInput,
                            onValueChange = { raw ->
                                if (raw.length <= 10) otpInput = raw.filter { it.isDigit() }
                            },
                            placeholder = {
                                Text(
                                    text = if (state.readingGmailOtp) "Waiting…" else "6-digit OTP",
                                    fontSize = 13.sp,
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Number,
                                imeAction = ImeAction.Done,
                            ),
                            keyboardActions = KeyboardActions(
                                onDone = { if (otpInput.isNotBlank() && !busy) onVerifyOtp(otpInput) }
                            ),
                            modifier = Modifier.weight(1f),
                        )
                        Button(
                            onClick = { if (otpInput.isNotBlank()) onVerifyOtp(otpInput) },
                            enabled = otpInput.isNotBlank() && !busy,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = CdcAmber,
                                contentColor = CdcNavy,
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Send,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Open CDC",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(
                        onClick = onSetupLogin,
                        enabled = !busy,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Edit login & Gmail",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (state.gmailAutoReady && !showManualForm) {
                        TextButton(
                            onClick = {
                                manualOverride = true
                                onSignIn(true)
                            },
                            enabled = !busy,
                            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = "Manual OTP",
                                fontSize = 12.sp,
                                color = CdcTextMuted,
                                maxLines = 1,
                            )
                        }
                    }
                    TextButton(
                        onClick = onResetSession,
                        enabled = !busy,
                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "Start over",
                            fontSize = 12.sp,
                            color = CdcTextMuted,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadinessChecklist(state: PortalUiState) {
    val alertsActive = state.backgroundSyncEnabled && state.notificationsPermissionGranted
    val alertsValue = when {
        alertsActive -> "Enabled"
        state.backgroundSyncEnabled && !state.notificationsPermissionGranted -> "Allow permission"
        else -> "Paused"
    }

    Surface(
        color = Color(0xFFF8FAFC),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, CdcCardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            ReadinessRow(
                icon = if (state.hasSavedLogin) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                iconTint = if (state.hasSavedLogin) CdcEmerald else CdcAmber,
                label = "ERP Login",
                value = if (state.hasSavedLogin) state.profile.rollno else "Not set up",
                valueColor = if (state.hasSavedLogin) CdcEmerald else Color(0xFFB45309),
            )
            HorizontalDivider(color = CdcCardBorder)
            ReadinessRow(
                icon = if (state.gmailAutoReady) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                iconTint = if (state.gmailAutoReady) CdcEmerald else CdcTextMuted,
                label = "Gmail Auto-OTP",
                value = if (state.gmailAutoReady) state.gmailAccount.email else "Manual OTP",
                valueColor = if (state.gmailAutoReady) CdcEmerald else CdcTextMuted,
            )
            HorizontalDivider(color = CdcCardBorder)
            ReadinessRow(
                icon = if (alertsActive) Icons.Default.CheckCircle else Icons.Default.NotificationsPaused,
                iconTint = when {
                    alertsActive -> CdcEmerald
                    state.backgroundSyncEnabled -> CdcAmber
                    else -> CdcTextMuted
                },
                label = "15-min Alerts",
                value = alertsValue,
                valueColor = when {
                    alertsActive -> CdcEmerald
                    state.backgroundSyncEnabled -> Color(0xFFB45309)
                    else -> CdcTextMuted
                },
            )
        }
    }
}

@Composable
private fun ReadinessRow(
    icon: ImageVector,
    iconTint: Color,
    label: String,
    value: String,
    valueColor: Color,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.SemiBold,
            color = CdcTextPrimary,
            maxLines = 1,
        )
        Text(
            text = value,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            color = valueColor,
            textAlign = TextAlign.End,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}
