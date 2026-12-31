package com.example.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.formatTimestampWestern
import com.example.data.localization.toWesternDigits
import com.example.data.model.CardStatus
import com.example.data.model.DigitalId
import com.example.data.model.IdDirectoryEntry
import com.example.data.model.LandRecord
import com.example.data.model.LandTransferRequest
import com.example.data.model.LandTransferStatus
import com.example.data.model.RentalUnit
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.data.security.BiometricAuthHelper
import com.example.data.security.BiometricCapability
import com.example.ui.components.NumericPinDialog
import com.example.ui.components.UserAvatarBadge
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.IncomeGreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LandTransferScreen(
    currentProfile: UserProfile,
    digitalId: DigitalId?,
    landsState: UiState<List<LandRecord>>,
    cardsState: UiState<List<VirtualCard>>,
    incomingRequests: List<LandTransferRequest>,
    outgoingRequests: List<LandTransferRequest>,
    hasMasterPassword: Boolean,
    biometricEnabled: Boolean,
    allowBiometricFromPolicy: Boolean,
    onSetMasterPassword: suspend (String) -> Result<Unit>,
    onVerifyMasterPassword: suspend (String) -> Result<Boolean>,
    onLookupBuyerById: suspend (String) -> Result<IdDirectoryEntry?>,
    onCreateSaleRequest: suspend (
        land: LandRecord,
        sellerProfile: UserProfile,
        sellerIdNumber: String,
        sellerPayoutCard: VirtualCard?,
        buyerEntry: IdDirectoryEntry,
        salePrice: Long,
    ) -> Result<LandTransferRequest>,
    onCreateRentalRequest: suspend (
        land: LandRecord,
        ownerProfile: UserProfile,
        ownerIdNumber: String,
        ownerPayoutCard: VirtualCard?,
        tenantEntry: IdDirectoryEntry,
        rentalUnit: RentalUnit,
        ratePerUnit: Long,
        durationCount: Long,
    ) -> Result<LandTransferRequest>,
    onCancelOrRejectRequest: suspend (LandTransferRequest, LandTransferStatus) -> Result<Unit>,
    onExecuteAtomicPurchase: suspend (
        request: LandTransferRequest,
        buyerProfile: UserProfile,
        buyerIdNumber: String,
        buyerPaymentCard: VirtualCard?,
    ) -> Result<Unit>,
    onExecuteAtomicRental: suspend (
        request: LandTransferRequest,
        tenantProfile: UserProfile,
        tenantPaymentCard: VirtualCard?,
    ) -> Result<Unit>,
    onBack: () -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val biometricCap = remember(context) { BiometricAuthHelper.checkCapability(context) }
    val biometricKind = remember(context) { BiometricAuthHelper.detectHardwareKind(context) }
    val canUseBiometrics = biometricEnabled && allowBiometricFromPolicy &&
        biometricCap == BiometricCapability.AVAILABLE && activity != null

    val pendingIncoming = remember(incomingRequests) {
        incomingRequests.filter { it.parsedStatus == LandTransferStatus.PENDING_APPROVAL }
    }
    var selectedTab by remember { mutableIntStateOf(if (pendingIncoming.isNotEmpty()) 1 else 0) }

    val loadedLands = (landsState as? UiState.Success)?.data.orEmpty()
    val sellableLands = remember(loadedLands) {
        loadedLands.filter { it.parsedStatus.isSellable && it.activeTransferId.isBlank() }
    }
    val activeCards = remember(cardsState) {
        (cardsState as? UiState.Success)?.data.orEmpty()
            .filter { it.parsedStatus == CardStatus.ACTIVE && !it.isExpiredAt() }
    }

    // State for purchase confirmation & PIN gate
    var pendingPurchaseReq by remember { mutableStateOf<LandTransferRequest?>(null) }
    var pendingPurchaseCard by remember { mutableStateOf<VirtualCard?>(null) }
    var showPinDialog by remember { mutableStateOf(false) }
    var busyRequestId by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onBack)

    fun showMessage(msg: String) {
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    fun executePurchaseNow() {
        val req = pendingPurchaseReq ?: return
        val payCard = pendingPurchaseCard
        val buyerIdNum = digitalId?.idNumber.orEmpty()
        pendingPurchaseReq = null
        scope.launch {
            busyRequestId = req.requestId
            val result = if (req.isRental) {
                onExecuteAtomicRental(req, currentProfile, payCard)
            } else {
                onExecuteAtomicPurchase(req, currentProfile, buyerIdNum, payCard)
            }
            result
                .onSuccess {
                    showMessage(
                        if (req.isRental) {
                            if (isArabic) "تم تأكيد الإيجار بنجاح ✓" else "Rental confirmed successfully ✓"
                        } else {
                            if (isArabic) "تم شراء الأرض ونقل الملكية بنجاح" else "Land purchased and ownership transferred"
                        }
                    )
                    selectedTab = 2
                }
                .onFailure { err ->
                    val readable = when (err.message) {
                        "INSUFFICIENT_BALANCE" -> s.insufficientBalance
                        "REQUEST_NOT_PENDING" -> if (isArabic) "هذا الطلب لم يعد متاحاً" else "Request is no longer pending"
                        else -> err.message ?: if (isArabic) "تعذر إتمام العملية" else "Operation failed"
                    }
                    showMessage(readable)
                }
            busyRequestId = null
        }
    }

    fun triggerAuthForPurchase() {
        if (canUseBiometrics && hasMasterPassword && activity != null) {
            BiometricAuthHelper.authenticate(
                activity = activity,
                title = s.biometricPromptTitle,
                subtitle = s.confirmPurchaseButton,
                negativeButtonText = s.useBankPassword,
                isArabic = isArabic,
                requireConfirmation = true,
                onSuccess = { executePurchaseNow() },
                onFallbackToPassword = { showPinDialog = true },
                onError = { msg ->
                    if (!msg.isNullOrBlank()) showMessage(msg)
                    showPinDialog = true
                },
            )
        } else {
            showPinDialog = true
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(s.landTransferTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("land_transfer_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            TabRow(selectedTabIndex = selectedTab) {
                Tab(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    text = {
                        Text(
                            s.sellMyLandTab,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (selectedTab == 0) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    modifier = Modifier.testTag("land_transfer_tab_sell"),
                )
                Tab(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    text = {
                        val suffix = if (pendingIncoming.isNotEmpty()) " (${pendingIncoming.size})" else ""
                        Text(
                            "${s.incomingRequestsTab}$suffix",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (selectedTab == 1) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    modifier = Modifier.testTag("land_transfer_tab_incoming"),
                )
                Tab(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    text = {
                        Text(
                            s.transferHistoryTab,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (selectedTab == 2) FontWeight.Bold else FontWeight.Normal,
                        )
                    },
                    modifier = Modifier.testTag("land_transfer_tab_history"),
                )
            }

            when (selectedTab) {
                0 -> SellLandTab(
                    isArabic = isArabic,
                    currentProfile = currentProfile,
                    digitalId = digitalId,
                    sellableLands = sellableLands,
                    activeCards = activeCards,
                    onLookupBuyerById = onLookupBuyerById,
                    onCreateSaleRequest = onCreateSaleRequest,
                    onCreateRentalRequest = onCreateRentalRequest,
                    onSuccess = { isRent ->
                        showMessage(
                            if (isRent) {
                                if (isArabic) "تم إرسال عرض الإيجار وقفل الأرض لحين موافقة المستأجر"
                                else "Rental offer sent and land locked pending tenant approval"
                            } else {
                                if (isArabic) "تم إرسال طلب بيع الأرض وقفلها لحين موافقة المشتري"
                                else "Sale request sent and land locked pending buyer approval"
                            }
                        )
                        selectedTab = 2
                    },
                    onError = { showMessage(it) },
                )

                1 -> IncomingLandRequestsTab(
                    isArabic = isArabic,
                    currentProfile = currentProfile,
                    pendingRequests = pendingIncoming,
                    activeCards = activeCards,
                    busyRequestId = busyRequestId,
                    onConfirmClick = { req, chosenCard ->
                        val available = chosenCard?.balance ?: currentProfile.balance
                        if (available < req.salePrice) {
                            showMessage(s.insufficientBalance)
                        } else {
                            pendingPurchaseReq = req
                            pendingPurchaseCard = chosenCard
                        }
                    },
                    onRejectClick = { req ->
                        scope.launch {
                            busyRequestId = req.requestId
                            onCancelOrRejectRequest(req, LandTransferStatus.REJECTED)
                                .onSuccess {
                                    showMessage(if (isArabic) "تم رفض الطلب وتحرير الأرض" else "Request rejected and land released")
                                }
                                .onFailure { err ->
                                    showMessage(err.message ?: "Error")
                                }
                            busyRequestId = null
                        }
                    },
                )

                2 -> TransferHistoryTab(
                    isArabic = isArabic,
                    currentUserId = currentProfile.effectiveUid,
                    outgoingRequests = outgoingRequests,
                    incomingRequests = incomingRequests,
                    busyRequestId = busyRequestId,
                    onCancelOutgoing = { req ->
                        scope.launch {
                            busyRequestId = req.requestId
                            onCancelOrRejectRequest(req, LandTransferStatus.CANCELLED)
                                .onSuccess {
                                    showMessage(if (isArabic) "تم إلغاء الطلب وتحرير الأرض" else "Request cancelled and land released")
                                }
                                .onFailure { err ->
                                    showMessage(err.message ?: "Error")
                                }
                            busyRequestId = null
                        }
                    },
                )
            }
        }
    }

    // Final summary confirmation dialog before Bank PIN / Biometrics
    pendingPurchaseReq?.let { req ->
        val payingCard = pendingPurchaseCard
        val sourceText = payingCard?.let { "${it.displayCardName(isArabic)} •••• ${it.lastFour}" } ?: s.mainWalletLabel
        AlertDialog(
            onDismissRequest = { pendingPurchaseReq = null },
            title = { Text(s.confirmSensitiveAction, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (req.isRental) {
                            if (isArabic) {
                                "أنت على وشك استئجار هذه الأرض لمدة ${req.rentalDuration} ${req.parsedRentalUnit.unitShort(true)} بسعر ${formatNumberWestern(req.rentalRate)} ج.م لكل ${req.parsedRentalUnit.unitShort(true)}."
                            } else {
                                "You are about to rent this parcel for ${req.rentalDuration} ${req.parsedRentalUnit.unitShort(false)} at ${formatNumberWestern(req.rentalRate)} EGP per ${req.parsedRentalUnit.unitShort(false)}."
                            }
                        } else {
                            if (isArabic) {
                                "أنت على وشك شراء الأرض ونقل ملكيتها نهائياً إلى حسابك."
                            } else {
                                "You are about to purchase this land and transfer ownership permanently to your account."
                            }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SummaryRow(s.landNumberLabel, req.landNumber)
                    if (req.parcelName.isNotBlank()) SummaryRow(s.parcelNameLabel, req.parcelName)
                    SummaryRow(
                        if (req.isRental) (if (isArabic) "المالك" else "Owner") else (if (isArabic) "البائع" else "Seller"),
                        req.sellerName,
                    )
                    if (req.isRental) {
                        SummaryRow(
                            if (isArabic) "المدة والسعر" else "Terms",
                            "${req.rentalDuration} ${req.parsedRentalUnit.unitShort(isArabic)} × ${formatNumberWestern(req.rentalRate)}",
                        )
                    }
                    SummaryRow(
                        if (req.isRental) (if (isArabic) "إجمالي الإيجار" else "Total Rent") else s.salePriceLabel,
                        "${formatNumberWestern(req.salePrice)} ${s.virtualEgp}",
                    )
                    SummaryRow(s.paymentSourceLabel, sourceText)
                }
            },
            confirmButton = {
                Button(
                    onClick = { triggerAuthForPurchase() },
                    modifier = Modifier.testTag("land_purchase_confirm_auth_button"),
                ) {
                    Text(
                        if (req.isRental) (if (isArabic) "تأكيد الإيجار" else "Confirm Rental")
                        else s.confirmPurchaseButton,
                        fontWeight = FontWeight.Bold,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingPurchaseReq = null }) { Text(s.cancel) }
            },
        )
    }

    if (showPinDialog) {
        NumericPinDialog(
            isSetupMode = !hasMasterPassword,
            title = s.verifyMasterPayPassword,
            subtitle = s.confirmPurchaseButton,
            showBiometricButton = canUseBiometrics && hasMasterPassword,
            biometricKind = biometricKind,
            onBiometricClick = {
                showPinDialog = false
                triggerAuthForPurchase()
            },
            onDismiss = {
                showPinDialog = false
                pendingPurchaseReq = null
            },
            onSetPin = onSetMasterPassword,
            onVerifyPin = onVerifyMasterPassword,
            onSuccess = {
                showPinDialog = false
                executePurchaseNow()
            },
        )
    }
}

@Composable
private fun SellLandTab(
    isArabic: Boolean,
    currentProfile: UserProfile,
    digitalId: DigitalId?,
    sellableLands: List<LandRecord>,
    activeCards: List<VirtualCard>,
    onLookupBuyerById: suspend (String) -> Result<IdDirectoryEntry?>,
    onCreateSaleRequest: suspend (
        land: LandRecord,
        sellerProfile: UserProfile,
        sellerIdNumber: String,
        sellerPayoutCard: VirtualCard?,
        buyerEntry: IdDirectoryEntry,
        salePrice: Long,
    ) -> Result<LandTransferRequest>,
    onCreateRentalRequest: suspend (
        land: LandRecord,
        ownerProfile: UserProfile,
        ownerIdNumber: String,
        ownerPayoutCard: VirtualCard?,
        tenantEntry: IdDirectoryEntry,
        rentalUnit: RentalUnit,
        ratePerUnit: Long,
        durationCount: Long,
    ) -> Result<LandTransferRequest>,
    onSuccess: (Boolean) -> Unit,
    onError: (String) -> Unit,
) {
    val s = LocalAppStrings.current
    val scope = rememberCoroutineScope()

    var isRentMode by remember { mutableStateOf(false) }
    var selectedLand by remember(sellableLands) { mutableStateOf(sellableLands.firstOrNull()) }
    var buyerIdInput by remember { mutableStateOf("") }
    var verifiedBuyer by remember { mutableStateOf<IdDirectoryEntry?>(null) }
    var lookupLoading by remember { mutableStateOf(false) }
    var priceInput by remember { mutableStateOf("") }
    var rentalUnit by remember { mutableStateOf(RentalUnit.DAYS) }
    var rentalRateInput by remember { mutableStateOf("") }
    var rentalDurationInput by remember { mutableStateOf("1") }
    var payoutCard by remember { mutableStateOf<VirtualCard?>(null) }
    var submitting by remember { mutableStateOf(false) }
    var showReview by remember { mutableStateOf(false) }

    val computedRentTotal = remember(rentalRateInput, rentalDurationInput) {
        val rate = rentalRateInput.toLongOrNull() ?: 0L
        val dur = rentalDurationInput.toLongOrNull() ?: 0L
        if (rate > 0L && dur > 0L) rate * dur else 0L
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Sale vs Rental Pill Switcher
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = !isRentMode,
                        onClick = { isRentMode = false },
                        label = {
                            Text(
                                text = if (isArabic) "بيع ونقل ملكية" else "Sell Land",
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("land_mode_sale"),
                    )
                    FilterChip(
                        selected = isRentMode,
                        onClick = { isRentMode = true },
                        label = {
                            Text(
                                text = if (isArabic) "إيجار أرض" else "Rent Land",
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        },
                        modifier = Modifier.weight(1f).testTag("land_mode_rent"),
                    )
                }
            }
        }
        item {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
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
        }

        if (sellableLands.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            Icons.Rounded.Landscape,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(40.dp),
                        )
                        Text(
                            text = if (isArabic) "لا توجد أراضٍ متاحة للبيع حالياً" else "No lands available to sell",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = if (isArabic) {
                                "الأراضي قيد النقل أو المسجلة بحالة أخرى لا يمكن عرضها للبيع حتى يكتمل الطلب الحالي."
                            } else {
                                "Lands pending transfer cannot be listed again until the active request completes."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (isArabic) "1. اختر الأرض" else "1. Select Land",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        sellableLands.forEach { land ->
                            val isSel = selectedLand?.docId == land.docId
                            Surface(
                                onClick = { selectedLand = land },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSel) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                                border = BorderStroke(
                                    if (isSel) 1.5.dp else 1.dp,
                                    if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                ),
                                modifier = Modifier.fillMaxWidth().testTag("sell_land_option_${land.landNumber}"),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(land.displayTitle, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.bodyMedium)
                                        Text(
                                            "${s.landNumberLabel}: ${land.landNumber} • ${land.location}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Text(
                                        "${formatNumberWestern(land.price)} ${s.virtualEgp}",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Text(
                            text = if (isArabic) "2. التحقق من هوية المشتري" else "2. Verify Buyer ID",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = buyerIdInput,
                                onValueChange = { raw ->
                                    buyerIdInput = raw.toWesternDigits().filter { ch -> ch.isDigit() }.take(4)
                                    verifiedBuyer = null
                                },
                                label = { Text(s.buyerFourDigitIdLabel) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).testTag("sell_land_buyer_id_input"),
                            )
                            Button(
                                enabled = !lookupLoading && buyerIdInput.length == 4,
                                onClick = {
                                    scope.launch {
                                        lookupLoading = true
                                        onLookupBuyerById(buyerIdInput)
                                            .onSuccess { entry ->
                                                when {
                                                    entry == null -> onError(s.userNotFoundById)
                                                    entry.userId == currentProfile.effectiveUid -> onError(
                                                        if (isArabic) "لا يمكنك بيع الأرض لنفسك" else "Cannot sell land to yourself"
                                                    )
                                                    !entry.active -> onError(s.idExpiredOrSuspended)
                                                    else -> verifiedBuyer = entry
                                                }
                                            }
                                            .onFailure { err -> onError(err.message ?: "Error") }
                                        lookupLoading = false
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.height(54.dp).testTag("sell_land_verify_buyer_button"),
                            ) {
                                if (lookupLoading) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(s.verifyBuyerButton)
                                }
                            }
                        }

                        verifiedBuyer?.let { buyer ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = IncomeGreen.copy(alpha = 0.1f),
                                border = BorderStroke(1.dp, IncomeGreen.copy(alpha = 0.4f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = IncomeGreen)
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(buyer.displayName, fontWeight = FontWeight.Bold)
                                        Text(
                                            "@${buyer.username} • ID ${buyer.idNumber}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Text(
                            text = if (isRentMode) {
                                if (isArabic) "3. شروط الإيجار وحساب الاستلام" else "3. Rental Terms & Payout"
                            } else {
                                if (isArabic) "3. سعر البيع وحساب الاستلام" else "3. Sale Price & Payout"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        if (isRentMode) {
                            Text(
                                text = if (isArabic) "نظام الحساب" else "Billing Unit",
                                style = MaterialTheme.typography.labelMedium,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                RentalUnit.entries.forEach { unit ->
                                    FilterChip(
                                        selected = rentalUnit == unit,
                                        onClick = { rentalUnit = unit },
                                        label = { Text(unit.label(isArabic)) },
                                        modifier = Modifier.weight(1f).testTag("rent_unit_${unit.name.lowercase()}"),
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedTextField(
                                    value = rentalRateInput,
                                    onValueChange = { rentalRateInput = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(8) },
                                    label = {
                                        Text(
                                            if (isArabic) "السعر / ${rentalUnit.unitShort(true)}"
                                            else "Rate / ${rentalUnit.unitShort(false)}"
                                        )
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("rent_rate_input"),
                                )
                                OutlinedTextField(
                                    value = rentalDurationInput,
                                    onValueChange = { rentalDurationInput = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(4) },
                                    label = {
                                        Text(
                                            if (isArabic) "عدد ${rentalUnit.label(true)}"
                                            else rentalUnit.label(false)
                                        )
                                    },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.weight(1f).testTag("rent_duration_input"),
                                )
                            }
                            if (computedRentTotal > 0L) {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = if (isArabic) "إجمالي الإيجار" else "Total Rent",
                                            style = MaterialTheme.typography.labelLarge,
                                        )
                                        Text(
                                            text = "${formatNumberWestern(computedRentTotal)} ${s.virtualEgp}",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = priceInput,
                                onValueChange = { priceInput = it.toWesternDigits().filter { ch -> ch.isDigit() }.take(9) },
                                label = { Text(s.salePriceLabel) },
                                suffix = { Text(s.virtualEgp) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth().testTag("sell_land_price_input"),
                            )
                        }

                        Text(s.payoutMethodLabel, style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = payoutCard == null,
                                onClick = { payoutCard = null },
                                label = { Text(s.mainWalletLabel) },
                            )
                            activeCards.forEach { card ->
                                FilterChip(
                                    selected = payoutCard?.docId == card.docId,
                                    onClick = { payoutCard = card },
                                    label = { Text("${card.displayCardName(isArabic)} •••• ${card.lastFour}") },
                                )
                            }
                        }

                        val readyAmount = if (isRentMode) computedRentTotal else (priceInput.toLongOrNull() ?: 0L)
                        val landAlreadyRented = isRentMode && selectedLand?.isCurrentlyRented() == true
                        Button(
                            enabled = !submitting && selectedLand != null && verifiedBuyer != null && readyAmount > 0L && !landAlreadyRented,
                            onClick = { showReview = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(52.dp).testTag("sell_land_send_request_button"),
                        ) {
                            if (submitting) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.SwapHoriz, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isRentMode) {
                                        if (isArabic) "إرسال عرض الإيجار" else "Send Rental Offer"
                                    } else {
                                        s.sendSaleRequestButton
                                    },
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        if (landAlreadyRented) {
                            Text(
                                text = if (isArabic) "هذه الأرض مؤجّرة حالياً ولا يمكن تأجيرها مرة أخرى قبل انتهاء المدة."
                                else "This land is currently rented until the active lease expires.",
                                style = MaterialTheme.typography.bodySmall,
                                color = ExpenseRed,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showReview && selectedLand != null && verifiedBuyer != null) {
        val land = selectedLand!!
        val buyer = verifiedBuyer!!
        val totalPrice = if (isRentMode) computedRentTotal else (priceInput.toLongOrNull() ?: 0L)
        val payoutLabel = payoutCard?.let { "${it.displayCardName(isArabic)} •••• ${it.lastFour}" } ?: s.mainWalletLabel
        AlertDialog(
            onDismissRequest = { showReview = false },
            title = { Text(s.confirmSensitiveAction, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SummaryRow(s.landNumberLabel, land.landNumber)
                    if (land.parcelName.isNotBlank()) SummaryRow(s.parcelNameLabel, land.parcelName)
                    SummaryRow(
                        if (isRentMode) (if (isArabic) "المستأجر" else "Tenant") else (if (isArabic) "المشتري" else "Buyer"),
                        "${buyer.displayName} (ID ${buyer.idNumber})",
                    )
                    if (isRentMode) {
                        SummaryRow(
                            if (isArabic) "المدة والسعر" else "Terms",
                            "${rentalDurationInput} ${rentalUnit.unitShort(isArabic)} × ${formatNumberWestern(rentalRateInput.toLongOrNull() ?: 0L)}",
                        )
                    }
                    SummaryRow(
                        if (isRentMode) (if (isArabic) "إجمالي الإيجار" else "Total Rent") else s.salePriceLabel,
                        "${formatNumberWestern(totalPrice)} ${s.virtualEgp}",
                    )
                    SummaryRow(s.payoutMethodLabel, payoutLabel)
                }
            },
            confirmButton = {
                Button(onClick = {
                    showReview = false
                    scope.launch {
                        submitting = true
                        val res = if (isRentMode) {
                            onCreateRentalRequest(
                                land,
                                currentProfile,
                                digitalId?.idNumber.orEmpty(),
                                payoutCard,
                                buyer,
                                rentalUnit,
                                rentalRateInput.toLongOrNull() ?: 0L,
                                rentalDurationInput.toLongOrNull() ?: 1L,
                            )
                        } else {
                            onCreateSaleRequest(
                                land,
                                currentProfile,
                                digitalId?.idNumber.orEmpty(),
                                payoutCard,
                                buyer,
                                totalPrice,
                            )
                        }
                        res.onSuccess {
                            buyerIdInput = ""
                            verifiedBuyer = null
                            priceInput = ""
                            rentalRateInput = ""
                            rentalDurationInput = "1"
                            onSuccess(isRentMode)
                        }.onFailure { err ->
                            onError(err.message ?: "Error")
                        }
                        submitting = false
                    }
                }) { Text(s.confirm, fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showReview = false }) { Text(s.cancel) }
            },
        )
    }
}

@Composable
private fun IncomingLandRequestsTab(
    isArabic: Boolean,
    currentProfile: UserProfile,
    pendingRequests: List<LandTransferRequest>,
    activeCards: List<VirtualCard>,
    busyRequestId: String?,
    onConfirmClick: (LandTransferRequest, VirtualCard?) -> Unit,
    onRejectClick: (LandTransferRequest) -> Unit,
) {
    val s = LocalAppStrings.current
    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (pendingRequests.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = s.noIncomingRequests,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            items(pendingRequests, key = { it.requestId }) { req ->
                var selectedCard by remember(req.requestId, activeCards) { mutableStateOf<VirtualCard?>(null) }
                val isBusy = busyRequestId == req.requestId
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth().testTag("incoming_land_req_${req.requestId}"),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            UserAvatarBadge(
                                displayName = req.sellerName,
                                avatarPreset = 0,
                                avatarBase64 = req.sellerAvatarBase64,
                                size = 48.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(req.sellerName, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "@${req.sellerUsername}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primaryContainer,
                                shape = RoundedCornerShape(50),
                            ) {
                                Text(
                                    req.parsedStatus.label(isArabic),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        SummaryRow(s.landNumberLabel, req.landNumber)
                        if (req.parcelName.isNotBlank()) SummaryRow(s.parcelNameLabel, req.parcelName)
                        SummaryRow(s.locationLabel, req.location)
                        if (req.isRental) {
                            SummaryRow(
                                if (isArabic) "نوع الطلب" else "Type",
                                if (isArabic) "طلب إيجار" else "Rental Offer",
                            )
                            SummaryRow(
                                if (isArabic) "المدة والسعر" else "Terms",
                                "${req.rentalDuration} ${req.parsedRentalUnit.unitShort(isArabic)} × ${formatNumberWestern(req.rentalRate)} ${s.virtualEgp}",
                            )
                        }
                        SummaryRow(
                            if (req.isRental) (if (isArabic) "إجمالي الإيجار" else "Total Rent") else s.salePriceLabel,
                            "${formatNumberWestern(req.salePrice)} ${s.virtualEgp}",
                        )
                        SummaryRow(
                            if (isArabic) "تاريخ الطلب" else "Date",
                            formatTimestampWestern(req.createdAt),
                        )

                        Text(s.selectFundingSource, style = MaterialTheme.typography.labelLarge)
                        Row(
                            modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            FilterChip(
                                selected = selectedCard == null,
                                onClick = { selectedCard = null },
                                label = { Text("${s.mainWalletLabel} (${formatNumberWestern(currentProfile.balance)})") },
                            )
                            activeCards.forEach { card ->
                                FilterChip(
                                    selected = selectedCard?.docId == card.docId,
                                    onClick = { selectedCard = card },
                                    label = { Text("•••• ${card.lastFour} (${formatNumberWestern(card.balance)})") },
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                enabled = !isBusy,
                                onClick = { onRejectClick(req) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseRed),
                                border = BorderStroke(1.dp, ExpenseRed.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f).height(48.dp).testTag("reject_land_req_${req.requestId}"),
                            ) {
                                Text(s.rejectRequestButton, fontWeight = FontWeight.Bold)
                            }
                            Button(
                                enabled = !isBusy,
                                onClick = { onConfirmClick(req, selectedCard) },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1.3f).height(48.dp).testTag("accept_land_req_${req.requestId}"),
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Text(
                                        if (req.isRental) (if (isArabic) "قبول ودفع الإيجار" else "Pay & Rent")
                                        else s.confirmPurchaseButton,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TransferHistoryTab(
    isArabic: Boolean,
    currentUserId: String,
    outgoingRequests: List<LandTransferRequest>,
    incomingRequests: List<LandTransferRequest>,
    busyRequestId: String?,
    onCancelOutgoing: (LandTransferRequest) -> Unit,
) {
    val s = LocalAppStrings.current
    val combined = remember(outgoingRequests, incomingRequests) {
        (outgoingRequests + incomingRequests)
            .distinctBy { it.requestId }
            .sortedByDescending { it.createdAt?.seconds ?: 0L }
    }

    LazyColumn(
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (combined.isEmpty()) {
            item {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                ) {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(36.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = s.noTransferHistory,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            items(combined, key = { it.requestId }) { req ->
                val isSeller = req.sellerId == currentUserId
                val statusColor = when (req.parsedStatus) {
                    LandTransferStatus.COMPLETED, LandTransferStatus.APPROVED -> IncomeGreen
                    LandTransferStatus.REJECTED, LandTransferStatus.CANCELLED -> ExpenseRed
                    LandTransferStatus.PENDING_APPROVAL -> MaterialTheme.colorScheme.primary
                }
                Card(
                    shape = RoundedCornerShape(14.dp),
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
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${when {
                                        req.isRental && isSeller -> if (isArabic) "عرض إيجار" else "Rent Out"
                                        req.isRental -> if (isArabic) "استئجار" else "Rent In"
                                        isSeller -> if (isArabic) "بيع" else "Sale"
                                        else -> if (isArabic) "شراء" else "Purchase"
                                    }} • ${req.parcelName.ifBlank { req.landNumber }}",
                                    fontWeight = FontWeight.Bold,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Text(
                                    text = "${s.landNumberLabel}: ${req.landNumber}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Surface(
                                color = statusColor.copy(alpha = 0.12f),
                                shape = RoundedCornerShape(50),
                            ) {
                                Text(
                                    req.parsedStatus.label(isArabic),
                                    color = statusColor,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                )
                            }
                        }
                        SummaryRow(
                            if (isSeller) (if (isArabic) "المشتري" else "Buyer") else (if (isArabic) "البائع" else "Seller"),
                            if (isSeller) req.buyerName else req.sellerName,
                        )
                        SummaryRow(s.salePriceLabel, "${formatNumberWestern(req.salePrice)} ${s.virtualEgp}")
                        Text(
                            formatTimestampWestern(req.updatedAt ?: req.createdAt),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (isSeller && req.parsedStatus == LandTransferStatus.PENDING_APPROVAL) {
                            OutlinedButton(
                                enabled = busyRequestId != req.requestId,
                                onClick = { onCancelOutgoing(req) },
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = ExpenseRed),
                                border = BorderStroke(1.dp, ExpenseRed.copy(alpha = 0.5f)),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("cancel_land_req_${req.requestId}"),
                            ) {
                                Text(s.cancelRequestButton, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    }
}
