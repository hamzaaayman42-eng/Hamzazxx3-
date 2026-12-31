package com.example.ui.screens

import android.content.Context
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.model.DigitalId
import com.example.data.model.IdRenewalPlan
import com.example.data.model.IdSelfRenewalResult
import com.example.data.model.UiState
import com.example.data.model.VirtualCard
import com.example.data.model.formatVirtualEgp
import com.example.data.security.BiometricAuthHelper
import com.example.data.security.BiometricCapability
import com.example.ui.components.DigitalIdCardView
import com.example.ui.components.NumericPinDialog
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyDigitalIdScreen(
    digitalIdState: UiState<DigitalId?>,
    cardsState: UiState<List<VirtualCard>> = UiState.Success(emptyList()),
    renewalPlans: List<IdRenewalPlan> = emptyList(),
    hasMasterPassword: Boolean = false,
    biometricEnabled: Boolean = false,
    allowBiometricFromPolicy: Boolean = true,
    onSetMasterPassword: suspend (String) -> Result<Unit> = { Result.failure(UnsupportedOperationException()) },
    onVerifyMasterPassword: suspend (String) -> Result<Boolean> = { Result.success(false) },
    onSelfRenew: suspend (DigitalId, VirtualCard, IdRenewalPlan) -> Result<IdSelfRenewalResult> = { _, _, _ ->
        Result.failure(UnsupportedOperationException())
    },
    onFetchPhoto: suspend (String) -> String?,
    onBack: () -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val activity = remember(context) { context.findFragmentActivity() }
    val biometricCap = remember(context) { BiometricAuthHelper.checkCapability(context) }
    val biometricKind = remember(context) { BiometricAuthHelper.detectHardwareKind(context) }
    val canUseBiometrics = biometricEnabled && allowBiometricFromPolicy &&
        biometricCap == BiometricCapability.AVAILABLE && activity != null

    var photoBase64 by remember { mutableStateOf<String?>(null) }
    var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }

    // Self-renewal state
    var showRenewSheet by remember { mutableStateOf(false) }
    var pendingPlan by remember { mutableStateOf<IdRenewalPlan?>(null) }
    var pendingCard by remember { mutableStateOf<VirtualCard?>(null) }
    var showPinDialog by remember { mutableStateOf(false) }
    var isSubmittingRenewal by remember { mutableStateOf(false) }
    var renewalError by remember { mutableStateOf<String?>(null) }
    var renewalResult by remember { mutableStateOf<IdSelfRenewalResult?>(null) }

    BackHandler(onBack = onBack)

    // Tick every 15s so expiry status flips live without server round-trips
    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000L)
            nowMillis = System.currentTimeMillis()
        }
    }

    val loadedId = (digitalIdState as? UiState.Success)?.data
    val loadedCards = (cardsState as? UiState.Success)?.data.orEmpty()
    LaunchedEffect(loadedId?.idNumber, loadedId?.hasPhoto) {
        photoBase64 = if (loadedId != null && loadedId.hasPhoto) {
            onFetchPhoto(loadedId.idNumber)
        } else null
    }

    fun executeSelfRenewalNow() {
        val id = loadedId ?: return
        val plan = pendingPlan ?: return
        val card = pendingCard ?: return
        scope.launch {
            isSubmittingRenewal = true
            renewalError = null
            onSelfRenew(id, card, plan)
                .onSuccess { res ->
                    renewalResult = res
                    nowMillis = System.currentTimeMillis()
                }
                .onFailure { err ->
                    renewalError = when {
                        err.message?.contains("INSUFFICIENT_BALANCE") == true ->
                            if (isArabic) "رصيد الكارت غير كافٍ لإتمام التجديد." else "Insufficient card balance."
                        err.message?.contains("CARD_EXPIRED") == true ->
                            if (isArabic) "الكارت المختار منتهي الصلاحية." else "Selected card has expired."
                        err.message?.contains("CARD_NOT_ACTIVE") == true ->
                            if (isArabic) "يرجى اختيار كارت بنك نشط." else "Please select an active bank card."
                        err.message?.contains("PLAN_UNAVAILABLE") == true ->
                            if (isArabic) "الباقة لم تعد متاحة، حدّث الصفحة وحاول مرة أخرى." else "Plan is no longer available."
                        err.message?.contains("PERMISSION_DENIED") == true ->
                            if (isArabic) "تم رفض العملية — تأكد من اختيار باقة مفعّلة ورصيد كافٍ." else "Denied — verify plan price and card balance."
                        else -> err.message ?: if (isArabic) "تعذر إتمام التجديد" else "Renewal failed"
                    }
                }
            isSubmittingRenewal = false
        }
    }

    fun triggerAuthForRenewal(plan: IdRenewalPlan, card: VirtualCard) {
        pendingPlan = plan
        pendingCard = card
        renewalError = null
        if (canUseBiometrics && hasMasterPassword && activity != null) {
            BiometricAuthHelper.authenticate(
                activity = activity,
                title = s.biometricPromptTitle,
                subtitle = if (isArabic) {
                    "تجديد الهوية • ${formatVirtualEgp(plan.price, true)}"
                } else {
                    "Renew ID • ${formatVirtualEgp(plan.price, false)}"
                },
                negativeButtonText = s.useBankPassword,
                isArabic = isArabic,
                requireConfirmation = true,
                onSuccess = { executeSelfRenewalNow() },
                onFallbackToPassword = { showPinDialog = true },
                onError = { msg ->
                    if (!msg.isNullOrBlank()) renewalError = msg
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
                title = { Text(s.digitalIdTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("my_id_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (digitalIdState) {
                is UiState.Loading -> {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }

                is UiState.Error -> {
                    item {
                        Text(digitalIdState.message, color = MaterialTheme.colorScheme.error)
                    }
                }

                is UiState.Success -> {
                    val id = digitalIdState.data
                    if (id != null) {
                        val isSuspended = id.status == "SUSPENDED"
                        val isExpired = id.isExpiredAt(nowMillis)
                        if (isSuspended || isExpired) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.WarningAmber,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                        Text(
                                            text = if (isSuspended) {
                                                if (isArabic) {
                                                    "هويتك موقوفة حالياً. يمكنك دفع رسوم التجديد لإعادة تفعيلها فوراً."
                                                } else {
                                                    "Your ID is suspended. Pay a renewal plan fee to reactivate it immediately."
                                                }
                                            } else {
                                                if (isArabic) {
                                                    "انتهت صلاحية هويتك الرقمية. جدّدها الآن مباشرة من كارت البنك."
                                                } else {
                                                    "Your Digital ID has expired. Renew it directly using an active bank card."
                                                }
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onErrorContainer,
                                        )
                                    }
                                }
                            }
                        }

                        item {
                            DigitalIdCardView(
                                digitalId = id,
                                photoBase64 = photoBase64,
                                nowMillis = nowMillis,
                            )
                        }

                        item {
                            Button(
                                onClick = {
                                    renewalError = null
                                    renewalResult = null
                                    showRenewSheet = true
                                },
                                shape = RoundedCornerShape(16.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("my_id_renew_button"),
                            ) {
                                Icon(Icons.Rounded.Autorenew, contentDescription = null, modifier = Modifier.size(20.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = if (isSuspended) {
                                        if (isArabic) "إعادة تفعيل وتجديد الهوية" else "Reactivate & Renew ID"
                                    } else {
                                        if (isArabic) "تجديد الهوية الآن" else "Renew ID Now"
                                    },
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }

                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = s.idConfidentialNotice,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }
                        item {
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    text = if (isArabic) {
                                        "يمكنك تجديد هويتك في أي وقت من كارت البنك النشط. ${s.idPhotoAutoSyncedNote}"
                                    } else {
                                        "You can renew your ID anytime using an active bank card. ${s.idPhotoAutoSyncedNote}"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(14.dp),
                                )
                            }
                        }
                        if (id.renewalHistory.isNotEmpty()) {
                            item {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    tonalElevation = 1.dp,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = s.renewalHistoryTitle,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        id.renewalHistory.reversed().take(6).forEach { entry ->
                                            val label = entry["durationLabel"]?.toString()
                                                ?: entry["newExpiryLabel"]?.toString()
                                                ?: if (isArabic) "تجديد" else "Renewed"
                                            val dateLabel = entry["renewedAtLabel"]?.toString().orEmpty()
                                            val isSelf = entry["source"]?.toString() == "SELF_RENEWAL"
                                            val lastFour = entry["cardLastFour"]?.toString().orEmpty()
                                            val amountPaid = (entry["amount"] as? Number)?.toLong()
                                            val suffix = buildString {
                                                if (isSelf) {
                                                    append(if (isArabic) " • تجديد ذاتي" else " • Self")
                                                }
                                                if (amountPaid != null && amountPaid > 0L) {
                                                    append(" • ${formatVirtualEgp(amountPaid, isArabic)}")
                                                }
                                                if (lastFour.isNotBlank()) {
                                                    append(" • •••• $lastFour")
                                                }
                                                if (dateLabel.isNotBlank()) {
                                                    append(" ($dateLabel)")
                                                }
                                            }
                                            Text(
                                                text = "• $label$suffix",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp, horizontal = 16.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    Icons.Filled.Badge,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(s.noDigitalId, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                Text(
                                    s.noDigitalIdDesc,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showRenewSheet && loadedId != null) {
        SelfRenewDigitalIdSheet(
            digitalId = loadedId,
            plans = renewalPlans,
            cards = loadedCards,
            isArabic = isArabic,
            nowMillis = nowMillis,
            isSubmitting = isSubmittingRenewal,
            errorMessage = renewalError,
            completedResult = renewalResult,
            onDismiss = {
                showRenewSheet = false
                renewalResult = null
                renewalError = null
            },
            onRequestConfirm = ::triggerAuthForRenewal,
        )
    }

    if (showPinDialog) {
        NumericPinDialog(
            isSetupMode = !hasMasterPassword,
            title = if (hasMasterPassword) {
                if (isArabic) "تأكيد الدفع لتجديد الهوية" else "Confirm ID Renewal Payment"
            } else {
                if (isArabic) "إنشاء الرقم السري للبنك" else "Create Bank PIN"
            },
            subtitle = if (hasMasterPassword) {
                val p = pendingPlan
                if (p != null) {
                    if (isArabic) "أدخل الرقم السري لدفع ${formatVirtualEgp(p.price, true)}"
                    else "Enter PIN to pay ${formatVirtualEgp(p.price, false)}"
                } else null
            } else {
                if (isArabic) "قم بإنشاء رقم سري (4 إلى 8 أرقام) للمتابعة" else "Create a 4–8 digit Bank PIN to continue"
            },
            showBiometricButton = canUseBiometrics && hasMasterPassword,
            biometricKind = biometricKind,
            onBiometricClick = {
                showPinDialog = false
                val p = pendingPlan
                val c = pendingCard
                if (p != null && c != null) triggerAuthForRenewal(p, c)
            },
            onDismiss = { showPinDialog = false },
            onSetPin = onSetMasterPassword,
            onVerifyPin = onVerifyMasterPassword,
            onSuccess = {
                showPinDialog = false
                executeSelfRenewalNow()
            },
        )
    }
}

