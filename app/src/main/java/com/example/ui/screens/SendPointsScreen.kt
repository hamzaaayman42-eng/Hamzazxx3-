package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.NoteAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.toWesternDigits
import com.example.data.model.CardDirectoryEntry
import com.example.data.model.CardStatus
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.data.model.WalletTransaction
import com.example.data.repository.DirectRecipientResult
import com.example.data.security.BiometricAuthHelper
import com.example.data.security.BiometricCapability
import com.example.ui.components.NumericPinDialog
import com.example.ui.components.UserAvatarBadge
import com.example.ui.theme.IncomeGreen
import kotlinx.coroutines.launch
import java.util.UUID

private enum class SendStep {
    INPUT,
    CONFIRM,
    SUCCESS,
}

/**
 * Direct Remote Transfer screen (no proximity required):
 * 1) Search recipient by @username OR 4-digit Digital ID
 * 2) View & pick recipient's destination account (Main Wallet or any active bank card)
 * 3) Pick own source account (Main Wallet or any active bank card)
 * 4) Enter amount + optional note -> PIN / Biometric -> atomic transfer!
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SendPointsScreen(
    currentProfile: UserProfile,
    cardsState: UiState<List<VirtualCard>>,
    prefillUsername: String = "",
    prefillAmount: Long? = null,
    hasMasterPassword: Boolean,
    biometricEnabled: Boolean = false,
    allowBiometricFromPolicy: Boolean = true,
    onSetMasterPassword: suspend (String) -> Result<Unit>,
    onVerifyMasterPassword: suspend (String) -> Result<Boolean>,
    onLookupDirectRecipient: suspend (String) -> Result<DirectRecipientResult?>,
    onExecuteDirectTransfer: suspend (
        transferId: String,
        senderProfile: UserProfile,
        senderCard: VirtualCard?,
        recipient: DirectRecipientResult,
        recipientCard: CardDirectoryEntry?,
        amount: Long,
        note: String,
    ) -> Result<WalletTransaction>,
    onBack: () -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()

    val biometricCap = remember(context) { BiometricAuthHelper.checkCapability(context) }
    val biometricKind = remember(context) { BiometricAuthHelper.detectHardwareKind(context) }
    val canUseBiometrics = biometricEnabled && allowBiometricFromPolicy &&
        biometricCap == BiometricCapability.AVAILABLE && activity != null

    val ownActiveCards = remember(cardsState) {
        (cardsState as? UiState.Success)?.data
            ?.filter { it.parsedStatus == CardStatus.ACTIVE && !it.isExpiredAt() }
            .orEmpty()
    }

    var step by remember { mutableStateOf(SendStep.INPUT) }
    var queryText by remember(prefillUsername) { mutableStateOf(prefillUsername.trim().removePrefix("@")) }
    var amountText by remember(prefillAmount) { mutableStateOf(prefillAmount?.takeIf { it > 0L }?.toString().orEmpty()) }
    var noteText by remember { mutableStateOf("") }

    var foundRecipient by remember { mutableStateOf<DirectRecipientResult?>(null) }
    var selectedDestCard by remember { mutableStateOf<CardDirectoryEntry?>(null) } // null = recipient Main Wallet
    var selectedSourceCard by remember { mutableStateOf<VirtualCard?>(null) } // null = sender Main Wallet

    var isSearching by remember { mutableStateOf(false) }
    var isSubmitting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var completedTx by remember { mutableStateOf<WalletTransaction?>(null) }
    var pendingTransferId by remember { mutableStateOf("") }
    var showPasswordGate by remember { mutableStateOf(false) }
    var biometricError by remember { mutableStateOf<String?>(null) }

    val availableSourceBalance = selectedSourceCard?.balance ?: currentProfile.balance

    BackHandler {
        if (step == SendStep.CONFIRM && !isSubmitting) step = SendStep.INPUT else onBack()
    }

    LaunchedEffect(prefillUsername) {
        val clean = prefillUsername.trim()
        if (clean.length >= 3) {
            isSearching = true
            onLookupDirectRecipient(clean).onSuccess { res ->
                foundRecipient = res
                selectedDestCard = res?.activeCards?.firstOrNull()
            }
            isSearching = false
        }
    }

    val performTransferNow: () -> Unit = {
        val rec = foundRecipient
        val amount = amountText.toLongOrNull() ?: 0L
        if (rec != null && amount > 0L && !isSubmitting) {
            isSubmitting = true
            errorMessage = null
            scope.launch {
                onExecuteDirectTransfer(
                    pendingTransferId,
                    currentProfile,
                    selectedSourceCard,
                    rec,
                    selectedDestCard,
                    amount,
                    noteText.trim(),
                ).onSuccess { tx ->
                    completedTx = tx
                    step = SendStep.SUCCESS
                }.onFailure { err ->
                    errorMessage = when (err.message) {
                        "INSUFFICIENT_BALANCE" -> if (isArabic) "رصيد الحساب المختار غير كافٍ" else "Insufficient balance in selected account"
                        "SENDER_CARD_UNUSABLE" -> if (isArabic) "بطاقتك غير نشطة أو منتهية" else "Your selected card is inactive or expired"
                        "RECIPIENT_CARD_UNUSABLE" -> if (isArabic) "حساب المستلم المختار غير متاح حالياً" else "Recipient's selected card is unavailable"
                        else -> err.message ?: if (isArabic) "تعذر إتمام التحويل" else "Transfer failed"
                    }
                }
                isSubmitting = false
            }
        }
    }

    val triggerBiometric: () -> Unit = {
        if (canUseBiometrics && activity != null) {
            biometricError = null
            BiometricAuthHelper.authenticate(
                activity = activity,
                title = if (isArabic) "تأكيد التحويل المباشر" else "Confirm Direct Transfer",
                subtitle = s.biometricPromptSubtitle,
                negativeButtonText = s.useBankPassword,
                isArabic = isArabic,
                requireConfirmation = false,
                onSuccess = {
                    showPasswordGate = false
                    performTransferNow()
                },
                onFallbackToPassword = { showPasswordGate = true },
                onError = { msg ->
                    biometricError = msg
                    showPasswordGate = true
                },
            )
        } else {
            showPasswordGate = true
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(if (isArabic) "تحويل مباشر" else "Direct Transfer", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(
                        onClick = { if (step == SendStep.CONFIRM && !isSubmitting) step = SendStep.INPUT else onBack() },
                        modifier = Modifier.testTag("send_back_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                    }
                },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
                    .widthIn(max = 580.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (step) {
                    SendStep.INPUT -> {
                        // Recipient Search Card
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = if (isArabic) "1. ابحث عن المستلم (يوزر نيم أو رقم هوية)" else "1. Find Recipient (@username or 4-digit ID)",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                OutlinedTextField(
                                    value = queryText,
                                    onValueChange = { raw ->
                                        queryText = raw.toWesternDigits().take(24)
                                        foundRecipient = null
                                        selectedDestCard = null
                                        errorMessage = null
                                    },
                                    label = { Text(if (isArabic) "اليوزر نيم أو رقم الهوية (4 أرقام)" else "Username or 4-digit ID") },
                                    placeholder = { Text("@ahmed / 1234") },
                                    leadingIcon = { Icon(Icons.Rounded.AlternateEmail, contentDescription = null) },
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("send_username_input"),
                                    shape = RoundedCornerShape(14.dp),
                                )

                                Button(
                                    onClick = {
                                        isSearching = true
                                        errorMessage = null
                                        scope.launch {
                                            onLookupDirectRecipient(queryText)
                                                .onSuccess { entry ->
                                                    when {
                                                        entry == null -> {
                                                            foundRecipient = null
                                                            errorMessage = if (isArabic) "لم يتم العثور على هذا الحساب" else "No matching account found"
                                                        }
                                                        entry.userId == currentProfile.effectiveUid -> {
                                                            foundRecipient = null
                                                            errorMessage = if (isArabic) "لا يمكنك التحويل إلى نفسك" else "You cannot transfer to yourself"
                                                        }
                                                        !entry.active -> {
                                                            foundRecipient = null
                                                            errorMessage = if (isArabic) "هذا الحساب معطل حالياً" else "This account is currently suspended"
                                                        }
                                                        else -> {
                                                            foundRecipient = entry
                                                            selectedDestCard = entry.activeCards.firstOrNull()
                                                        }
                                                    }
                                                }
                                                .onFailure {
                                                    errorMessage = if (isArabic) "أدخل يوزر نيم صحيح أو رقم هوية من 4 أرقام" else "Enter a valid username or 4-digit ID"
                                                }
                                            isSearching = false
                                        }
                                    },
                                    enabled = !isSearching && queryText.trim().length >= 3,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp)
                                        .testTag("send_lookup_button"),
                                    shape = RoundedCornerShape(12.dp),
                                ) {
                                    if (isSearching) {
                                        CircularProgressIndicator(
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    } else {
                                        Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.size(6.dp))
                                        Text(if (isArabic) "عرض حسابات المستلم" else "Show Recipient Accounts")
                                    }
                                }

                                foundRecipient?.let { rec ->
                                    Surface(
                                        color = IncomeGreen.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        ) {
                                            UserAvatarBadge(
                                                displayName = rec.displayName,
                                                avatarPreset = rec.avatarPreset,
                                                photoUrl = rec.photoUrl,
                                                size = 44.dp,
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(rec.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                                Text(
                                                    text = buildString {
                                                        append("@${rec.username}")
                                                        if (rec.idNumber.isNotBlank()) append(" • ID ${rec.idNumber}")
                                                    },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                )
                                            }
                                            Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = IncomeGreen)
                                        }
                                    }

                                    Text(
                                        text = if (isArabic) "اختر حساب المستلم:" else "Choose recipient account:",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .horizontalScroll(rememberScrollState()),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        FilterChip(
                                            selected = selectedDestCard == null,
                                            onClick = { selectedDestCard = null },
                                            leadingIcon = { Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                            label = { Text(if (isArabic) "المحفظة الرئيسية" else "Main Wallet") },
                                            modifier = Modifier.testTag("send_dest_wallet_chip"),
                                        )
                                        rec.activeCards.forEach { card ->
                                            FilterChip(
                                                selected = selectedDestCard?.effectiveCardId == card.effectiveCardId,
                                                onClick = { selectedDestCard = card },
                                                leadingIcon = { Icon(Icons.Rounded.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                                label = { Text("${card.displayCardName(isArabic)} ••${card.lastFour}") },
                                                modifier = Modifier.testTag("send_dest_card_${card.lastFour}"),
                                            )
                                        }
                                    }
                                    if (rec.activeCards.isEmpty()) {
                                        Text(
                                            text = if (isArabic) {
                                                "لا تظهر بطاقات بنكية مسجلة لهذا المستخدم حالياً — سيتم التحويل لمحفظته الرئيسية."
                                            } else {
                                                "No active bank cards listed for this user — transfer will go to Main Wallet."
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        // Source Account Card
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = if (isArabic) "2. اختر الحساب الذي ستدفع منه" else "2. Pay From Account",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    FilterChip(
                                        selected = selectedSourceCard == null,
                                        onClick = { selectedSourceCard = null },
                                        leadingIcon = { Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                        label = {
                                            Text(
                                                if (isArabic) "المحفظة (${formatNumberWestern(currentProfile.balance)})"
                                                else "Wallet (${formatNumberWestern(currentProfile.balance)})"
                                            )
                                        },
                                        modifier = Modifier.testTag("send_src_wallet_chip"),
                                    )
                                    ownActiveCards.forEach { card ->
                                        FilterChip(
                                            selected = selectedSourceCard?.docId == card.docId,
                                            onClick = { selectedSourceCard = card },
                                            leadingIcon = { Icon(Icons.Rounded.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                            label = {
                                                Text("${card.displayCardName(isArabic)} ••${card.lastFour} (${formatNumberWestern(card.balance)})")
                                            },
                                            modifier = Modifier.testTag("send_src_card_${card.lastFour}"),
                                        )
                                    }
                                }
                            }
                        }

                        // Amount & Note Card
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = if (isArabic) "3. المبلغ والملاحظة" else "3. Amount & Note",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                OutlinedTextField(
                                    value = amountText,
                                    onValueChange = { raw ->
                                        amountText = raw.toWesternDigits().filter { it.isDigit() }.take(8)
                                        errorMessage = null
                                    },
                                    label = { Text(if (isArabic) "المبلغ (${s.virtualEgp})" else "Amount (${s.virtualEgp})") },
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    singleLine = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("send_amount_input"),
                                    shape = RoundedCornerShape(14.dp),
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    listOf(100, 250, 500, 1000).forEach { preset ->
                                        FilterChip(
                                            selected = amountText == preset.toString(),
                                            onClick = { amountText = preset.toString() },
                                            label = { Text("$preset") },
                                            modifier = Modifier.weight(1f),
                                        )
                                    }
                                }
                                OutlinedTextField(
                                    value = noteText,
                                    onValueChange = { noteText = it.take(120) },
                                    label = { Text(if (isArabic) "ملاحظة اختيارية" else "Optional note") },
                                    leadingIcon = { Icon(Icons.Rounded.NoteAlt, contentDescription = null) },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(14.dp),
                                )
                            }
                        }

                        errorMessage?.let { msg ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = msg,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }

                        Button(
                            onClick = {
                                val rec = foundRecipient
                                val amount = amountText.toLongOrNull() ?: 0L
                                when {
                                    currentProfile.disabled -> errorMessage = if (isArabic) "حسابك معطل حالياً" else "Your account is suspended"
                                    rec == null -> errorMessage = if (isArabic) "ابحث عن المستلم أولاً" else "Verify recipient first"
                                    amount <= 0L -> errorMessage = if (isArabic) "أدخل مبلغاً صحيحاً أكبر من صفر" else "Enter an amount greater than 0"
                                    amount > availableSourceBalance -> errorMessage = if (isArabic) "رصيد الحساب المختار غير كافٍ" else "Insufficient balance in selected account"
                                    else -> {
                                        errorMessage = null
                                        pendingTransferId = "dir_${UUID.randomUUID().toString().replace("-", "").take(18)}"
                                        step = SendStep.CONFIRM
                                    }
                                }
                            },
                            enabled = foundRecipient != null && !currentProfile.disabled,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .testTag("send_continue_button"),
                            shape = RoundedCornerShape(16.dp),
                        ) {
                            Text(
                                text = if (isArabic) "مراجعة وتأكيد التحويل" else "Review & Confirm Transfer",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                    }

                    SendStep.CONFIRM -> {
                        val rec = foundRecipient ?: return@Column
                        val amount = amountText.toLongOrNull() ?: 0L
                        val srcLabel = selectedSourceCard?.let { "${it.displayCardName(isArabic)} •••• ${it.lastFour}" }
                            ?: if (isArabic) "المحفظة الرئيسية" else "Main Wallet"
                        val dstLabel = selectedDestCard?.let { "${it.displayCardName(isArabic)} •••• ${it.lastFour}" }
                            ?: if (isArabic) "المحفظة الرئيسية" else "Main Wallet"

                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(22.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text(
                                    text = if (isArabic) "تأكيد التحويل المباشر" else "Confirm Direct Transfer",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                )
                                UserAvatarBadge(
                                    displayName = rec.displayName,
                                    avatarPreset = rec.avatarPreset,
                                    photoUrl = rec.photoUrl,
                                    size = 64.dp,
                                )
                                Text(rec.displayName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text("@${rec.username}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(
                                            text = if (isArabic) "المبلغ المحوّل" else "Amount",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                        Text(
                                            text = "${formatNumberWestern(amount)} ${s.virtualEgp}",
                                            style = MaterialTheme.typography.headlineMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }

                                ConfirmRow(if (isArabic) "من حسابك" else "From", srcLabel)
                                ConfirmRow(if (isArabic) "إلى حساب" else "To", dstLabel)
                                ConfirmRow(
                                    if (isArabic) "رصيدك بعد التحويل" else "Balance After",
                                    "${formatNumberWestern(availableSourceBalance - amount)} ${s.virtualEgp}",
                                )
                                if (noteText.isNotBlank()) ConfirmRow(if (isArabic) "ملاحظة" else "Note", noteText.trim())

                                errorMessage?.let { msg ->
                                    Surface(
                                        color = MaterialTheme.colorScheme.errorContainer,
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Text(
                                            text = msg,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.padding(10.dp),
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        if (isSubmitting) return@Button
                                        if (hasMasterPassword && canUseBiometrics) triggerBiometric()
                                        else showPasswordGate = true
                                    },
                                    enabled = !isSubmitting,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(54.dp)
                                        .testTag("send_confirm_execute_button"),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    if (isSubmitting) {
                                        CircularProgressIndicator(
                                            color = MaterialTheme.colorScheme.onPrimary,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    } else {
                                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null)
                                        Spacer(Modifier.size(8.dp))
                                        Text(
                                            text = if (isArabic) "تأكيد وتحويل الآن" else "Confirm & Send",
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                                OutlinedButton(
                                    onClick = { step = SendStep.INPUT },
                                    enabled = !isSubmitting,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text(if (isArabic) "تعديل البيانات" else "Edit Details")
                                }
                            }
                        }
                    }

                    SendStep.SUCCESS -> {
                        val tx = completedTx
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(26.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = if (isArabic) "تم التحويل" else "Transfer Complete",
                                    tint = IncomeGreen,
                                    modifier = Modifier.size(72.dp),
                                )
                                Text(
                                    text = if (isArabic) "تم التحويل بنجاح!" else "Transfer Complete!",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = IncomeGreen,
                                    fontWeight = FontWeight.Bold,
                                )
                                if (tx != null) {
                                    Text(
                                        text = "${formatNumberWestern(tx.amount)} ${s.virtualEgp} → ${tx.recipientName}",
                                        style = MaterialTheme.typography.titleMedium,
                                        textAlign = TextAlign.Center,
                                    )
                                    val meta = buildString {
                                        append("@${tx.recipientUsername}")
                                        if (tx.cardLastFour.isNotBlank()) append(" • •••• ${tx.cardLastFour}")
                                        if (tx.referenceNumber.isNotBlank()) append(" • ${tx.referenceNumber}")
                                    }
                                    Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Spacer(Modifier.height(6.dp))
                                Button(
                                    onClick = onBack,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .testTag("send_done_button"),
                                    shape = RoundedCornerShape(16.dp),
                                ) {
                                    Text(if (isArabic) "العودة إلى الرئيسية" else "Back to Home", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showPasswordGate) {
        NumericPinDialog(
            isSetupMode = !hasMasterPassword,
            title = if (hasMasterPassword) {
                if (isArabic) "تأكيد التحويل" else "Confirm Transfer"
            } else {
                s.setMasterPayPassword
            },
            onDismiss = {
                showPasswordGate = false
                biometricError = null
            },
            onSetPin = onSetMasterPassword,
            onVerifyPin = onVerifyMasterPassword,
            onSuccess = {
                showPasswordGate = false
                biometricError = null
                performTransferNow()
            },
            showBiometricButton = canUseBiometrics,
            biometricKind = biometricKind,
            onBiometricClick = triggerBiometric,
            externalError = biometricError,
        )
    }
}

@Composable
private fun ConfirmRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
