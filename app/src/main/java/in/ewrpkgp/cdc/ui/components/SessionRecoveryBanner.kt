package `in`.ewrpkgp.cdc.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import `in`.ewrpkgp.cdc.data.erp.ErpFailureInfo
import `in`.ewrpkgp.cdc.data.erp.RecoveryAction

@Composable
fun SessionRecoveryBanner(
    failure: ErpFailureInfo?,
    busy: Boolean,
    onRecover: (RecoveryAction) -> Unit,
    onDismiss: () -> Unit,
) {
    if (failure == null) return

    val destructive = failure.action == RecoveryAction.CLEAN_LOGIN
    val bg = if (destructive) Color(0xFFFFFBEB) else Color(0xFFF0F9FF)
    val border = if (destructive) Color(0xFFFCD34D) else Color(0xFF7DD3FC)
    val textColor = if (destructive) Color(0xFF78350F) else Color(0xFF0C4A6E)
    val btnColor = if (destructive) Color(0xFFD97706) else Color(0xFF0369A1)

    val actionLabel = when (failure.action) {
        RecoveryAction.CLEAN_LOGIN -> "Reset ERP session & retry"
        RecoveryAction.SIGN_IN -> "Sign in again"
        RecoveryAction.RESEND_OTP -> "Send a fresh OTP"
        RecoveryAction.NONE -> ""
    }

    Surface(
        color = bg,
        border = BorderStroke(1.dp, border),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = if (destructive) Icons.Default.Warning else Icons.Default.Info,
                    contentDescription = null,
                    tint = btnColor,
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(18.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = failure.title,
                        color = textColor,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = failure.detail,
                        color = textColor.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onDismiss, enabled = !busy) {
                    Text("Dismiss", color = textColor.copy(alpha = 0.7f), fontSize = 12.sp)
                }
                if (actionLabel.isNotEmpty()) {
                    Spacer(Modifier.width(4.dp))
                    Button(
                        onClick = { onRecover(failure.action) },
                        enabled = !busy,
                        colors = ButtonDefaults.buttonColors(containerColor = btnColor),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        if (busy) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        Text(
                            text = if (busy) "Working…" else actionLabel,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }
            }
        }
    }
}
