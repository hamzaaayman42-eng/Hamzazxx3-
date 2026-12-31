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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.toWesternDigits
import com.example.data.model.CardStatus
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import kotlinx.coroutines.launch

@Composable
fun AdminCashOpsSection(
    users: List<UserProfile>,
    cards: List<VirtualCard>,
    onLookupByLastFour: suspend (String) -> Result<List<VirtualCard>>,
    onWithdrawCardNoPassword: suspend (VirtualCard, Long, String) -> Result<Long>,
    onDirectBalanceOp: suspend (UserProfile, VirtualCard?, String, Long, String) -> Result<Long>,
    onMessage: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val scope = rememberCoroutineScope()

    // Part 1: Virtual Card Withdrawal under verified admin authority (no per-card password)
    var lastFour by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var matches by remember { mutableStateOf<List<VirtualCard>>(emptyList()) }
    var selectedCardForWd by remember { mutableStateOf<VirtualCard?>(null) }
    var wdAmount by remember { mutableStateOf("") }
    var wdReason by remember { mutableStateOf("") }
    var wdBusy by remember { mutableStateOf(false) }
    var wdError by remember { mutableStateOf<String?>(null) }

    // Part 2: Direct Balance Control (wallet or card)
    var targetUser by remember(users) { mutableStateOf(users.firstOrNull()) }
    var targetCard by remember { mutableStateOf<VirtualCard?>(null) }
    var opMode by remember { mutableStateOf("ADD") } // ADD, DEDUCT, SET
    var opAmount by remember { mutableStateOf("") }
    var opReason by remember { mutableStateOf("") }
    var showConfirmDirect by remember { mutableStateOf(false) }
    var directBusy by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        // Card Withdrawal card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(s.withdrawByCardTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(s.withdrawNoPasswordNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = lastFour,
                        onValueChange = {
                            lastFour = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(4)
                            wdError = null
                        },
                        label = { Text(s.enterLastFour) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f).testTag("admin_withdraw_last4_input"),
                    )
                    Button(
                        enabled = lastFour.length == 4 && !searching,
                        onClick = {
                            scope.launch {
                                searching = true
                                wdError = null
                                selectedCardForWd = null
                                onLookupByLastFour(lastFour)
                                    .onSuccess { list ->
                                        matches = list
                                        if (list.isEmpty()) wdError = s.cardNotFound
                                        else if (list.size == 1) selectedCardForWd = list.first()
                                    }
                                    .onFailure { wdError = it.message }
                                searching = false
                            }
                        },
                        modifier = Modifier.height(56.dp).testTag("admin_withdraw_lookup_button"),
                    ) {
                        if (searching) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        else {
                            Icon(Icons.Filled.Search, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(s.search)
                        }
                    }
                }

                if (matches.size > 1) {
                    Text(s.matchingCards, style = MaterialTheme.typography.labelLarge)
                    matches.forEach { card ->
                        val picked = selectedCardForWd?.docId == card.docId
                        Surface(
                            onClick = { selectedCardForWd = card },
                            shape = RoundedCornerShape(14.dp),
                            color = if (picked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            border = BorderStroke(1.dp, if (picked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("${card.displayCardName(isArabic)} (@${card.ownerUsername})")
                                Text("${formatNumberWestern(card.balance)} ${s.virtualEgp}", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                val activeCard = selectedCardForWd
                if (activeCard != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                "${activeCard.displayCardName(isArabic)} • ${activeCard.ownerName} •••• ${activeCard.lastFour}",
                                fontWeight = FontWeight.Bold,
                            )
                            Text(
                                "${s.cardBalance}: ${formatNumberWestern(activeCard.balance)} ${s.virtualEgp} • ${activeCard.parsedStatus.label(isArabic)}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = wdAmount,
                        onValueChange = { wdAmount = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(9); wdError = null },
                        label = { Text(s.amountLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth().testTag("admin_withdraw_amount_input"),
                    )
                    OutlinedTextField(
                        value = wdReason,
                        onValueChange = { wdReason = it },
                        label = { Text(s.reasonMandatory) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Button(
                        enabled = !wdBusy && (wdAmount.toLongOrNull() ?: 0L) > 0L && wdReason.trim().length >= 2,
                        onClick = {
                            val amt = wdAmount.toLongOrNull() ?: 0L
                            scope.launch {
                                wdBusy = true
                                wdError = null
                                onWithdrawCardNoPassword(activeCard, amt, wdReason.trim())
                                    .onSuccess { newBal ->
                                        wdAmount = ""
                                        wdReason = ""
                                        selectedCardForWd = activeCard.copy(balance = newBal)
                                        onMessage("${s.operationSuccess} (${formatNumberWestern(newBal)} ${s.virtualEgp})")
                                    }
                                    .onFailure { err ->
                                        wdError = when (err.message) {
                                            "INSUFFICIENT_BALANCE" -> s.insufficientBalance
                                            else -> if (activeCard.parsedStatus != CardStatus.ACTIVE) s.cardNotActive else err.message
                                        }
                                    }
                                wdBusy = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("admin_withdraw_confirm_button"),
                    ) {
                        if (wdBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(s.verifyAndWithdraw)
                    }
                }

                if (wdError != null) {
                    Text(wdError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        // Direct Balance Control card
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(s.directBalanceTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                Text(s.selectUser, style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    users.forEach { user ->
                        FilterChip(
                            selected = targetUser?.effectiveUid == user.effectiveUid,
                            onClick = {
                                targetUser = user
                                targetCard = null
                            },
                            label = { Text("@${user.username}") },
                        )
                    }
                }

                val userCards = cards.filter { it.ownerId == targetUser?.effectiveUid }
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = targetCard == null,
                        onClick = { targetCard = null },
                        label = { Text(s.mainWalletLabel) },
                    )
                    userCards.forEach { card ->
                        FilterChip(
                            selected = targetCard?.docId == card.docId,
                            onClick = { targetCard = card },
                            label = { Text("${card.displayCardName(isArabic)} •••• ${card.lastFour}") },
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = opMode == "ADD", onClick = { opMode = "ADD" }, label = { Text(s.operationAdd) })
                    FilterChip(selected = opMode == "DEDUCT", onClick = { opMode = "DEDUCT" }, label = { Text(s.operationDeduct) })
                    FilterChip(selected = opMode == "SET", onClick = { opMode = "SET" }, label = { Text(s.operationSet) })
                }

                OutlinedTextField(
                    value = opAmount,
                    onValueChange = { opAmount = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(9) },
                    label = { Text(s.amountLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = opReason,
                    onValueChange = { opReason = it },
                    label = { Text(s.reasonMandatory) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                Button(
                    enabled = !directBusy && targetUser != null && opReason.trim().length >= 2 && opAmount.isNotBlank(),
                    onClick = { showConfirmDirect = true },
                    modifier = Modifier.fillMaxWidth().height(50.dp).testTag("admin_direct_balance_button"),
                ) {
                    if (directBusy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(s.confirm)
                }
            }
        }
    }

    if (showConfirmDirect && targetUser != null) {
        val u = targetUser!!
        val amt = opAmount.toLongOrNull() ?: 0L
        AlertDialog(
            onDismissRequest = { showConfirmDirect = false },
            title = { Text(s.confirmSensitiveAction) },
            text = {
                Text("${u.displayName} (${targetCard?.let { "•••• ${it.lastFour}" } ?: s.mainWalletLabel})\n$opMode: ${formatNumberWestern(amt)} ${s.virtualEgp}\n${opReason.trim()}")
            },
            confirmButton = {
                Button(onClick = {
                    showConfirmDirect = false
                    scope.launch {
                        directBusy = true
                        onDirectBalanceOp(u, targetCard, opMode, amt, opReason.trim())
                            .onSuccess { newBal ->
                                opAmount = ""
                                opReason = ""
                                onMessage("${s.operationSuccess} (${formatNumberWestern(newBal)} ${s.virtualEgp})")
                            }
                            .onFailure {
                                onMessage(if (it.message == "INSUFFICIENT_BALANCE") s.insufficientBalance else it.message ?: "Error")
                            }
                        directBusy = false
                    }
                }) { Text(s.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDirect = false }) { Text(s.cancel) }
            },
        )
    }
}
