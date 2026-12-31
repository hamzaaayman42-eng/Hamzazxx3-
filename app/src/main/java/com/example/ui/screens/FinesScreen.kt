package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.formatTimestampWestern
import com.example.data.localization.toWesternDigits
import com.example.data.model.CardStatus
import com.example.data.model.FineRecord
import com.example.data.model.FineStatus
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.data.model.formatCountdownHms
import com.example.data.notifications.FineNotificationHelper
import com.example.data.repository.DirectRecipientResult
import com.example.data.security.BiometricAuthHelper
import com.example.data.security.BiometricCapability
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.NumericPinDialog
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.IncomeGreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FinesScreen(
    currentProfile: UserProfile,
    receivedFines: List<FineRecord>,
    submittedFines: List<FineRecord>,
    cardsState: UiState<List<VirtualCard>>,
    hasMasterPassword: Boolean,
    biometricEnabled: Boolean,
    allowBiometricFromPolicy: Boolean,
    onSetMasterPassword: suspend (String) -> Result<Unit>,
    onVerifyMasterPassword: suspend (String) -> Result<Boolean>,
    onLookupTarget: suspend (String) -> Result<DirectRecipientResult?>,
    onSubmitFine: suspend (
        reporterProfile: UserProfile,
        defendantUid: String,
        defendantUsername: String,
        defendantName: String,
        defendantIdNumber: String,
        baseAmount: Long,
        description: String,
    ) -> Result<FineRecord>,
    onPayFine: suspend (FineRecord, UserProfile, VirtualCard?) -> Result<Long>,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val biometricCap = remember(context) { BiometricAuthHelper.checkCapability(context) }
    val biometricKind = remember(context) { BiometricAuthHelper.detectHardwareKind(context) }
    val canUseBiometrics = biometricEnabled && allowBiometricFromPolicy &&
        biometricCap == BiometricCapability.AVAILABLE && activity != null

    var hasNotifPerm by remember {
        mutableStateOf(FineNotificationHelper.hasNotificationPermission(context))
    }
    val notifLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasNotifPerm = granted
    }

    // Live 1-second clock for countdown timer & overdue hourly penalty
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    var selectedTab by remember { mutableIntStateOf(0) } // 0 = My Fines, 1 = Report Fine, 2 = My Reports
    var payTargetFine by remember { mutableStateOf<FineRecord?>(null) }
    var selectedPayCard by remember { mutableStateOf<VirtualCard?>(null) } // null = Main Wallet
    var showPinDialog by remember { mutableStateOf(false) }
    var paying by remember { mutableStateOf(false) }
    var biometricError by remember { mutableStateOf<String?>(null) }

    val activeCards = remember(cardsState) {
        (cardsState as? UiState.Success)?.data
            ?.filter { it.parsedStatus == CardStatus.ACTIVE && !it.isExpiredAt() }
            .orEmpty()
    }
    val unpaidApprovedCount = remember(receivedFines) {
        receivedFines.count { it.parsedStatus == FineStatus.APPROVED }
    }

    // Submit form state
    var targetQuery by remember { mutableStateOf("") }
    var targetUser by remember { mutableStateOf<DirectRecipientResult?>(null) }
    var searchingTarget by remember { mutableStateOf(false) }
    var amountText by remember { mutableStateOf("") }
    var descriptionText by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var formError by remember { mutableStateOf<String?>(null) }

    val executePaymentNow: () -> Unit = {
        val target = payTargetFine
        if (target != null && !paying) {
            paying = true
            scope.launch {
                onPayFine(target, currentProfile, selectedPayCard)
                    .onSuccess { total ->
                        payTargetFine = null
                        snackbarHostState.showSnackbar(
                            if (isArabic) {
                                "تم سداد الغرامة بمبلغ ${formatNumberWestern(total)} ${s.virtualEgp}"
                            } else {
                                "Fine paid (${formatNumberWestern(total)} ${s.virtualEgp})"
                            },
                        )
                    }
                    .onFailure { err ->
                        val msg = when (err.message) {
                            "INSUFFICIENT_BALANCE" -> if (isArabic) "الرصيد غير كافٍ في الحساب المختار" else "Insufficient balance in selected account"
                            "CARD_NOT_USABLE" -> if (isArabic) "البطاقة المختارة غير نشطة أو منتهية" else "Selected card is inactive or expired"
                            else -> err.message ?: if (isArabic) "تعذر سداد الغرامة" else "Failed to pay fine"
                        }
                        snackbarHostState.showSnackbar(msg)
                    }
                paying = false
            }
        }
    }

    val triggerBiometricPay: () -> Unit = {
        val target = payTargetFine
        if (canUseBiometrics && activity != null && target != null) {
            biometricError = null
            BiometricAuthHelper.authenticate(
                activity = activity,
                title = if (isArabic) "تأكيد سداد الغرامة" else "Confirm Fine Payment",
                subtitle = s.biometricPromptSubtitle,
                negativeButtonText = s.useBankPassword,
                isArabic = isArabic,
                requireConfirmation = false,
                onSuccess = {
                    showPinDialog = false
                    executePaymentNow()
                },
                onFallbackToPassword = { showPinDialog = true },
                onError = { msg ->
                    biometricError = msg
                    showPinDialog = true
                },
            )
        } else {
            showPinDialog = true
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Gavel,
                            contentDescription = null,
                            tint = ExpenseRed,
                        )
                        Text(
                            text = if (isArabic) "نظام الغرامات" else "Fines System",
                            fontWeight = FontWeight.Bold,
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("fines_back_button"),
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
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!hasNotifPerm && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.secondary,
                            )
                            Text(
                                text = if (isArabic) {
                                    "فعّل الإشعارات لتصلك رسالة فورية عند اعتماد أي غرامة عليك."
                                } else {
                                    "Enable notifications to receive instant alerts for approved fines."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(
                                onClick = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                                modifier = Modifier.testTag("fines_enable_notif_button"),
                            ) {
                                Text(if (isArabic) "تفعيل" else "Enable")
                            }
                        }
                    }
                }

                // Tabs
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = selectedTab == 0,
                        onClick = { selectedTab = 0 },
                        label = {
                            val label = if (isArabic) "غرامتي المطلوبة" else "My Fines"
                            Text(if (unpaidApprovedCount > 0) "$label ($unpaidApprovedCount)" else label)
                        },
                        modifier = Modifier.testTag("fines_tab_received"),
                    )
                    FilterChip(
                        selected = selectedTab == 1,
                        onClick = { selectedTab = 1 },
                        label = { Text(if (isArabic) "رفع غرامة" else "File a Fine") },
                        modifier = Modifier.testTag("fines_tab_submit"),
                    )
                    FilterChip(
                        selected = selectedTab == 2,
                        onClick = { selectedTab = 2 },
                        label = {
                            val label = if (isArabic) "بلاغاتي" else "Submitted"
                            Text(if (submittedFines.isNotEmpty()) "$label (${submittedFines.size})" else label)
                        },
                        modifier = Modifier.testTag("fines_tab_submitted"),
                    )
                }

                when (selectedTab) {
                    0 -> {
                        if (receivedFines.isEmpty()) {
                            EmptyStatePanel(
                                icon = Icons.Rounded.Gavel,
                                title = if (isArabic) "لا توجد غرامات عليك" else "No fines on your account",
                                description = if (isArabic) {
                                    "إذا اعتمدت الإدارة أي غرامة عليك ستظهر هنا مع مهلة ساعة واحدة للسداد."
                                } else {
                                    "Approved fines assigned to you will appear here with a 1-hour payment window."
                                },
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                items(receivedFines, key = { it.effectiveId }) { fine ->
                                    ReceivedFineCard(
                                        fine = fine,
                                        nowMillis = nowMillis,
                                        isArabic = isArabic,
                                        currencyLabel = s.virtualEgp,
                                        onPayClick = {
                                            payTargetFine = fine
                                            selectedPayCard = activeCards.firstOrNull()
                                        },
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        LazyColumn(
                            contentPadding = PaddingValues(bottom = 28.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            item {
                                Card(
                                    shape = RoundedCornerShape(18.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(16.dp),
                                        verticalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Text(
                                            text = if (isArabic) "رفع غرامة على مستخدم" else "Submit Fine Against a User",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = if (isArabic) {
                                                "ستصل الغرامة للإدارة للمراجعة أولاً. إذا تمت الموافقة، تصل رسالة للشخص وعليه سدادها خلال ساعة وإلا تزيد +100 جنيه كل ساعة."
                                            } else {
                                                "The fine is reviewed by Admin first. If approved, the user gets notified and must pay within 1 hour or +100 EGP is added every hour."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )

                                        OutlinedTextField(
                                            value = targetQuery,
                                            onValueChange = { raw ->
                                                targetQuery = raw.toWesternDigits().take(24)
                                                targetUser = null
                                                formError = null
                                            },
                                            label = {
                                                Text(
                                                    if (isArabic) "اليوزر نيم أو رقم الهوية (4 أرقام)"
                                                    else "Username or 4-digit ID"
                                                )
                                            },
                                            placeholder = { Text("@username / 1234") },
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("fine_target_input"),
                                        )

                                        OutlinedButton(
                                            enabled = !searchingTarget && targetQuery.trim().length >= 3,
                                            onClick = {
                                                searchingTarget = true
                                                formError = null
                                                scope.launch {
                                                    onLookupTarget(targetQuery)
                                                        .onSuccess { res ->
                                                            when {
                                                                res == null -> formError = if (isArabic) "لم يتم العثور على المستخدم" else "User not found"
                                                                res.userId == currentProfile.effectiveUid -> formError = if (isArabic) "لا يمكنك رفع غرامة على نفسك" else "You cannot fine yourself"
                                                                else -> targetUser = res
                                                            }
                                                        }
                                                        .onFailure {
                                                            formError = if (isArabic) "أدخل يوزر نيم صحيح أو رقم هوية من 4 أرقام" else "Enter a valid username or 4-digit ID"
                                                        }
                                                    searchingTarget = false
                                                }
                                            },
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("fine_lookup_button"),
                                        ) {
                                            if (searchingTarget) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Spacer(Modifier.width(6.dp))
                                                Text(if (isArabic) "بحث والتحقق" else "Search & Verify")
                                            }
                                        }

                                        targetUser?.let { rec ->
                                            Surface(
                                                color = IncomeGreen.copy(alpha = 0.12f),
                                                shape = RoundedCornerShape(12.dp),
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                ) {
                                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = IncomeGreen)
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(rec.displayName, fontWeight = FontWeight.Bold)
                                                        Text(
                                                            text = buildString {
                                                                append("@${rec.username}")
                                                                if (rec.idNumber.isNotBlank()) append(" • ID ${rec.idNumber}")
                                                            },
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        OutlinedTextField(
                                            value = amountText,
                                            onValueChange = { raw ->
                                                amountText = raw.toWesternDigits().filter { it.isDigit() }.take(8)
                                                formError = null
                                            },
                                            label = {
                                                Text(if (isArabic) "قيمة الغرامة الأساسية (جنيه)" else "Base Fine Amount (EGP)")
                                            },
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            singleLine = true,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("fine_amount_input"),
                                        )

                                        OutlinedTextField(
                                            value = descriptionText,
                                            onValueChange = {
                                                descriptionText = it.take(300)
                                                formError = null
                                            },
                                            label = {
                                                Text(if (isArabic) "وصف وسبب الغرامة" else "Fine Description / Reason")
                                            },
                                            minLines = 3,
                                            maxLines = 5,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("fine_description_input"),
                                        )

                                        formError?.let { msg ->
                                            Text(msg, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                                        }

                                        Button(
                                            enabled = !submitting && targetUser != null && (amountText.toLongOrNull() ?: 0L) > 0L && descriptionText.trim().length >= 3,
                                            onClick = {
                                                val rec = targetUser ?: return@Button
                                                val amt = amountText.toLongOrNull() ?: 0L
                                                submitting = true
                                                formError = null
                                                scope.launch {
                                                    onSubmitFine(
                                                        currentProfile,
                                                        rec.userId,
                                                        rec.username,
                                                        rec.displayName,
                                                        rec.idNumber,
                                                        amt,
                                                        descriptionText.trim(),
                                                    ).onSuccess {
                                                        targetQuery = ""
                                                        targetUser = null
                                                        amountText = ""
                                                        descriptionText = ""
                                                        selectedTab = 2
                                                        snackbarHostState.showSnackbar(
                                                            if (isArabic) "تم إرسال الغرامة للإدارة للمراجعة"
                                                            else "Fine submitted for Admin review",
                                                        )
                                                    }.onFailure { err ->
                                                        formError = err.message ?: if (isArabic) "تعذر إرسال الغرامة" else "Failed to submit fine"
                                                    }
                                                    submitting = false
                                                }
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(50.dp)
                                                .testTag("fine_submit_button"),
                                        ) {
                                            if (submitting) {
                                                CircularProgressIndicator(
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                    strokeWidth = 2.dp,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            } else {
                                                Text(
                                                    text = if (isArabic) "إرسال الغرامة للإدارة" else "Submit Fine to Admin",
                                                    fontWeight = FontWeight.Bold,
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    2 -> {
                        if (submittedFines.isEmpty()) {
                            EmptyStatePanel(
                                icon = Icons.Rounded.Gavel,
                                title = if (isArabic) "لم ترسل أي غرامات بعد" else "No submitted fines yet",
                                description = if (isArabic) {
                                    "يمكنك رفع غرامة من تبويب «رفع غرامة» لمتابعة حالة موافقة الإدارة عليها هنا."
                                } else {
                                    "Submit a fine from the File a Fine tab to track Admin review status here."
                                },
                            )
                        } else {
                            LazyColumn(
                                contentPadding = PaddingValues(bottom = 24.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(submittedFines, key = { it.effectiveId }) { fine ->
                                    SubmittedFineCard(
                                        fine = fine,
                                        nowMillis = nowMillis,
                                        isArabic = isArabic,
                                        currencyLabel = s.virtualEgp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Pay Fine Account Selection Dialog
    val targetFine = payTargetFine
    if (targetFine != null && !showPinDialog) {
        val breakdown = targetFine.penaltyBreakdown(nowMillis)
        val availableSourceBal = selectedPayCard?.balance ?: currentProfile.balance
        val hasEnough = availableSourceBal >= breakdown.totalDue

        AlertDialog(
            onDismissRequest = { if (!paying) payTargetFine = null },
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = if (isArabic) "سداد الغرامة" else "Pay Fine",
                    fontWeight = FontWeight.Bold,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        color = if (breakdown.isOverdue) ExpenseRed.copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "${if (isArabic) "الأساسي" else "Base"}: ${formatNumberWestern(breakdown.baseAmount)} ${s.virtualEgp}",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            if (breakdown.latePenalty > 0L) {
                                Text(
                                    text = "${if (isArabic) "غرامة التأخير" else "Late fee"} (${breakdown.overdueHours}h): +${formatNumberWestern(breakdown.latePenalty)} ${s.virtualEgp}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = ExpenseRed,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                            Text(
                                text = "${if (isArabic) "الإجمالي المطلوب" else "Total Due"}: ${formatNumberWestern(breakdown.totalDue)} ${s.virtualEgp}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (breakdown.isOverdue) ExpenseRed else MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }

                    Text(
                        text = if (isArabic) "اختر حساب الدفع:" else "Select payment source:",
                        style = MaterialTheme.typography.labelLarge,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = selectedPayCard == null,
                            onClick = { selectedPayCard = null },
                            leadingIcon = { Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(16.dp)) },
                            label = {
                                Text(
                                    if (isArabic) "المحفظة (${formatNumberWestern(currentProfile.balance)})"
                                    else "Wallet (${formatNumberWestern(currentProfile.balance)})"
                                )
                            },
                        )
                        activeCards.forEach { card ->
                            FilterChip(
                                selected = selectedPayCard?.docId == card.docId,
                                onClick = { selectedPayCard = card },
                                leadingIcon = { Icon(Icons.Rounded.CreditCard, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                label = {
                                    Text("${card.displayCardName(isArabic)} ••${card.lastFour} (${formatNumberWestern(card.balance)})")
                                },
                            )
                        }
                    }

                    if (!hasEnough) {
                        Text(
                            text = if (isArabic) "الرصيد غير كافٍ في الحساب المختار" else "Insufficient balance in selected account",
                            color = ExpenseRed,
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !paying && hasEnough,
                    onClick = {
                        if (hasMasterPassword && canUseBiometrics) {
                            triggerBiometricPay()
                        } else {
                            showPinDialog = true
                        }
                    },
                    modifier = Modifier.testTag("fine_confirm_pay_button"),
                ) {
                    if (paying) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                    } else {
                        Text(if (isArabic) "متابعة والدفع" else "Continue & Pay")
                    }
                }
            },
            dismissButton = {
                TextButton(enabled = !paying, onClick = { payTargetFine = null }) {
                    Text(s.cancel)
                }
            },
        )
    }

    if (showPinDialog) {
        NumericPinDialog(
            isSetupMode = !hasMasterPassword,
            title = if (hasMasterPassword) {
                if (isArabic) "تأكيد سداد الغرامة" else "Confirm Fine Payment"
            } else {
                s.setMasterPayPassword
            },
            onDismiss = {
                showPinDialog = false
                biometricError = null
            },
            onSetPin = onSetMasterPassword,
            onVerifyPin = onVerifyMasterPassword,
            onSuccess = {
                showPinDialog = false
                biometricError = null
                executePaymentNow()
            },
            showBiometricButton = canUseBiometrics,
            biometricKind = biometricKind,
            onBiometricClick = triggerBiometricPay,
            externalError = biometricError,
        )
    }
}

@Composable
private fun ReceivedFineCard(
    fine: FineRecord,
    nowMillis: Long,
    isArabic: Boolean,
    currencyLabel: String,
    onPayClick: () -> Unit,
) {
    val breakdown = fine.penaltyBreakdown(nowMillis)
    val isApproved = fine.parsedStatus == FineStatus.APPROVED
    val isPaid = fine.parsedStatus == FineStatus.PAID
    val accent = when (fine.parsedStatus) {
        FineStatus.APPROVED -> if (breakdown.isOverdue) ExpenseRed else Color(0xFFD97706)
        FineStatus.PAID -> IncomeGreen
        FineStatus.REJECTED -> MaterialTheme.colorScheme.onSurfaceVariant
        FineStatus.PENDING_REVIEW -> MaterialTheme.colorScheme.primary
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isApproved) 1.5.dp else 1.dp,
            color = if (isApproved) accent else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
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
                    text = formatTimestampWestern(fine.approvedAt ?: fine.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Text(
                text = fine.description,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
            )

            Text(
                text = if (isArabic) "مقدمة من: ${fine.reporterName} (@${fine.reporterUsername})"
                else "Filed by: ${fine.reporterName} (@${fine.reporterUsername})",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )

            if (isApproved) {
                Surface(
                    color = accent.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = if (breakdown.isOverdue) Icons.Rounded.WarningAmber else Icons.Rounded.Timer,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = if (breakdown.isOverdue) {
                                    if (isArabic) "متأخر ${breakdown.overdueHours} ساعة (+${formatNumberWestern(breakdown.latePenalty)})"
                                    else "Overdue ${breakdown.overdueHours}h (+${formatNumberWestern(breakdown.latePenalty)})"
                                } else {
                                    if (isArabic) "المهلة المتبقية: ${formatCountdownHms(breakdown.remainingMillisToDue)}"
                                    else "Time left: ${formatCountdownHms(breakdown.remainingMillisToDue)}"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = accent,
                            )
                        }
                        Text(
                            text = "${formatNumberWestern(breakdown.totalDue)} $currencyLabel",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = accent,
                        )
                    }
                }

                Text(
                    text = if (isArabic) {
                        "الأصل: ${formatNumberWestern(breakdown.baseAmount)} • تزيد +${formatNumberWestern(fine.hourlyPenalty.coerceAtLeast(1L))} جنيه كل ساعة بعد المهلة"
                    } else {
                        "Base: ${formatNumberWestern(breakdown.baseAmount)} • +${formatNumberWestern(fine.hourlyPenalty.coerceAtLeast(1L))} EGP/hr after deadline"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Button(
                    onClick = onPayClick,
                    colors = ButtonDefaults.buttonColors(containerColor = if (breakdown.isOverdue) ExpenseRed else MaterialTheme.colorScheme.primary),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("fine_pay_button_${fine.effectiveId}"),
                ) {
                    Text(
                        text = if (isArabic) {
                            "سداد الغرامة الآن (${formatNumberWestern(breakdown.totalDue)})"
                        } else {
                            "Pay Fine Now (${formatNumberWestern(breakdown.totalDue)})"
                        },
                        fontWeight = FontWeight.Bold,
                    )
                }
            } else if (isPaid) {
                Surface(
                    color = IncomeGreen.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = if (isArabic) {
                            "تم سداد ${formatNumberWestern(fine.paidAmount)} $currencyLabel" +
                                if (fine.paidPenalty > 0L) " (شامل تأخير +${formatNumberWestern(fine.paidPenalty)})" else ""
                        } else {
                            "Paid ${formatNumberWestern(fine.paidAmount)} $currencyLabel" +
                                if (fine.paidPenalty > 0L) " (incl. +${formatNumberWestern(fine.paidPenalty)} late fee)" else ""
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = IncomeGreen,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun SubmittedFineCard(
    fine: FineRecord,
    nowMillis: Long,
    isArabic: Boolean,
    currencyLabel: String,
) {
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
                Text(
                    text = "${fine.defendantName} (@${fine.defendantUsername})",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.14f),
                ) {
                    Text(
                        text = fine.parsedStatus.label(isArabic),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            Text(fine.description, style = MaterialTheme.typography.bodySmall)
            Text(
                text = "${formatNumberWestern(fine.baseAmount)} $currencyLabel" +
                    if (fine.parsedStatus == FineStatus.APPROVED && breakdown.latePenalty > 0L) {
                        " → ${formatNumberWestern(breakdown.totalDue)} $currencyLabel"
                    } else "",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
            )
            if (fine.adminNote.isNotBlank()) {
                Text(
                    text = if (isArabic) "ملاحظة الإدارة: ${fine.adminNote}" else "Admin note: ${fine.adminNote}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
