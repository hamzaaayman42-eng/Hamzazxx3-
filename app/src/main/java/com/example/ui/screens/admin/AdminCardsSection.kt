package com.example.ui.screens.admin

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.toWesternDigits
import com.example.data.model.CardStatus
import com.example.data.model.CardThemePreset
import com.example.data.model.DigitalId
import com.example.data.model.IdDurationUnit
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.ui.components.VirtualCardView
import kotlinx.coroutines.launch

@Composable
fun AdminCardsSection(
    users: List<UserProfile>,
    digitalIds: List<DigitalId>,
    cards: List<VirtualCard>,
    onIssueSingleCard: suspend (
        targetUser: UserProfile,
        cardholderName: String,
        cardName: String,
        linkedDigitalIdNumber: String,
        initialBalance: Long,
        cardTheme: Int,
        expiryDurationValue: Long?,
        expiryDurationUnit: IdDurationUnit,
    ) -> Result<String>,
    onRenewCard: suspend (VirtualCard, Long, IdDurationUnit) -> Result<String>,
    onUpdateStatus: suspend (VirtualCard, CardStatus, String) -> Result<Unit>,
    onDeleteCard: suspend (VirtualCard) -> Result<Unit> = { Result.success(Unit) },
    onSyncCardDirectory: (suspend () -> Result<Int>)? = null,
    onMessage: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val scope = rememberCoroutineScope()

    var selectedUser by remember(users) { mutableStateOf(users.firstOrNull()) }
    var cardholderName by remember(selectedUser) { mutableStateOf(selectedUser?.displayName.orEmpty()) }
    var cardName by remember { mutableStateOf("") }
    var linkedIdNumber by remember { mutableStateOf("") }
    var selectedTheme by remember { mutableIntStateOf(0) }
    var initialBalanceText by remember { mutableStateOf("0") }
    var expiryDurationText by remember { mutableStateOf("365") }
    var expiryUnit by remember { mutableStateOf(IdDurationUnit.DAYS) }
    var issuing by remember { mutableStateOf(false) }

    var renewDialogCard by remember { mutableStateOf<VirtualCard?>(null) }
    var renewDurationText by remember { mutableStateOf("365") }
    var renewUnit by remember { mutableStateOf(IdDurationUnit.DAYS) }
    var confirmActionCard by remember { mutableStateOf<Pair<VirtualCard, CardStatus>?>(null) }
    var deleteConfirmCard by remember { mutableStateOf<VirtualCard?>(null) }

    val matchedIdForUser = remember(linkedIdNumber, selectedUser, digitalIds) {
        digitalIds.firstOrNull {
            it.idNumber == linkedIdNumber &&
                it.userId == selectedUser?.effectiveUid &&
                it.isCurrentlyActive()
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Card(
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(s.issueNewCard, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(s.singleCardNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Text(s.selectUser, style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    users.forEach { user ->
                        FilterChip(
                            selected = selectedUser?.effectiveUid == user.effectiveUid,
                            onClick = {
                                selectedUser = user
                                cardholderName = user.displayName
                                val existingId = digitalIds.firstOrNull { it.userId == user.effectiveUid && it.isCurrentlyActive() }
                                linkedIdNumber = existingId?.idNumber.orEmpty()
                            },
                            label = { Text("@${user.username}") },
                        )
                    }
                }

                OutlinedTextField(
                    value = cardholderName,
                    onValueChange = { cardholderName = it.take(60) },
                    label = { Text(s.cardHolder) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )

                OutlinedTextField(
                    value = cardName,
                    onValueChange = { cardName = it.take(60) },
                    label = { Text(s.cardNameLabel) },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_card_name_input"),
                )

                OutlinedTextField(
                    value = linkedIdNumber,
                    onValueChange = { linkedIdNumber = it.toWesternDigits().filter { c -> c.isDigit() }.take(4) },
                    label = { Text(s.linkedDigitalIdLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    isError = linkedIdNumber.length == 4 && matchedIdForUser == null,
                    supportingText = {
                        if (linkedIdNumber.length == 4 && matchedIdForUser == null) {
                            Text(s.activeIdRequiredForCard)
                        } else if (matchedIdForUser != null) {
                            Text("${matchedIdForUser.fullName} • ${s.active}")
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("admin_card_linked_id_input"),
                )

                Text(s.cardTheme, style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CardThemePreset.entries.forEach { preset ->
                        FilterChip(
                            selected = selectedTheme == preset.index,
                            onClick = { selectedTheme = preset.index },
                            label = { Text(preset.label(isArabic)) },
                        )
                    }
                }

                OutlinedTextField(
                    value = initialBalanceText,
                    onValueChange = { initialBalanceText = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(9) },
                    label = { Text(s.cardInitialBalance) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )

                Text(s.durationLabel, style = MaterialTheme.typography.labelLarge)
                OutlinedTextField(
                    value = expiryDurationText,
                    onValueChange = { expiryDurationText = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(5) },
                    label = { Text(s.expiryLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IdDurationUnit.entries.forEach { unit ->
                        FilterChip(
                            selected = expiryUnit == unit,
                            onClick = { expiryUnit = unit },
                            label = { Text(unit.label(isArabic)) },
                        )
                    }
                }

                Button(
                    enabled = !issuing && selectedUser != null && matchedIdForUser != null && cardName.trim().isNotEmpty(),
                    onClick = {
                        val user = selectedUser ?: return@Button
                        val initBal = initialBalanceText.toLongOrNull() ?: 0L
                        val durVal = expiryDurationText.toLongOrNull()?.takeIf { it > 0L }
                        scope.launch {
                            issuing = true
                            onIssueSingleCard(
                                user,
                                cardholderName.trim().ifBlank { user.displayName },
                                cardName.trim(),
                                linkedIdNumber,
                                initBal,
                                selectedTheme,
                                durVal,
                                expiryUnit,
                            ).onSuccess { last4 ->
                                cardName = ""
                                initialBalanceText = "0"
                                onMessage("${s.operationSuccess}: •••• $last4")
                            }.onFailure { err ->
                                onMessage(err.message ?: s.activeIdRequiredForCard)
                            }
                            issuing = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("admin_issue_card_button"),
                ) {
                    if (issuing) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    else Text(s.issueNewCard)
                }
            }
        }

        if (onSyncCardDirectory != null) {
            OutlinedButton(
                onClick = {
                    scope.launch {
                        onSyncCardDirectory()
                            .onSuccess { count ->
                                onMessage(
                                    if (isArabic) "تمت مزامنة $count بطاقة في دليل التحويل المباشر"
                                    else "Synced $count cards to Direct Transfer directory",
                                )
                            }
                            .onFailure { onMessage(it.message ?: "Error") }
                    }
                },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("admin_sync_card_directory_button"),
            ) {
                Text(
                    if (isArabic) "مزامنة دليل البطاقات للتحويل المباشر"
                    else "Sync Card Directory for Direct Transfers"
                )
            }
        }

        Text("${s.virtualCardsTitle} (${cards.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (cards.isEmpty()) {
            Text(s.noData, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            cards.forEach { card ->
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    VirtualCardView(card = card, compact = true)
                    if (card.renewalHistory.isNotEmpty()) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = "${s.renewalHistoryTitle}: ${card.renewalHistory.size}",
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val toggleTarget = if (card.parsedStatus == CardStatus.ACTIVE) CardStatus.FROZEN else CardStatus.ACTIVE
                        OutlinedButton(
                            onClick = { confirmActionCard = card to toggleTarget },
                            modifier = Modifier.weight(1f).height(48.dp),
                        ) {
                            Text(if (card.parsedStatus == CardStatus.ACTIVE) s.freezeCard else s.activateCard, maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                renewDialogCard = card
                                renewDurationText = "365"
                                renewUnit = IdDurationUnit.DAYS
                            },
                            modifier = Modifier.weight(1f).height(48.dp).testTag("admin_renew_card_${card.lastFour}"),
                        ) {
                            Text(s.renewCard, maxLines = 1)
                        }
                        if (card.parsedStatus != CardStatus.CANCELLED) {
                            OutlinedButton(
                                onClick = { confirmActionCard = card to CardStatus.CANCELLED },
                                modifier = Modifier.weight(1f).height(48.dp),
                            ) {
                                Text(s.cancelled, maxLines = 1)
                            }
                        }
                    }
                    OutlinedButton(
                        onClick = { deleteConfirmCard = card },
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            contentColor = com.example.ui.theme.ExpenseRed,
                        ),
                        border = androidx.compose.foundation.BorderStroke(
                            1.dp,
                            com.example.ui.theme.ExpenseRed.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_delete_card_${card.lastFour}"),
                    ) {
                        Text(if (isArabic) "حذف البطاقة نهائياً" else "Delete Card Permanently")
                    }
                }
            }
        }
    }

    val renewTarget = renewDialogCard
    if (renewTarget != null) {
        AlertDialog(
            onDismissRequest = { renewDialogCard = null },
            title = { Text("${s.renewCard} •••• ${renewTarget.lastFour}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(s.renewedAutoActiveMsg, style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = renewDurationText,
                        onValueChange = { renewDurationText = it.toWesternDigits().filter { c -> c.isDigit() }.take(5) },
                        label = { Text(s.durationLabel) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        IdDurationUnit.entries.forEach { unit ->
                            FilterChip(
                                selected = renewUnit == unit,
                                onClick = { renewUnit = unit },
                                label = { Text(unit.label(isArabic)) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = (renewDurationText.toLongOrNull() ?: 0L) >= 1L,
                    onClick = {
                        val dur = renewDurationText.toLongOrNull() ?: 1L
                        scope.launch {
                            onRenewCard(renewTarget, dur, renewUnit)
                                .onSuccess { newExp -> onMessage("${s.operationSuccess} → $newExp") }
                                .onFailure { onMessage(it.message ?: "Error") }
                            renewDialogCard = null
                        }
                    },
                ) { Text(s.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { renewDialogCard = null }) { Text(s.cancel) }
            },
        )
    }

    val statusPair = confirmActionCard
    if (statusPair != null) {
        val (card, targetStatus) = statusPair
        AlertDialog(
            onDismissRequest = { confirmActionCard = null },
            title = { Text(s.confirmSensitiveAction) },
            text = { Text("${card.displayCardName(isArabic)} •••• ${card.lastFour} → ${targetStatus.label(isArabic)}") },
            confirmButton = {
                Button(onClick = {
                    scope.launch {
                        onUpdateStatus(card, targetStatus, "Admin changed status to ${targetStatus.name}")
                            .onSuccess { onMessage(s.operationSuccess) }
                            .onFailure { onMessage(it.message ?: "Error") }
                        confirmActionCard = null
                    }
                }) { Text(s.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { confirmActionCard = null }) { Text(s.cancel) }
            },
        )
    }

    val delCard = deleteConfirmCard
    if (delCard != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmCard = null },
            title = {
                Text(
                    text = if (isArabic) "حذف البطاقة نهائياً؟" else "Delete Card Permanently?",
                    color = com.example.ui.theme.ExpenseRed,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    if (isArabic) "سيتم حذف البطاقة ${delCard.displayCardName(true)} •••• ${delCard.lastFour} نهائياً ولا يمكن استرجاعها."
                    else "Card ${delCard.displayCardName(false)} •••• ${delCard.lastFour} will be permanently deleted."
                )
            },
            confirmButton = {
                Button(
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = com.example.ui.theme.ExpenseRed,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                    onClick = {
                        scope.launch {
                            onDeleteCard(delCard)
                                .onSuccess { onMessage(if (isArabic) "تم حذف البطاقة نهائياً" else "Card deleted") }
                                .onFailure { onMessage(it.message ?: "Error") }
                            deleteConfirmCard = null
                        }
                    },
                ) { Text(if (isArabic) "حذف نهائي" else "Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmCard = null }) { Text(s.cancel) }
            },
        )
    }
}
