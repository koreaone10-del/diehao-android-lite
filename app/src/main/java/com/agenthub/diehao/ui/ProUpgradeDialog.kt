package com.agenthub.diehao.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.agenthub.diehao.billing.BillingConfig
import com.agenthub.diehao.billing.Trc20PaymentVerifier
import com.agenthub.diehao.billing.VerificationResult
import kotlinx.coroutines.launch

@Composable
fun ProUpgradeDialog(
    usedTxIds: Set<String>,
    onCopyAddress: (String) -> Unit,
    onUnlocked: (String, Double) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var txIdInput by remember { mutableStateOf("") }
    var isVerifying by remember { mutableStateOf(false) }
    var statusError by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        icon = {
            Icon(
                Icons.Default.WorkspacePremium,
                contentDescription = null,
                tint = Color(0xFFD97706),
                modifier = Modifier.size(34.dp)
            )
        },
        title = {
            Text(
                "الترقية إلى النسخة الاحترافية (Pro)",
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "الخطة المجانية تسمح بـ ${BillingConfig.MAX_FREE_ACCOUNTS} واجهات/حسابات فقط. لفتح عدد غير محدود من الحسابات المعزولة، ادفع ${BillingConfig.REQUIRED_AMOUNT_DISPLAY} عبر شبكة TRC20.",
                    fontSize = 13.sp
                )

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("عنوان محفظة USDT (TRC20)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                BillingConfig.PAYMENT_WALLET_ADDRESS,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 2
                            )
                        }
                        IconButton(onClick = { onCopyAddress(BillingConfig.PAYMENT_WALLET_ADDRESS) }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy wallet")
                        }
                    }
                }

                if (!BillingConfig.isWalletConfigured) {
                    Text(
                        "تنبيه: لم يتم تعيين عنوان محفظة الاستلام في BillingConfig.kt بعد.",
                        color = Color(0xFFB45309),
                        fontSize = 11.sp
                    )
                }

                OutlinedTextField(
                    value = txIdInput,
                    onValueChange = {
                        txIdInput = it
                        statusError = null
                    },
                    label = { Text("أدخل معرّف المعاملة (TXID)") },
                    placeholder = { Text("64-char hex transaction ID", fontSize = 11.sp) },
                    singleLine = true,
                    enabled = !isVerifying,
                    modifier = Modifier.fillMaxWidth()
                )

                if (isVerifying) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("جارٍ التحقق الحقيقي على شبكة TronGrid...", fontSize = 12.sp)
                    }
                }

                statusError?.let { err ->
                    Text(err, color = Color(0xFFDC2626), fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isVerifying && txIdInput.trim().length >= 32,
                onClick = {
                    isVerifying = true
                    statusError = null
                    scope.launch {
                        when (val result = Trc20PaymentVerifier.verifyTransaction(
                            rawTxId = txIdInput,
                            usedTxIds = usedTxIds
                        )) {
                            is VerificationResult.Success -> {
                                isVerifying = false
                                onUnlocked(result.txId, result.amountUsdt)
                            }
                            is VerificationResult.Failure -> {
                                isVerifying = false
                                statusError = result.reason
                            }
                        }
                    }
                }
            ) {
                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Text("تحقق وتفعيل")
            }
        },
        dismissButton = {
            TextButton(enabled = !isVerifying, onClick = onDismiss) {
                Text("إلغاء")
            }
        }
    )
}
