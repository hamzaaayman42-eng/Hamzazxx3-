package com.example.ui.screens.admin

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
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
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.formatTimestampWestern
import com.example.data.model.FineRecord
import com.example.data.model.FineStatus
import com.example.data.model.formatCountdownHms
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.IncomeGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun AdminFinesSection(
    fines: List<FineRecord>,
    hourlyPenaltyRate: Long,
    onApproveFine: suspend (FineRecord, Long, String) -> Result<Unit>,
    onRejectFine: suspend (FineRecord, String) -> Result<Unit>,
    onDeleteFine: suspend (FineRecord) -> Result<Unit>,
    onMessage: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val scope = rememberCoroutineScope()

    var filter by remember { mutableStateOf("PENDING_REVIEW") }
    var rejectTarget by remember { mutableStateOf<FineRecord?>(null) }
    var rejectReason by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<FineRecord?>(null) }
    var busyId by remember { mutableStateOf<String?>(null) }

    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(5_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val pendingCount = remember(fines) { fines.count { it.parsedStatus == FineStatus.PENDING_REVIEW } }
    val filtered = remember(fines, filter) {
        when (filter) {
            "ALL" -> fines
            else -> fines.filter { it.status == filter }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(Icons.Rounded.Gavel, contentDescription = null, tint = ExpenseRed)
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isArabic) "إدارة الغرامات" else "Fines Review",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (isArabic) {
                                "مهلة السداد ساعة واحدة، وبعدها +${formatNumberWestern(hourlyPenaltyRate)} جنيه كل ساعة"
                            } else {
                                "1-hour deadline, then +${formatNumberWestern(hourlyPenaltyRate)} EGP every hour"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        "PENDING_REVIEW" to (if (isArabic) "معلقة ($pendingCount)" else "Pending ($pendingCount)"),
                        "APPROVED" to (if (isArabic) "معتمدة" else "Approved"),
                        "PAID" to (if (isArabic) "مدفوعة" else "Paid"),
                        "REJECTED" to (if (isArabic) "مرفوضة" else "Rejected"),
                        "ALL" to (if (isArabic) "الكل (${fines.size})" else "All (${fines.size})"),
                    ).forEach { (key, label) ->
                        FilterChip(
                            selected = filter == key,
                            onClick = { filter = key },
                            label = { Text(label) },
                            modifier = Modifier.testTag("admin_fines_filter_$key"),
                        )
                    }
                }
            }
        }

        if (filtered.isEmpty()) {
            Text(
                text = if (isArabic) "لا توجد غرامات في هذا التصنيف." else "No fines in this filter.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        } else {
            filtered.forEach { fine ->
                val breakdown = fine.penaltyBreakdown(nowMillis)
                val accent = when (fine.parsedStatus) {
                    FineStatus.PENDING_REVIEW -> MaterialTheme.colorScheme.primary
                    FineStatus.APPROVED -> if (breakdown.isOverdue) ExpenseRed else Color(0xFFD97706)
                    FineStatus.PAID -> IncomeGreen
                    FineStatus.REJECTED -> ExpenseRed
                }

                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = accent.copy(alpha = 0.14f),
                            ) {
                                Text(
                                    text = fine.parsedStatus.label(isArabic),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                )
                            }
                            Text(
                                text = formatTimestampWestern(fine.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Text(
                            text = if (isArabic) {
                                "على: ${fine.defendantName} (@${fine.defendantUsername})"
                            } else {
                                "Against: ${fine.defendantName} (@${fine.defendantUsername})"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            text = if (isArabic) {
                                "من: ${fine.reporterName} (@${fine.reporterUsername})"
                            } else {
                                "Filed by: ${fine.reporterName} (@${fine.reporterUsername})"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )

                        Text(
                            text = fine.description,
                            style = MaterialTheme.typography.bodyMedium,
                        )

                        Text(
                            text = if (fine.parsedStatus == FineStatus.APPROVED) {
                                val extra = if (breakdown.isOverdue) {
                                    " (+${formatNumberWestern(breakdown.latePenalty)} / ${breakdown.overdueHours}h)"
                                } else {
                                    " (${formatCountdownHms(breakdown.remainingMillisToDue)})"
                                }
                                "${formatNumberWestern(fine.baseAmount)} ${s.virtualEgp}$extra"
                            } else if (fine.parsedStatus == FineStatus.PAID) {
                                "${formatNumberWestern(fine.paidAmount)} ${s.virtualEgp} (${if (isArabic) "مدفوعة" else "Paid"})"
                            } else {
                                "${formatNumberWestern(fine.baseAmount)} ${s.virtualEgp}"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                        )

                        if (fine.adminNote.isNotBlank()) {
                            Text(
                                text = "${if (isArabic) "ملاحظة الإدارة" else "Admin Note"}: ${fine.adminNote}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))

                        if (fine.parsedStatus == FineStatus.PENDING_REVIEW) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    enabled = busyId == null,
                                    onClick = {
                                        busyId = fine.effectiveId
                                        scope.launch {
                                            onApproveFine(fine, hourlyPenaltyRate, "")
                                                .onSuccess {
                                                    onMessage(
                                                        if (isArabic) "تمت الموافقة على الغرامة وإرسالها للمستخدم"
                                                        else "Fine approved and sent to user",
                                                    )
                                                }
                                                .onFailure { onMessage(it.message ?: "Error") }
                                            busyId = null
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = IncomeGreen),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("admin_approve_fine_${fine.effectiveId}"),
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isArabic) "موافقة" else "Approve")
                                }
                                OutlinedButton(
                                    enabled = busyId == null,
                                    onClick = {
                                        rejectTarget = fine
                                        rejectReason = ""
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseRed),
                                    border = BorderStroke(1.dp, ExpenseRed.copy(alpha = 0.45f)),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("admin_reject_fine_${fine.effectiveId}"),
                                ) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(if (isArabic) "رفض" else "Reject")
                                }
                            }
                        } else {
                            OutlinedButton(
                                enabled = busyId == null,
                                onClick = { deleteTarget = fine },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseRed),
                                border = BorderStroke(1.dp, ExpenseRed.copy(alpha = 0.4f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp),
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isArabic) "حذف السجل" else "Delete Record")
                            }
                        }
                    }
                }
            }
        }
    }

    val rej = rejectTarget
    if (rej != null) {
        AlertDialog(
            onDismissRequest = { rejectTarget = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text(if (isArabic) "رفض الغرامة" else "Reject Fine", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = rejectReason,
                    onValueChange = { rejectReason = it.take(180) },
                    label = { Text(if (isArabic) "سبب الرفض (اختياري)" else "Rejection reason (optional)") },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = ExpenseRed),
                    onClick = {
                        scope.launch {
                            onRejectFine(rej, rejectReason)
                                .onSuccess { onMessage(if (isArabic) "تم رفض الغرامة" else "Fine rejected") }
                                .onFailure { onMessage(it.message ?: "Error") }
                            rejectTarget = null
                        }
                    },
                ) { Text(if (isArabic) "تأكيد الرفض" else "Confirm Reject") }
            },
            dismissButton = {
                TextButton(onClick = { rejectTarget = null }) { Text(s.cancel) }
            },
        )
    }

    val del = deleteTarget
    if (del != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            shape = RoundedCornerShape(20.dp),
            title = { Text(if (isArabic) "حذف الغرامة؟" else "Delete Fine?", fontWeight = FontWeight.Bold, color = ExpenseRed) },
            text = { Text(del.description) },
            confirmButton = {
                Button(
                    colors = ButtonDefaults.buttonColors(containerColor = ExpenseRed),
                    onClick = {
                        scope.launch {
                            onDeleteFine(del)
                                .onSuccess { onMessage(if (isArabic) "تم حذف السجل" else "Deleted") }
                                .onFailure { onMessage(it.message ?: "Error") }
                            deleteTarget = null
                        }
                    },
                ) { Text(if (isArabic) "حذف" else "Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(s.cancel) }
            },
        )
    }
}
