package com.example.ui.screens.admin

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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.formatTimestampWestern
import com.example.data.localization.toWesternDigits
import com.example.data.model.TransactionType
import com.example.data.model.UserDossier
import com.example.ui.components.DigitalIdCardView
import com.example.ui.components.LandRecordCard
import com.example.ui.components.UserAvatarBadge
import com.example.ui.components.VirtualCardView
import kotlinx.coroutines.launch

@Composable
fun AdminDossierSection(
    onLoadDossier: suspend (String) -> Result<UserDossier?>,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val scope = rememberCoroutineScope()

    var idQuery by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var dossier by remember { mutableStateOf<UserDossier?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(s.adminSearchById, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = idQuery,
                        onValueChange = { raw ->
                            val clean = raw.toWesternDigits().filter { it.isDigit() }.take(4)
                            idQuery = clean
                            errorMsg = null
                        },
                        label = { Text(s.enterFourDigitId) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_dossier_id_input"),
                    )
                    Button(
                        enabled = !loading && idQuery.length == 4,
                        onClick = {
                            scope.launch {
                                loading = true
                                errorMsg = null
                                dossier = null
                                onLoadDossier(idQuery)
                                    .onSuccess { res ->
                                        if (res == null) errorMsg = s.userNotFoundById
                                        else dossier = res
                                    }
                                    .onFailure { errorMsg = it.message }
                                loading = false
                            }
                        },
                        modifier = Modifier
                            .height(56.dp)
                            .testTag("admin_dossier_search_button"),
                    ) {
                        if (loading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Filled.Search, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(s.search)
                        }
                    }
                }
                if (errorMsg != null) {
                    Text(errorMsg.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        val current = dossier
        if (current != null) {
            Text(s.userDossierTitle, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            // Synced Profile Header
            current.profile?.let { prof ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        UserAvatarBadge(
                            displayName = prof.displayName,
                            avatarPreset = prof.avatarPreset,
                            photoUrl = prof.photoUrl,
                            avatarBase64 = prof.syncedAvatarBase64,
                            size = 52.dp,
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(prof.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            Text("@${prof.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                            Text(
                                "${s.lastActivityLabel}: ${formatTimestampWestern(current.latestActivity)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            DigitalIdCardView(
                digitalId = current.digitalId,
                photoBase64 = current.idPhotoBase64,
            )

            // KPIs
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MiniKpi(s.accountsCount, "1", Modifier.weight(1f))
                MiniKpi(s.cardsCount, current.cards.size.toString(), Modifier.weight(1f))
                MiniKpi(s.landsCount, current.lands.size.toString(), Modifier.weight(1f))
            }

            // Balances summary in Virtual EGP
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    BalanceRow(s.walletBalance, "${formatNumberWestern(current.walletBalance)} ${s.pts}")
                    BalanceRow(s.cardsBalance, "${formatNumberWestern(current.cardsBalance)} ${s.virtualEgp}")
                    HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                    BalanceRow(s.totalBalance, "${formatNumberWestern(current.totalBalance)} ${s.virtualEgp}", bold = true)
                }
            }

            // Virtual cards + renewal history counts
            if (current.cards.isNotEmpty()) {
                Text("${s.virtualCardsTitle} (${current.cards.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                current.cards.forEach { card ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        VirtualCardView(card = card, compact = true)
                        if (card.renewalHistory.isNotEmpty()) {
                            Text(
                                text = "${s.renewalHistoryTitle}: ${card.renewalHistory.size}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            // Registered / Currently Owned Lands (no area)
            if (current.lands.isNotEmpty()) {
                Text("${s.landHistory} (${current.lands.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                current.lands.forEach { land ->
                    LandRecordCard(land = land)
                }
            }

            // Sold Lands History
            if (current.soldRequests.isNotEmpty()) {
                Text("${s.soldLandsSection} (${current.soldRequests.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                current.soldRequests.forEach { req ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "${req.landNumber} • ${req.parcelName.ifBlank { req.location }}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                "${if (isArabic) "المشتري" else "Buyer"}: ${req.buyerName} (ID ${req.buyerIdNumber})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "+${formatNumberWestern(req.salePrice)} ${s.virtualEgp}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    formatTimestampWestern(req.updatedAt ?: req.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Purchased Lands History
            if (current.purchasedRequests.isNotEmpty()) {
                Text("${s.purchasedLandsSection} (${current.purchasedRequests.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                current.purchasedRequests.forEach { req ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "${req.landNumber} • ${req.parcelName.ifBlank { req.location }}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Text(
                                "${if (isArabic) "البائع" else "Seller"}: ${req.sellerName} (ID ${req.sellerIdNumber})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    "-${formatNumberWestern(req.salePrice)} ${s.virtualEgp}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Text(
                                    formatTimestampWestern(req.updatedAt ?: req.createdAt),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }

            // Full Financial history (Incoming / Outgoing labeled)
            Text("${s.financialHistory} (${current.transactions.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (current.transactions.isEmpty()) {
                Text(s.noData, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            } else {
                val uid = current.profile?.effectiveUid ?: current.digitalId.userId
                current.transactions.take(30).forEach { tx ->
                    val outgoing = (tx.parsedType == TransactionType.TRANSFER || tx.parsedType == TransactionType.CARD_PAYMENT) && tx.senderId == uid
                    val dirLabel = if (outgoing) s.outgoingLabel else s.incomingLabel
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "${tx.parsedType.label(isArabic)} • $dirLabel",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                if (tx.cardName.isNotBlank() || tx.referenceNumber.isNotBlank()) {
                                    Text(
                                        listOf(tx.cardName, tx.referenceNumber).filter { it.isNotBlank() }.joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                if (tx.note.isNotBlank()) {
                                    Text(tx.note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(formatTimestampWestern(tx.createdAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                text = "${if (outgoing) "-" else "+"}${formatNumberWestern(kotlin.math.abs(tx.amount))}",
                                fontWeight = FontWeight.ExtraBold,
                                color = if (outgoing) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }

            // Audit trail
            Text("${s.auditHistory} (${current.auditLogs.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            if (current.auditLogs.isEmpty()) {
                Text(s.noData, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            } else {
                current.auditLogs.take(20).forEach { log ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(log.parsedAction.label(isArabic), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodySmall)
                            Text(log.reason, style = MaterialTheme.typography.bodySmall)
                            Text(
                                "${log.adminName} • ${formatTimestampWestern(log.createdAt)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MiniKpi(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Column(
            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
        }
    }
}

@Composable
private fun BalanceRow(label: String, value: String, bold: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal)
        Text(
            value,
            fontWeight = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold,
            color = if (bold) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
        )
    }
}
