package `in`.ewrpkgp.cdc.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import `in`.ewrpkgp.cdc.ui.theme.CdcNavyLight
import `in`.ewrpkgp.cdc.ui.theme.CdcTextMuted

@Composable
fun DataConsentDialog(
    open: Boolean,
    currentConsent: Boolean?,
    onDismiss: () -> Unit,
    onDecide: (Boolean) -> Unit,
) {
    if (!open) return

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = Color.White,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
        ) {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(CdcNavyLight)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            Icons.Default.Shield,
                            contentDescription = null,
                            tint = Color(0xFF6EE7B7),
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "Permission for Server AI CV Matching",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(30.dp)) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                    }
                }

                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "To recommend the best CV (CV1, CV2, or CV3) using the server LLM and cache recommendations per company, the app asks permission to send:",
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                        color = CdcTextMuted,
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("• Your 3 CDC Resume PDFs (CV1, CV2, CV3)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("• Placement company rows, roles, and Job Descriptions (JDs)", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        Text("• Placement notice board entries", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }

                    Surface(
                        color = Color(0xFFECFDF5),
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                    ) {
                        Text(
                            text = "Strict Privacy Guarantee: Your roll number, ERP password, security answers, email OTP, Gmail OAuth tokens, and ERP cookies NEVER leave your phone. All ERP login and apply/withdraw requests go directly between this app and erp.iitkgp.ac.in.",
                            fontSize = 11.5.sp,
                            lineHeight = 16.sp,
                            color = Color(0xFF064E3B),
                            modifier = Modifier.padding(10.dp),
                        )
                    }

                    if (currentConsent != null) {
                        Text(
                            text = "Current status: ${if (currentConsent) "Permission Granted" else "Permission Declined"}",
                            fontSize = 11.sp,
                            color = Color(0xFF64748B),
                        )
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFFF8FAFC))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    OutlinedButton(
                        onClick = { onDecide(false) },
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text("Do not send", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = { onDecide(true) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4F46E5)),
                        shape = RoundedCornerShape(8.dp),
                    ) {
                        Text("Allow & Enable AI", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
