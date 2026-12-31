package com.example.ui.screens.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.theme.ExpenseRed
import kotlinx.coroutines.launch

@Composable
fun AdminSystemResetCard(
    isArabic: Boolean,
    onFullSystemWipe: suspend (
        wipeIds: Boolean,
        wipeCards: Boolean,
        wipeLands: Boolean,
        wipeTransactions: Boolean,
        wipeSessions: Boolean,
        wipeAuditLogs: Boolean,
        resetBalancesAndQuiz: Boolean,
    ) -> Result<Int>,
    onMessage: (String) -> Unit,
) {
    val scope = rememberCoroutineScope()

    var wipeIds by remember { mutableStateOf(true) }
    var wipeCards by remember { mutableStateOf(true) }
    var wipeLands by remember { mutableStateOf(true) }
    var wipeTransactions by remember { mutableStateOf(true) }
    var wipeSessions by remember { mutableStateOf(true) }
    var wipeAuditLogs by remember { mutableStateOf(false) }
    var resetBalancesAndQuiz by remember { mutableStateOf(false) }

    var showConfirmDialog by remember { mutableStateOf(false) }
    var confirmText by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val anySelected = wipeIds || wipeCards || wipeLands || wipeTransactions || wipeSessions || wipeAuditLogs || resetBalancesAndQuiz
    val confirmationKeywordOk = confirmText.trim().equals("DELETE", ignoreCase = true) || confirmText.trim() == "مسح"

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = ExpenseRed.copy(alpha = 0.06f),
        ),
        border = BorderStroke(1.dp, ExpenseRed.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = ExpenseRed,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = if (isArabic) "منطقة الخطر — إعادة ضبط ومسح شامل" else "Danger Zone — Full System Reset",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = ExpenseRed,
                )
            }

            Text(
                text = if (isArabic) {
                    "حدد البيانات التي تريد مسحها نهائياً من السيرفر بلا رجعة. حسابات المسؤولين وإعدادات النظام تظل محمية."
                } else {
                    "Select which data collections to permanently wipe. Admin access and system settings remain protected."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            ResetOptionRow(
                checked = wipeIds,
                label = if (isArabic) "مسح جميع الهويات الرقمية وصورها ودليل الهوية" else "Wipe all Digital IDs, photos & directory",
                onCheckedChange = { wipeIds = it },
            )
            ResetOptionRow(
                checked = wipeCards,
                label = if (isArabic) "مسح جميع كروت البنك الافتراضية وأسرارها" else "Wipe all Virtual Bank Cards & secrets",
                onCheckedChange = { wipeCards = it },
            )
            ResetOptionRow(
                checked = wipeLands,
                label = if (isArabic) "مسح جميع الأراضي وطلبات البيع والإيجار" else "Wipe all Lands & sale/rental requests",
                onCheckedChange = { wipeLands = it },
            )
            ResetOptionRow(
                checked = wipeTransactions,
                label = if (isArabic) "مسح سجل جميع المعاملات والتحويلات" else "Wipe all Transactions history",
                onCheckedChange = { wipeTransactions = it },
            )
            ResetOptionRow(
                checked = wipeSessions,
                label = if (isArabic) "مسح جلسات الدفع والتقارب القديمة" else "Wipe contactless & proximity sessions",
                onCheckedChange = { wipeSessions = it },
            )
            ResetOptionRow(
                checked = wipeAuditLogs,
                label = if (isArabic) "مسح سجل تدقيق الإدارة" else "Wipe Admin Audit Logs",
                onCheckedChange = { wipeAuditLogs = it },
            )
            ResetOptionRow(
                checked = resetBalancesAndQuiz,
                label = if (isArabic) "تصفير أرصدة المستخدمين وإعادة تفعيل اختبار الترحيب" else "Reset user balances to 0 & reset onboarding quiz",
                onCheckedChange = { resetBalancesAndQuiz = it },
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedButton(
                    onClick = {
                        wipeIds = true
                        wipeCards = true
                        wipeLands = true
                        wipeTransactions = true
                        wipeSessions = true
                        wipeAuditLogs = true
                        resetBalancesAndQuiz = true
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f).height(48.dp),
                ) {
                    Text(if (isArabic) "تحديد الكل" else "Select All")
                }
                Button(
                    enabled = anySelected && !busy,
                    onClick = {
                        confirmText = ""
                        showConfirmDialog = true
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ExpenseRed,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("admin_system_wipe_open_button"),
                ) {
                    if (busy) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.DeleteForever, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (isArabic) "مسح نهائي" else "Wipe Data")
                    }
                }
            }
        }
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { if (!busy) showConfirmDialog = false },
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = if (isArabic) "تأكيد المسح النهائي" else "Confirm Permanent Wipe",
                    color = ExpenseRed,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = if (isArabic) {
                            "هذا الإجراء لا يمكن التراجع عنه وسيُحذف كل ما حددته نهائياً من قاعدة البيانات.\n\nللتأكيد، اكتب كلمة: مسح أو DELETE"
                        } else {
                            "This action is permanent and irreversible.\n\nType DELETE (or مسح) to confirm:"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedTextField(
                        value = confirmText,
                        onValueChange = { confirmText = it.take(12) },
                        singleLine = true,
                        label = { Text(if (isArabic) "اكتب مسح أو DELETE" else "Type DELETE") },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("admin_wipe_confirm_input"),
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = confirmationKeywordOk && !busy,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = ExpenseRed,
                        contentColor = Color.White,
                    ),
                    shape = RoundedCornerShape(12.dp),
                    onClick = {
                        busy = true
                        scope.launch {
                            onFullSystemWipe(
                                wipeIds,
                                wipeCards,
                                wipeLands,
                                wipeTransactions,
                                wipeSessions,
                                wipeAuditLogs,
                                resetBalancesAndQuiz,
                            ).onSuccess { count ->
                                showConfirmDialog = false
                                confirmText = ""
                                onMessage(
                                    if (isArabic) "تم تنفيذ المسح النهائي بنجاح ($count عملية)"
                                    else "System wipe completed ($count operations)"
                                )
                            }.onFailure { err ->
                                onMessage(err.message ?: "Wipe failed")
                            }
                            busy = false
                        }
                    },
                    modifier = Modifier.testTag("admin_wipe_confirm_execute_button"),
                ) {
                    if (busy) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text(if (isArabic) "تأكيد المسح" else "Confirm Wipe")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }, enabled = !busy) {
                    Text(if (isArabic) "إلغاء" else "Cancel")
                }
            },
        )
    }
}

@Composable
private fun ResetOptionRow(
    checked: Boolean,
    label: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.weight(1f),
        )
    }
}
