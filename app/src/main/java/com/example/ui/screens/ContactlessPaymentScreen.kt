package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Contactless
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.formatTimestampWestern
import com.example.data.media.ImageEncodingHelper
import com.example.data.model.ContactlessSession
import com.example.data.model.ContactlessStatus
import com.example.data.model.DigitalId
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.data.security.BiometricAuthHelper
import com.example.data.security.BiometricCapability
import com.example.proximity.BleProximityManager
import com.example.proximity.NfcContactlessHelper
import com.example.ui.components.NumericPinDialog
import com.example.ui.components.UserAvatarBadge
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

enum class ContactlessMode {
    PAY,
    RECEIVE,
}

private enum class ContactlessStage {
    ENTER_AMOUNT,
    SEARCHING,
    MATCHED,
    COMPLETED,
}

private val PureBlack = Color(0xFF0A0C0F)
private val TerminalSurface = Color(0xFF14181F)
private val TerminalAccent = Color(0xFF157360)
private val TerminalPulse = Color(0xFF228E78)

@Composable
fun ContactlessPaymentScreen(
    mode: ContactlessMode,
    profile: UserProfile,
    selectedCard: VirtualCard,
    digitalId: DigitalId?,
    biometricEnabled: Boolean,
    requireReauthForSensitiveOps: Boolean,
    hasMasterPassword: Boolean,
    maxContactlessAmount: Long,
    onCreateWaitingSession: suspend (VirtualCard, Long, String) -> Result<ContactlessSession>,
    onObserveSession: (String) -> Flow<ContactlessSession?>,
    onJoinSession: suspend (String, VirtualCard, String?, String) -> Result<ContactlessSession>,
    onApproveAsReceiver: suspend (String) -> Result<Unit>,
    onExecutePayment: suspend (ContactlessSession) -> Result<String>,
    onCancelSession: suspend (String) -> Unit,
    onFetchIdPhoto: suspend (String) -> String?,
    onSetMasterPassword: suspend (String) -> Result<Unit>,
    onVerifyMasterPassword: suspend (String) -> Result<Boolean>,
    onClose: () -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val scope = rememberCoroutineScope()

    val bleManager = remember(context) { BleProximityManager(context) }
    val nfcHelper = remember(context) { NfcContactlessHelper(context) }
    val nfcCap = remember { nfcHelper.checkCapability() }
    val bleCap = remember { bleManager.checkCompatibility() }
    val biometricCap = remember(context) { BiometricAuthHelper.checkCapability(context) }
    val biometricKind = remember(context) { BiometricAuthHelper.detectHardwareKind(context) }

    var stage by remember {
        mutableStateOf(
            if (mode == ContactlessMode.RECEIVE) ContactlessStage.ENTER_AMOUNT else ContactlessStage.SEARCHING
        )
    }
    var amountInput by remember { mutableStateOf("") }
    var manualTokenInput by remember { mutableStateOf("") }
    var activeSession by remember { mutableStateOf<ContactlessSession?>(null) }
    var activeSessionId by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var showPasswordDialog by remember { mutableStateOf(false) }
    var completedRefNumber by remember { mutableStateOf("") }
    var senderIdPhotoCache by remember { mutableStateOf<String?>(null) }

    val requiredBlePerms = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE,
                Manifest.permission.BLUETOOTH_CONNECT,
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }
    var hasBlePerm by remember {
        mutableStateOf(
            requiredBlePerms.all {
                ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
            }
        )
    }
    val blePermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        hasBlePerm = result.values.all { it }
    }

    LaunchedEffect(Unit) {
        if (!hasBlePerm && bleCap.hasBleHardware) {
            blePermLauncher.launch(requiredBlePerms)
        }
    }

    // Pre-fetch sender's own Digital ID photo silently so it attaches to the handshake receipt
    LaunchedEffect(mode, digitalId?.idNumber) {
        if (mode == ContactlessMode.PAY && digitalId != null) {
            senderIdPhotoCache = onFetchIdPhoto(digitalId.idNumber)
        }
    }

    fun cleanupHardwareAndClose() {
        val sid = activeSessionId
        nfcHelper.publishReceiverToken(null)
        if (activity != null) nfcHelper.stopReaderMode(activity)
        bleManager.release()
        if (sid != null && stage != ContactlessStage.COMPLETED) {
            scope.launch { onCancelSession(sid) }
        }
        onClose()
    }

    BackHandler { cleanupHardwareAndClose() }

    // Observe active Firestore handshake session in real time
    LaunchedEffect(activeSessionId) {
        val sid = activeSessionId ?: return@LaunchedEffect
        onObserveSession(sid).collectLatest { updated ->
            if (updated == null) return@collectLatest
            activeSession = updated
            when (updated.parsedStatus) {
                ContactlessStatus.MATCHED,
                ContactlessStatus.RECEIVER_APPROVED,
                ContactlessStatus.SENDER_APPROVED,
                -> {
                    if (stage != ContactlessStage.COMPLETED) {
                        stage = ContactlessStage.MATCHED
                    }
                }
                ContactlessStatus.COMPLETED -> {
                    if (stage != ContactlessStage.COMPLETED) {
                        completedRefNumber = updated.referenceNumber
                        stage = ContactlessStage.COMPLETED
                        triggerSuccessHaptic(context)
                        nfcHelper.publishReceiverToken(null)
                        if (activity != null) nfcHelper.stopReaderMode(activity)
                        bleManager.release()
                    }
                }
                ContactlessStatus.CANCELLED,
                ContactlessStatus.EXPIRED,
                -> {
                    if (stage != ContactlessStage.COMPLETED) {
                        errorMessage = if (isArabic) "تم إلغاء الجلسة أو انتهت صلاحيتها" else "Session was cancelled or expired"
                    }
                }
                else -> Unit
            }
        }
    }

    // Real NFC + BLE lifecycle tied to SEARCHING stage
    DisposableEffect(stage, mode, activeSession?.token, hasBlePerm) {
        var joinedToken = ""
        if (stage == ContactlessStage.SEARCHING) {
            if (mode == ContactlessMode.RECEIVE) {
                val token = activeSession?.token
                if (!token.isNullOrBlank()) {
                    nfcHelper.publishReceiverToken(token)
                    if (hasBlePerm && bleCap.supportsAdvertising) {
                        bleManager.startContactlessAdvertising(token) { _, _ -> }
                    }
                }
            } else {
                val onFound: (String, String) -> Unit = { detectedToken, channel ->
                    if (joinedToken.isBlank() && !busy) {
                        joinedToken = detectedToken
                        scope.launch {
                            busy = true
                            errorMessage = null
                            onJoinSession(detectedToken, selectedCard, senderIdPhotoCache, channel)
                                .onSuccess { sess ->
                                    activeSession = sess
                                    activeSessionId = sess.sessionId
                                    stage = ContactlessStage.MATCHED
                                }
                                .onFailure { err ->
                                    joinedToken = ""
                                    errorMessage = err.message
                                }
                            busy = false
                        }
                    }
                }
                if (activity != null && nfcCap.hasNfcHardware && nfcCap.isNfcEnabled) {
                    nfcHelper.startReaderMode(activity) { token ->
                        onFound(token, "NFC")
                    }
                }
                if (hasBlePerm && bleCap.supportsScanning) {
                    bleManager.startContactlessScanning(
                        onTokenFound = { token, _ -> onFound(token, "BLE") },
                        onStatus = { _, _ -> },
                    )
                }
            }
        }

        onDispose {
            if (mode == ContactlessMode.RECEIVE) {
                nfcHelper.publishReceiverToken(null)
            }
            if (activity != null) nfcHelper.stopReaderMode(activity)
            bleManager.release()
        }
    }

    fun executeSenderPaymentNow() {
        val sess = activeSession ?: return
        scope.launch {
            busy = true
            errorMessage = null
            onExecutePayment(sess)
                .onSuccess { refNum ->
                    completedRefNumber = refNum
                    stage = ContactlessStage.COMPLETED
                    triggerSuccessHaptic(context)
                }
                .onFailure { err ->
                    errorMessage = if (err.message == "INSUFFICIENT_BALANCE") s.insufficientBalance else err.message
                }
            busy = false
        }
    }

    fun requestSenderAuthAndPay() {
        if (!requireReauthForSensitiveOps) {
            executeSenderPaymentNow()
            return
        }
        if (biometricEnabled && biometricCap == BiometricCapability.AVAILABLE && activity != null) {
            BiometricAuthHelper.authenticate(
                activity = activity,
                title = s.biometricPromptTitle,
                subtitle = s.confirmAndPay,
                negativeButtonText = s.useBankPassword,
                isArabic = isArabic,
                requireConfirmation = true,
                onSuccess = { executeSenderPaymentNow() },
                onFallbackToPassword = { showPasswordDialog = true },
                onError = { msg ->
                    if (!msg.isNullOrBlank()) errorMessage = msg
                    showPasswordDialog = true
                },
            )
        } else {
            showPasswordDialog = true
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PureBlack)
            .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
        // Minimal top close bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .align(Alignment.TopCenter),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = { cleanupHardwareAndClose() },
                modifier = Modifier.testTag("contactless_close_button"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = s.close,
                    tint = Color.White,
                )
            }
            Surface(
                color = TerminalSurface,
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Contactless,
                        contentDescription = null,
                        tint = TerminalAccent,
                        modifier = Modifier.size(16.dp),
                    )
                    Text(
                        text = if (mode == ContactlessMode.PAY) s.payButton else s.receive,
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                    )
                }
            }
            Spacer(Modifier.size(48.dp))
        }

        // Main Animated Stage Body
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                (fadeIn(tween(350)) + scaleIn(spring(dampingRatio = 0.8f), initialScale = 0.92f))
                    .togetherWith(fadeOut(tween(220)))
            },
            label = "contactless_stage",
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 64.dp, bottom = 16.dp, start = 20.dp, end = 20.dp),
        ) { currentStage ->
            when (currentStage) {
                ContactlessStage.ENTER_AMOUNT -> {
                    ReceiveAmountStage(
                        selectedCard = selectedCard,
                        isArabic = isArabic,
                        amountInput = amountInput,
                        maxAmount = maxContactlessAmount,
                        busy = busy,
                        errorMessage = errorMessage,
                        onAmountChange = {
                            amountInput = it.filter { ch -> ch.isDigit() }
                            errorMessage = null
                        },
                        onStartWaiting = {
                            val amount = amountInput.toLongOrNull() ?: 0L
                            if (amount <= 0L) {
                                errorMessage = if (isArabic) "أدخل مبلغاً صحيحاً أكبر من 0" else "Enter a valid amount > 0"
                                return@ReceiveAmountStage
                            }
                            if (amount > maxContactlessAmount) {
                                errorMessage = if (isArabic) {
                                    "الحد الأقصى للعملية ${formatNumberWestern(maxContactlessAmount)} ${s.virtualEgp}"
                                } else {
                                    "Max contactless limit is ${formatNumberWestern(maxContactlessAmount)} ${s.virtualEgp}"
                                }
                                return@ReceiveAmountStage
                            }
                            scope.launch {
                                busy = true
                                errorMessage = null
                                val channel = if (nfcCap.isNfcEnabled) "NFC" else "BLE"
                                onCreateWaitingSession(selectedCard, amount, channel)
                                    .onSuccess { sess ->
                                        activeSession = sess
                                        activeSessionId = sess.sessionId
                                        stage = ContactlessStage.SEARCHING
                                    }
                                    .onFailure { err ->
                                        errorMessage = err.message
                                    }
                                busy = false
                            }
                        },
                    )
                }

                ContactlessStage.SEARCHING -> {
                    SearchingPulseStage(
                        mode = mode,
                        selectedCard = selectedCard,
                        isArabic = isArabic,
                        hasNfc = nfcCap.hasNfcHardware && nfcCap.isNfcEnabled,
                        sessionToken = activeSession?.token.orEmpty(),
                        requestedAmount = activeSession?.amount ?: 0L,
                        manualTokenInput = manualTokenInput,
                        busy = busy,
                        errorMessage = errorMessage,
                        onManualTokenChange = {
                            manualTokenInput = it.uppercase().filter { ch -> ch.isLetterOrDigit() }.take(6)
                            errorMessage = null
                        },
                        onConnectManualToken = {
                            if (manualTokenInput.length != 6) {
                                errorMessage = s.enterSixCharToken
                                return@SearchingPulseStage
                            }
                            scope.launch {
                                busy = true
                                errorMessage = null
                                onJoinSession(manualTokenInput, selectedCard, senderIdPhotoCache, "CONTACTLESS")
                                    .onSuccess { sess ->
                                        activeSession = sess
                                        activeSessionId = sess.sessionId
                                        stage = ContactlessStage.MATCHED
                                    }
                                    .onFailure { err -> errorMessage = err.message }
                                busy = false
                            }
                        },
                        onCancel = { cleanupHardwareAndClose() },
                    )
                }

                ContactlessStage.MATCHED -> {
                    MatchedApprovalStage(
                        mode = mode,
                        session = activeSession,
                        isArabic = isArabic,
                        busy = busy,
                        errorMessage = errorMessage,
                        useBiometricIcon = biometricEnabled && biometricCap == BiometricCapability.AVAILABLE,
                        onReceiverApprove = {
                            val sid = activeSessionId ?: return@MatchedApprovalStage
                            scope.launch {
                                busy = true
                                errorMessage = null
                                onApproveAsReceiver(sid).onFailure { errorMessage = it.message }
                                busy = false
                            }
                        },
                        onSenderConfirmPay = { requestSenderAuthAndPay() },
                        onCancel = { cleanupHardwareAndClose() },
                    )
                }

                ContactlessStage.COMPLETED -> {
                    CompletedReceiptStage(
                        mode = mode,
                        session = activeSession,
                        referenceNumber = completedRefNumber.ifBlank { activeSession?.referenceNumber.orEmpty() },
                        isArabic = isArabic,
                        onDone = { cleanupHardwareAndClose() },
                    )
                }
            }
        }
    }

    if (showPasswordDialog) {
        NumericPinDialog(
            isSetupMode = !hasMasterPassword,
            title = if (!hasMasterPassword) s.setMasterPayPassword else s.verifyMasterPayPassword,
            subtitle = s.confirmAndPay,
            showBiometricButton = biometricEnabled && biometricCap == BiometricCapability.AVAILABLE && hasMasterPassword,
            biometricKind = biometricKind,
            onBiometricClick = {
                showPasswordDialog = false
                requestSenderAuthAndPay()
            },
            onDismiss = { showPasswordDialog = false },
            onSetPin = onSetMasterPassword,
            onVerifyPin = onVerifyMasterPassword,
            onSuccess = {
                showPasswordDialog = false
                executeSenderPaymentNow()
            },
        )
    }
}

@Composable
private fun ReceiveAmountStage(
    selectedCard: VirtualCard,
    isArabic: Boolean,
    amountInput: String,
    maxAmount: Long,
    busy: Boolean,
    errorMessage: String?,
    onAmountChange: (String) -> Unit,
    onStartWaiting: () -> Unit,
) {
    val s = LocalAppStrings.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Surface(
            color = TerminalSurface,
            shape = CircleShape,
            modifier = Modifier.size(72.dp),
            border = BorderStroke(1.dp, TerminalAccent.copy(alpha = 0.4f)),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.CreditCard,
                    contentDescription = null,
                    tint = TerminalAccent,
                    modifier = Modifier.size(34.dp),
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            text = s.enterAmountToReceive,
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${selectedCard.displayCardName(isArabic)} •••• ${selectedCard.lastFour}",
            color = Color.White.copy(alpha = 0.7f),
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = amountInput,
            onValueChange = onAmountChange,
            singleLine = true,
            label = { Text(s.amountLabel, color = Color.White.copy(alpha = 0.7f)) },
            suffix = { Text(s.virtualEgp, color = TerminalAccent, fontWeight = FontWeight.Bold) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = TerminalAccent,
                unfocusedBorderColor = Color.White.copy(alpha = 0.3f),
                cursorColor = TerminalAccent,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("contactless_receive_amount_input"),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = if (isArabic) "الحد الأقصى: ${formatNumberWestern(maxAmount)} ${s.virtualEgp}"
            else "Limit: ${formatNumberWestern(maxAmount)} ${s.virtualEgp}",
            color = Color.White.copy(alpha = 0.5f),
            style = MaterialTheme.typography.labelSmall,
        )
        if (!errorMessage.isNullOrBlank()) {
            Spacer(Modifier.height(12.dp))
            Text(errorMessage, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(28.dp))
        Button(
            onClick = onStartWaiting,
            enabled = !busy && amountInput.isNotBlank(),
            colors = ButtonDefaults.buttonColors(containerColor = TerminalAccent, contentColor = PureBlack),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .testTag("contactless_start_receive_button"),
        ) {
            if (busy) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), color = PureBlack, strokeWidth = 2.dp)
            } else {
                Text(s.receive, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun SearchingPulseStage(
    mode: ContactlessMode,
    selectedCard: VirtualCard,
    isArabic: Boolean,
    hasNfc: Boolean,
    sessionToken: String,
    requestedAmount: Long,
    manualTokenInput: String,
    busy: Boolean,
    errorMessage: String?,
    onManualTokenChange: (String) -> Unit,
    onConnectManualToken: () -> Unit,
    onCancel: () -> Unit,
) {
    val s = LocalAppStrings.current
    val infiniteTransition = rememberInfiniteTransition(label = "wireless_pulse")
    val wave1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, easing = LinearEasing), RepeatMode.Restart),
        label = "wave1",
    )
    val wave2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, delayMillis = 730, easing = LinearEasing), RepeatMode.Restart),
        label = "wave2",
    )
    val wave3 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2200, delayMillis = 1460, easing = LinearEasing), RepeatMode.Restart),
        label = "wave3",
    )
    val iconScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(1100, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "icon_scale",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${selectedCard.displayCardName(isArabic)} •••• ${selectedCard.lastFour}",
                color = Color.White.copy(alpha = 0.72f),
                style = MaterialTheme.typography.bodyMedium,
            )
            if (requestedAmount > 0L) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${formatNumberWestern(requestedAmount)} ${s.virtualEgp}",
                    color = TerminalAccent,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
        }

        // Centered calm institutional payment status badge (no excessive radar pulse)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier.size(148.dp),
                contentAlignment = Alignment.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = TerminalSurface,
                    border = BorderStroke(1.5.dp, TerminalAccent.copy(alpha = 0.65f)),
                    modifier = Modifier.size(118.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(92.dp),
                            color = TerminalAccent,
                            trackColor = Color.White.copy(alpha = 0.08f),
                            strokeWidth = 2.dp,
                        )
                        Icon(
                            imageVector = if (hasNfc) Icons.Rounded.Contactless else Icons.Rounded.Wifi,
                            contentDescription = if (isArabic) "بانتظار تأكيد الدفع" else "Awaiting payment session",
                            tint = Color.White,
                            modifier = Modifier.size(38.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Text(
                text = if (mode == ContactlessMode.RECEIVE) {
                    if (isArabic) "جلسة استلام جاهزة" else "Receive Session Ready"
                } else {
                    if (isArabic) "إتمام الدفع برمز الجلسة" else "Pay via Session Code"
                },
                color = Color.White,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (mode == ContactlessMode.RECEIVE) {
                    if (isArabic) "شارك رمز الجلسة المكون من 6 خانات مع الدافع لتأكيد العملية." else "Share the 6-character session code with the payer to confirm."
                } else {
                    if (isArabic) "أدخل رمز الجلسة المكون من 6 خانات الظاهر لدى المستلم." else "Enter the 6-character session code displayed by the recipient."
                },
                color = Color.White.copy(alpha = 0.68f),
                style = MaterialTheme.typography.bodySmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 16.dp),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = s.virtualDisclaimer,
                color = Color.White.copy(alpha = 0.42f),
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }

        // Manual Session Token Backup + Cancel
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (mode == ContactlessMode.RECEIVE && sessionToken.isNotBlank()) {
                Surface(
                    color = TerminalSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = s.manualTokenFallbackHint,
                            color = Color.White.copy(alpha = 0.6f),
                            style = MaterialTheme.typography.labelSmall,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = sessionToken,
                            color = TerminalAccent,
                            fontSize = 28.sp,
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 5.sp,
                        )
                    }
                }
            } else if (mode == ContactlessMode.PAY) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = manualTokenInput,
                        onValueChange = onManualTokenChange,
                        singleLine = true,
                        placeholder = { Text(s.enterSixCharToken, color = Color.White.copy(alpha = 0.45f)) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = TerminalAccent,
                            unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("contactless_manual_token_input"),
                    )
                    Button(
                        onClick = onConnectManualToken,
                        enabled = !busy && manualTokenInput.length == 6,
                        colors = ButtonDefaults.buttonColors(containerColor = TerminalAccent, contentColor = PureBlack),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("contactless_manual_connect_button"),
                    ) {
                        Text(s.connectWithToken, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (!errorMessage.isNullOrBlank()) {
                Text(errorMessage, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
            }

            OutlinedButton(
                onClick = onCancel,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("contactless_cancel_button"),
            ) {
                Text(s.cancel)
            }
        }
    }
}

@Composable
private fun MatchedApprovalStage(
    mode: ContactlessMode,
    session: ContactlessSession?,
    isArabic: Boolean,
    busy: Boolean,
    errorMessage: String?,
    useBiometricIcon: Boolean,
    onReceiverApprove: () -> Unit,
    onSenderConfirmPay: () -> Unit,
    onCancel: () -> Unit,
) {
    val s = LocalAppStrings.current
    if (session == null) return

    val counterpartyName = if (mode == ContactlessMode.PAY) session.recipientName else session.senderName
    val counterpartyUser = if (mode == ContactlessMode.PAY) session.recipientUsername else session.senderUsername
    val counterpartyCard = if (mode == ContactlessMode.PAY) {
        "${session.recipientCardName} •••• ${session.recipientCardLastFour}"
    } else {
        "${session.senderCardName} •••• ${session.senderCardLastFour}"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            color = TerminalSurface,
            shape = RoundedCornerShape(26.dp),
            border = BorderStroke(1.5.dp, TerminalAccent.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(22.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Text(
                    text = s.deviceMatchedTitle,
                    color = TerminalAccent,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                )
                if (mode == ContactlessMode.RECEIVE) {
                    UserAvatarBadge(
                        displayName = session.senderName,
                        avatarPreset = 0,
                        avatarBase64 = session.senderAvatarBase64,
                        size = 64.dp,
                    )
                }
                Text(
                    text = counterpartyName,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "@$counterpartyUser",
                    color = Color.White.copy(alpha = 0.65f),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    text = counterpartyCard,
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyMedium,
                )
                HorizontalDivider(color = Color.White.copy(alpha = 0.14f))
                Text(
                    text = "${formatNumberWestern(session.amount)} ${s.virtualEgp}",
                    color = TerminalAccent,
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.ExtraBold,
                )

                if (!errorMessage.isNullOrBlank()) {
                    Text(errorMessage, color = Color(0xFFFCA5A5), style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
                }

                if (mode == ContactlessMode.RECEIVE) {
                    if (session.receiverApproved) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = TerminalAccent, strokeWidth = 2.dp)
                            Text(s.waitingCounterparty, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        Button(
                            onClick = onReceiverApprove,
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = TerminalAccent, contentColor = PureBlack),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("contactless_receiver_approve_button"),
                        ) {
                            if (busy) CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PureBlack, strokeWidth = 2.dp)
                            else Text(s.approveReceive, fontWeight = FontWeight.Bold)
                        }
                    }
                } else {
                    if (!session.receiverApproved) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), color = TerminalAccent, strokeWidth = 2.dp)
                            Text(s.waitingCounterparty, color = Color.White.copy(alpha = 0.8f), style = MaterialTheme.typography.bodyMedium)
                        }
                    } else {
                        Button(
                            onClick = onSenderConfirmPay,
                            enabled = !busy,
                            colors = ButtonDefaults.buttonColors(containerColor = TerminalAccent, contentColor = PureBlack),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                                .testTag("contactless_sender_pay_button"),
                        ) {
                            if (busy) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = PureBlack, strokeWidth = 2.dp)
                            } else {
                                Icon(
                                    imageVector = if (useBiometricIcon) Icons.Rounded.Fingerprint else Icons.Rounded.Lock,
                                    contentDescription = null,
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(s.confirmAndPay, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        OutlinedButton(
            onClick = onCancel,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.3f)),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
        ) {
            Text(s.cancel)
        }
    }
}

@Composable
private fun CompletedReceiptStage(
    mode: ContactlessMode,
    session: ContactlessSession?,
    referenceNumber: String,
    isArabic: Boolean,
    onDone: () -> Unit,
) {
    val s = LocalAppStrings.current
    val idBitmap = remember(session?.senderIdPhotoBase64) {
        if (!session?.senderIdPhotoBase64.isNullOrBlank()) {
            ImageEncodingHelper.decodeBase64ToBitmap(session?.senderIdPhotoBase64)
        } else null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Spacer(Modifier.height(12.dp))
        // Animated Emerald Checkmark Badge
        Surface(
            color = TerminalAccent,
            shape = CircleShape,
            shadowElevation = 14.dp,
            modifier = Modifier.size(88.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = s.paymentReceivedSuccess,
                    tint = PureBlack,
                    modifier = Modifier.size(50.dp),
                )
            }
        }

        Text(
            text = if (mode == ContactlessMode.RECEIVE) s.paymentReceivedSuccess else s.paymentSentSuccess,
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
        )

        if (session != null) {
            Text(
                text = "${formatNumberWestern(session.amount)} ${s.virtualEgp}",
                color = TerminalAccent,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold,
            )

            // Rich Digital Receipt Card
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = TerminalSurface),
                border = BorderStroke(1.dp, TerminalAccent.copy(alpha = 0.35f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("contactless_receipt_card"),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Sender Identity Section (Profile photo + Digital ID photo)
                    if (mode == ContactlessMode.RECEIVE) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                UserAvatarBadge(
                                    displayName = session.senderName,
                                    avatarPreset = 0,
                                    avatarBase64 = session.senderAvatarBase64,
                                    size = 64.dp,
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(s.senderProfileLabel, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                            }
                            if (idBitmap != null) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Image(
                                        bitmap = idBitmap.asImageBitmap(),
                                        contentDescription = s.senderIdPhotoLabel,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(width = 88.dp, height = 64.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .border(1.dp, TerminalAccent.copy(alpha = 0.5f), RoundedCornerShape(12.dp)),
                                    )
                                    Spacer(Modifier.height(4.dp))
                                    Text(s.senderIdPhotoLabel, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.labelSmall)
                                }
                            } else {
                                Surface(
                                    color = Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.size(width = 88.dp, height = 64.dp),
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(Icons.Rounded.Badge, contentDescription = null, tint = Color.White.copy(alpha = 0.5f))
                                    }
                                }
                            }
                        }
                        HorizontalDivider(color = Color.White.copy(alpha = 0.12f))
                    }

                    ReceiptLine(
                        label = if (mode == ContactlessMode.RECEIVE) (if (isArabic) "المرسل" else "Sender") else (if (isArabic) "المستلم" else "Recipient"),
                        value = if (mode == ContactlessMode.RECEIVE) session.senderName else session.recipientName,
                    )
                    ReceiptLine(
                        label = s.cardNameLabel,
                        value = if (mode == ContactlessMode.RECEIVE) {
                            "${session.senderCardName} •••• ${session.senderCardLastFour}"
                        } else {
                            "${session.senderCardName} •••• ${session.senderCardLastFour}"
                        },
                    )
                    ReceiptLine(
                        label = s.referenceNumberLabel,
                        value = referenceNumber.ifBlank { "—" },
                        highlight = true,
                    )
                    ReceiptLine(
                        label = if (isArabic) "التاريخ والوقت" else "Date & Time",
                        value = formatTimestampWestern(session.updatedAt ?: session.createdAt),
                    )
                    ReceiptLine(
                        label = if (isArabic) "القناة" else "Channel",
                        value = session.channel,
                    )
                }
            }
        }

        Button(
            onClick = onDone,
            colors = ButtonDefaults.buttonColors(containerColor = TerminalAccent, contentColor = PureBlack),
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .testTag("contactless_done_button"),
        ) {
            Text(s.doneButton, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun ReceiptLine(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = Color.White.copy(alpha = 0.6f), style = MaterialTheme.typography.bodySmall)
        Text(
            text = value,
            color = if (highlight) TerminalAccent else Color.White,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Bold,
        )
    }
}

private fun triggerSuccessHaptic(context: Context) {
    try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator?.vibrate(VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE))
        } else {
            @Suppress("DEPRECATION")
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v?.vibrate(VibrationEffect.createOneShot(180, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v?.vibrate(180)
            }
        }
    } catch (_: Exception) {
    }
}
