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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.formatTimestampWestern
import com.example.data.localization.toWesternDigits
import com.example.data.model.CardStatus
import com.example.data.model.DigitalId
import com.example.data.model.LandRecord
import com.example.data.model.LandTransferRequest
import com.example.data.model.LandTransferStatus
import androidx.compose.material3.Switch
import com.example.data.model.RentalUnit
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.ui.components.LandRecordCard
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.IncomeGreen
import kotlinx.coroutines.launch

@Composable
fun AdminLandRegSection(
    digitalIds: List<DigitalId>,
    users: List<UserProfile>,
    cards: List<VirtualCard>,
    lands: List<LandRecord>,
    landRequests: List<LandTransferRequest>,
    onRegisterLand: suspend (DigitalId, String, String, String, Long, Long, VirtualCard?, String, String, String, Boolean, Long, String) -> Result<LandRecord>,
    onDeleteLand: suspend (LandRecord) -> Result<Unit> = { Result.success(Unit) },
    onMessage: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val scope = rememberCoroutineScope()

    var idQuery by remember { mutableStateOf("") }
    var matchedId by remember { mutableStateOf<DigitalId?>(null) }
    var landNumber by remember { mutableStateOf("") }
    var parcelName by remember { mutableStateOf("") }
    var location by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var paidText by remember { mutableStateOf("") }
    var recipientEntity by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var initialStatus by remember { mutableStateOf("OWNED") }
    var isRentable by remember { mutableStateOf(false) }
    var rentalUnit by remember { mutableStateOf(RentalUnit.DAYS) }
    var rentalRateText by remember { mutableStateOf("") }
    var sourceCard by remember { mutableStateOf<VirtualCard?>(null) }
    var showConfirm by remember { mutableStateOf(false) }
    var deleteConfirmLand by remember { mutableStateOf<LandRecord?>(null) }
    var busy by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = s.landDisclaimer,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(12.dp),
            )
        }

        Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(s.adminLandReg, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = idQuery,
                        onValueChange = { idQuery = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(s.enterFourDigitId) },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f).testTag("admin_land_id_input"),
                    )
                    Button(
                        enabled = idQuery.length == 4,
                        onClick = {
                            val found = digitalIds.firstOrNull { it.idNumber == idQuery }
                            matchedId = found
                            sourceCard = null
                            if (found == null) onMessage(s.userNotFoundById)
                            else if (!found.isCurrentlyActive()) onMessage(s.idExpiredOrSuspended)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.height(54.dp),
                    ) {
                        Icon(Icons.Filled.Search, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text(s.search)
                    }
                }

                val targetId = matchedId
                if (targetId != null) {
                    val ownerUser = users.firstOrNull { it.effectiveUid == targetId.userId }
                    val ownerCards = cards.filter { it.ownerId == targetId.userId && it.parsedStatus == CardStatus.ACTIVE }
                    val idActive = targetId.isCurrentlyActive()

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (idActive) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text("${targetId.fullName} • ID ${targetId.idNumber}", fontWeight = FontWeight.Bold)
                            Text(
                                if (idActive) "${s.mainWalletLabel}: ${formatNumberWestern(ownerUser?.balance ?: 0L)} ${s.pts}"
                                else s.idExpiredOrSuspended,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }

                    OutlinedTextField(
                        value = landNumber,
                        onValueChange = { landNumber = it.toWesternDigits() },
                        label = { Text(s.landNumberLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("admin_land_number_input"),
                    )
                    OutlinedTextField(
                        value = parcelName,
                        onValueChange = { parcelName = it },
                        label = { Text(s.parcelNameLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().testTag("admin_land_name_input"),
                    )
                    OutlinedTextField(
                        value = location,
                        onValueChange = { location = it },
                        label = { Text(s.locationLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = priceText,
                            onValueChange = { priceText = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(9) },
                            label = { Text(s.priceLabel) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                        OutlinedTextField(
                            value = paidText,
                            onValueChange = { paidText = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(9) },
                            label = { Text(s.amountPaidLabel) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = recipientEntity,
                        onValueChange = { recipientEntity = it },
                        label = { Text(s.recipientEntityLabel) },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = notes,
                        onValueChange = { notes = it },
                        label = { Text(s.notesLabel) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )

                    Text(
                        text = if (isArabic) "حالة الأرض" else "Land Status",
                        style = MaterialTheme.typography.labelLarge,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = initialStatus == "OWNED",
                            onClick = { initialStatus = "OWNED" },
                            label = { Text(if (isArabic) "مملوكة" else "Owned") },
                        )
                        FilterChip(
                            selected = initialStatus == "AVAILABLE",
                            onClick = { initialStatus = "AVAILABLE" },
                            label = { Text(if (isArabic) "متاحة" else "Available") },
                        )
                    }

                    // Rental option (متاحة للإيجار)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isArabic) "خيار الإيجار" else "Rental Option",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = if (isArabic) "السماح بتأجير الأرض بالدقائق أو الساعات أو الأيام"
                                else "Allow renting this parcel by minute, hour, or day",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = isRentable,
                            onCheckedChange = { isRentable = it },
                            modifier = Modifier.testTag("admin_land_rentable_switch"),
                        )
                    }
                    if (isRentable) {
                        Text(
                            text = if (isArabic) "وحدة الإيجار" else "Billing Unit",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            RentalUnit.entries.forEach { unit ->
                                FilterChip(
                                    selected = rentalUnit == unit,
                                    onClick = { rentalUnit = unit },
                                    label = { Text(unit.label(isArabic)) },
                                    modifier = Modifier.testTag("admin_land_rental_unit_${unit.name.lowercase()}"),
                                )
                            }
                        }
                        OutlinedTextField(
                            value = rentalRateText,
                            onValueChange = { rentalRateText = it.toWesternDigits().filter { c -> c.isDigit() }.take(9) },
                            label = {
                                Text(
                                    if (isArabic) "سعر الإيجار لكل ${rentalUnit.unitShort(true)}"
                                    else "Rent rate per ${rentalUnit.unitShort(false)}"
                                )
                            },
                            suffix = { Text(s.virtualEgp) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().testTag("admin_land_rental_rate_input"),
                        )
                    }

                    Text(s.selectFundingSource, style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = sourceCard == null,
                            onClick = { sourceCard = null },
                            label = { Text("${s.mainWalletLabel} (${formatNumberWestern(ownerUser?.balance ?: 0L)})") },
                        )
                        ownerCards.forEach { card ->
                            FilterChip(
                                selected = sourceCard?.docId == card.docId,
                                onClick = { sourceCard = card },
                                label = { Text("•••• ${card.lastFour} (${formatNumberWestern(card.balance)})") },
                            )
                        }
                    }

                    Button(
                        enabled = !busy && idActive && landNumber.trim().length >= 2 && location.trim().length >= 2 && recipientEntity.trim().length >= 2,
                        onClick = { showConfirm = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("admin_register_land_button"),
                    ) {
                        if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        else Text(s.registerLandButton, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // All registered lands (area-free)
        Text("${s.landHistory} (${lands.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (lands.isEmpty()) {
            Text(s.noData, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            lands.forEach { land ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LandRecordCard(land = land)
                    androidx.compose.material3.OutlinedButton(
                        onClick = { deleteConfirmLand = land },
                        colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                            contentColor = ExpenseRed,
                        ),
                        border = BorderStroke(1.dp, ExpenseRed.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("admin_delete_land_${land.landNumber}"),
                    ) {
                        Text(if (isArabic) "حذف الأرض نهائياً" else "Delete Land Permanently")
                    }
                }
            }
        }

        // All P2P land transfer requests
        Text("${s.allLandTransfersSection} (${landRequests.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        if (landRequests.isEmpty()) {
            Text(s.noTransferHistory, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        } else {
            landRequests.forEach { req ->
                val badgeColor = when (req.parsedStatus) {
                    LandTransferStatus.COMPLETED, LandTransferStatus.APPROVED -> IncomeGreen
                    LandTransferStatus.REJECTED, LandTransferStatus.CANCELLED -> ExpenseRed
                    LandTransferStatus.PENDING_APPROVAL -> MaterialTheme.colorScheme.primary
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${req.landNumber} • ${req.parcelName.ifBlank { req.location }}",
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f),
                            )
                            Surface(
                                color = badgeColor.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(50),
                            ) {
                                Text(
                                    text = req.parsedStatus.label(isArabic),
                                    color = badgeColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Text(
                            text = "${req.sellerName} (ID ${req.sellerIdNumber}) → ${req.buyerName} (ID ${req.buyerIdNumber})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "${formatNumberWestern(req.salePrice)} ${s.virtualEgp}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = formatTimestampWestern(req.updatedAt ?: req.createdAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showConfirm && matchedId != null) {
        val target = matchedId!!
        val price = priceText.toLongOrNull() ?: 0L
        val paid = paidText.toLongOrNull() ?: 0L
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text(s.confirmSensitiveAction) },
            text = {
                val nameLine = if (parcelName.isNotBlank()) "\n${s.parcelNameLabel}: $parcelName" else ""
                Text(
                    "${s.confirmLandDeduction}\n\n${target.fullName} (ID ${target.idNumber})\n${s.landNumberLabel}: $landNumber$nameLine\n${s.amountPaidLabel}: ${formatNumberWestern(paid)} ${s.virtualEgp}\n${s.paymentSourceLabel}: ${sourceCard?.let { "•••• ${it.lastFour}" } ?: s.mainWalletLabel}"
                )
            },
            confirmButton = {
                Button(onClick = {
                    showConfirm = false
                    scope.launch {
                        busy = true
                        onRegisterLand(
                            target,
                            landNumber.trim(),
                            parcelName.trim(),
                            location.trim(),
                            price,
                            paid,
                            sourceCard,
                            recipientEntity.trim(),
                            notes.trim(),
                            initialStatus,
                            isRentable,
                            if (isRentable) (rentalRateText.toLongOrNull() ?: 0L) else 0L,
                            rentalUnit.name,
                        )
                            .onSuccess {
                                onMessage(s.operationSuccess)
                                landNumber = ""
                                parcelName = ""
                                location = ""
                                priceText = ""
                                paidText = ""
                                recipientEntity = ""
                                notes = ""
                                initialStatus = "OWNED"
                                isRentable = false
                                rentalRateText = ""
                                rentalUnit = RentalUnit.DAYS
                            }
                            .onFailure { err ->
                                onMessage(
                                    when (err.message) {
                                        "INSUFFICIENT_BALANCE" -> s.insufficientBalance
                                        "ID_EXPIRED_OR_SUSPENDED" -> s.idExpiredOrSuspended
                                        else -> err.message ?: "Error"
                                    }
                                )
                            }
                        busy = false
                    }
                }) { Text(s.confirm) }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text(s.cancel) }
            },
        )
    }

    val delLand = deleteConfirmLand
    if (delLand != null) {
        AlertDialog(
            onDismissRequest = { deleteConfirmLand = null },
            title = {
                Text(
                    text = if (isArabic) "حذف الأرض نهائياً؟" else "Delete Land Permanently?",
                    color = ExpenseRed,
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Text(
                    if (isArabic) "سيتم حذف الأرض ${delLand.landNumber} (${delLand.parcelName.ifBlank { delLand.location }}) وجميع طلبات البيع/الإيجار المرتبطة بها نهائياً."
                    else "Land ${delLand.landNumber} (${delLand.parcelName.ifBlank { delLand.location }}) and its transfer/rental requests will be permanently deleted."
                )
            },
            confirmButton = {
                Button(
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = ExpenseRed,
                        contentColor = androidx.compose.ui.graphics.Color.White,
                    ),
                    onClick = {
                        scope.launch {
                            onDeleteLand(delLand)
                                .onSuccess { onMessage(if (isArabic) "تم حذف الأرض نهائياً" else "Land deleted") }
                                .onFailure { onMessage(it.message ?: "Error") }
                            deleteConfirmLand = null
                        }
                    },
                ) { Text(if (isArabic) "حذف نهائي" else "Delete") }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmLand = null }) { Text(s.cancel) }
            },
        )
    }
}
