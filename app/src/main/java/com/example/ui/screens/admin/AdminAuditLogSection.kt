package com.example.ui.screens.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.formatTimestampWestern
import com.example.data.model.AdminAuditLog

@Composable
fun AdminAuditLogSection(logs: List<AdminAuditLog>) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("${s.adminAuditTab} (${logs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (logs.isEmpty()) {
            Text(s.noData, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            logs.forEach { log ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(log.parsedAction.label(isArabic), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                            Text(log.targetLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            Text(log.reason, style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${log.adminName} • ${formatTimestampWestern(log.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (log.amount != 0L) {
                            Text(
                                text = "${if (log.amount > 0) "+" else ""}${formatNumberWestern(log.amount)}",
                                fontWeight = FontWeight.ExtraBold,
                                color = if (log.amount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        }
    }
}
