package com.example.ui.screens

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Contactless
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.CreditCardOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SensorsOff
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material.icons.rounded.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.proximity.BleEngineError
import com.example.proximity.BleEngineStatus
import com.example.proximity.BleGattProximityManager
import com.example.proximity.BleIdentityPayload
import com.example.proximity.BleSyncState
import com.example.proximity.BleTransferReceipt
import com.example.proximity.BleTransferSourceType
import com.example.ui.components.ApplePayCheckmark
import com.example.ui.components.CardTapPulse
import com.example.ui.components.ContactlessRippleIndicator
import com.example.ui.components.GreenAmountKeypadScreen
import com.example.ui.components.ReadyToReceiveFullScreen
import com.example.ui.components.UserAvatarBadge
import com.example.ui.components.VirtualCardView
import com.example.ui.theme.Obsidian900
import kotlinx.coroutines.launch

enum class BleTransferMode {
    SEND,
    RECEIVE,
}

/**
 * Sleek, cards-only contactless Pay & Receive experience with Apple Pay–style animations.
 * Underlying transport runs silently with zero technical/Bluetooth jargon exposed to the user.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BleProximityTransferScreen(
    profile: UserProfile,
    cards: List<VirtualCard>,
    bleQueue: List<BleTransferReceipt>,
    isOnline: Boolean,
    initialMode: BleTransferMode = BleTransferMode.SEND,
    preselectedCard: VirtualCard? = null,
    isBankVaultFlow: Boolean = false,
    onSubmitTransfer: suspend (BleTransferReceipt) -> BleTransferReceipt,
    onSyncNow: () -> Unit,
    onBack: () -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val activeCards = remember(cards) {
        cards.filter { it.isUsable }
    }

    val requiredPermissions = remember {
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

    fun checkPermissionsGranted(): Boolean = requiredPermissions.all { perm ->
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }

    var permissionsGranted by remember { mutableStateOf(checkPermissionsGranted()) }
    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    var engineStatus by remember { mutableStateOf<BleEngineStatus>(BleEngineStatus.Idle) }
    var discoveredPeer by remember { mutableStateOf<BleIdentityPayload?>(null) }
    var completedReceipt by remember { mutableStateOf<BleTransferReceipt?>(null) }
    var isIncomingNotice by remember { mutableStateOf(false) }

    // Cards-only selection (no Main Wallet / Main Account option)
    var selectedCardId by remember(preselectedCard?.docId, activeCards.size) {
        mutableStateOf(
            preselectedCard?.takeIf { it.isUsable }?.docId
                ?: activeCards.firstOrNull()?.docId.orEmpty()
        )
    }
    var receiveAmountInput by remember { mutableStateOf("") }
    var receiveAmountConfirmed by remember { mutableStateOf(false) }
    var payAmountInput by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var isSubmitting by remember { mutableStateOf(false) }

    val selectedCard = remember(activeCards, selectedCardId, preselectedCard) {
        activeCards.firstOrNull { it.docId == selectedCardId }
            ?: preselectedCard?.takeIf { it.isUsable }
            ?: activeCards.firstOrNull()
    }

    val bleManager = remember(context) { BleGattProximityManager(context) }

    fun buildMyIdentity(): BleIdentityPayload {
        val card = selectedCard
        val reqAmt = receiveAmountInput.toLongOrNull()?.coerceIn(0L, 100_000_000L) ?: 0L
        return BleIdentityPayload(
            userId = profile.userId,
            username = profile.username,
            displayName = profile.displayName,
            avatarPreset = profile.avatarPreset,
            active = !profile.disabled,
            cardId = card?.docId.orEmpty(),
            cardName = card?.cardName?.ifBlank { card.maskedNumber }.orEmpty(),
            cardLastFour = card?.lastFour.orEmpty(),
            requestedAmount = reqAmt,
        )
    }

    fun restartEngine() {
        errorMessage = null
        completedReceipt = null
        discoveredPeer = null
        isIncomingNotice = false
        if (!permissionsGranted || selectedCard == null) return
        if (mode == BleTransferMode.RECEIVE && !receiveAmountConfirmed) {
            bleManager.release()
            engineStatus = BleEngineStatus.Idle
            return
        }
        if (mode == BleTransferMode.SEND) {
            payAmountInput = ""
            bleManager.startSenderScan(
                myUserId = profile.userId,
                onStatus = { status -> engineStatus = status },
                onPeerDiscovered = { peer ->
                    discoveredPeer = peer
                    if (peer.requestedAmount > 0L) {
                        payAmountInput = peer.requestedAmount.toString()
                    }
                },
            )
        } else {
            bleManager.startReceiver(
                identity = buildMyIdentity(),
                onStatus = { status -> engineStatus = status },
                onReceiptReceived = { incoming ->
                    isIncomingNotice = true
                    completedReceipt = incoming
                    bleManager.release()
                },
            )
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        permissionsGranted = result.values.all { it }
        if (permissionsGranted && (mode != BleTransferMode.RECEIVE || receiveAmountConfirmed)) {
            restartEngine()
        }
    }

    val enableWirelessLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (permissionsGranted && (mode != BleTransferMode.RECEIVE || receiveAmountConfirmed)) {
            restartEngine()
        }
    }

    DisposableEffect(Unit) {
        onDispose { bleManager.release() }
    }

    LaunchedEffect(mode, permissionsGranted, selectedCard?.docId, receiveAmountConfirmed) {
        if (!permissionsGranted || selectedCard == null) {
            bleManager.release()
            engineStatus = BleEngineStatus.Idle
        } else if (mode == BleTransferMode.RECEIVE && !receiveAmountConfirmed) {
            bleManager.release()
            engineStatus = BleEngineStatus.Idle
        } else if (completedReceipt == null && discoveredPeer == null) {
            restartEngine()
        }
    }

    // Keep receiver's card + requested amount synced live into the proximity payload
    LaunchedEffect(selectedCard?.docId, receiveAmountInput, receiveAmountConfirmed, mode, permissionsGranted) {
        if (mode == BleTransferMode.RECEIVE && permissionsGranted && completedReceipt == null && selectedCard != null && receiveAmountConfirmed) {
            bleManager.updateReceiverIdentity(buildMyIdentity())
        }
    }

    BackHandler {
        if (mode == BleTransferMode.RECEIVE && receiveAmountConfirmed && completedReceipt == null) {
            bleManager.release()
            engineStatus = BleEngineStatus.Idle
            receiveAmountConfirmed = false
        } else {
            bleManager.release()
            onBack()
        }
    }

    val availableBalance = selectedCard?.balance ?: 0L
    val myPendingQueue = remember(bleQueue, profile.userId) {
        bleQueue.filter { it.senderId == profile.userId }.take(5)
    }

    // Dedicated 2-step Full Green Screen flow for RECEIVE mode (keeps PAY mode completely unchanged!)
    val showFullScreenReceive = mode == BleTransferMode.RECEIVE &&
        completedReceipt == null &&
        activeCards.isNotEmpty() &&
        permissionsGranted &&
        engineStatus !is BleEngineStatus.Error

    if (showFullScreenReceive) {
        AnimatedContent(
            targetState = receiveAmountConfirmed,
            transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
            label = "receive_step_transition",
        ) { confirmed ->
            if (!confirmed) {
                GreenAmountKeypadScreen(
                    amountInput = receiveAmountInput,
                    activeCards = activeCards,
                    selectedCard = selectedCard,
                    onSelectCard = { card -> selectedCardId = card.docId },
                    onAmountChange = { receiveAmountInput = it },
                    onConfirm = {
                        if ((receiveAmountInput.toLongOrNull() ?: 0L) > 0L) {
                            receiveAmountConfirmed = true
                        }
                    },
                    onSwitchToPay = {
                        bleManager.release()
                        engineStatus = BleEngineStatus.Idle
                        receiveAmountConfirmed = false
                        mode = BleTransferMode.SEND
                        completedReceipt = null
                        discoveredPeer = null
                        errorMessage = null
                    },
                    onBack = {
                        bleManager.release()
                        onBack()
                    },
                )
            } else {
                ReadyToReceiveFullScreen(
                    amount = receiveAmountInput.toLongOrNull() ?: 0L,
                    selectedCard = selectedCard,
                    onEditAmount = {
                        bleManager.release()
                        engineStatus = BleEngineStatus.Idle
                        receiveAmountConfirmed = false
                    },
                    onClose = {
                        bleManager.release()
                        onBack()
                    },
                )
            }
        }
        return
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = if (mode == BleTransferMode.SEND) s.payButton else s.receive,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = {
                            bleManager.release()
                            onBack()
                        },
                        modifier = Modifier.testTag("ble_back_button"),
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = s.back,
                        )
                    }
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (isOnline) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant
                        },
                        modifier = Modifier.padding(end = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = if (isOnline) Icons.Rounded.Wifi else Icons.Rounded.WifiOff,
                                contentDescription = if (isOnline) s.ble.syncedBadge else s.ble.queuedOfflineBadge,
                                tint = if (isOnline) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = if (isOnline) {
                                    if (isArabic) "متصل" else "Online"
                                } else {
                                    if (isArabic) "غير متصل" else "Offline"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (isOnline) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Mode Toggle: Pay / Receive
                if (completedReceipt == null) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                ModeSwitchTab(
                                    label = s.payButton,
                                    selected = mode == BleTransferMode.SEND,
                                    onClick = {
                                        mode = BleTransferMode.SEND
                                        completedReceipt = null
                                        discoveredPeer = null
                                        errorMessage = null
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ble_mode_send"),
                                )
                                ModeSwitchTab(
                                    label = s.receive,
                                    selected = mode == BleTransferMode.RECEIVE,
                                    onClick = {
                                        receiveAmountConfirmed = false
                                        mode = BleTransferMode.RECEIVE
                                        completedReceipt = null
                                        discoveredPeer = null
                                        errorMessage = null
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("ble_mode_receive"),
                                )
                            }
                        }
                    }
                }

                // Completed Apple Pay–style Success Screen (BOTH Sender & Receiver)
                if (completedReceipt != null) {
                    val receipt = completedReceipt!!
                    item {
                        PaymentSuccessCard(
                            receipt = receipt,
                            isIncoming = isIncomingNotice,
                            isArabic = isArabic,
                            onNewOperation = {
                                receiveAmountInput = ""
                                receiveAmountConfirmed = false
                                payAmountInput = ""
                                restartEngine()
                            },
                            onDone = {
                                bleManager.release()
                                onBack()
                            },
                        )
                    }
                } else if (activeCards.isEmpty()) {
                    // Cards-only guard — no fallback to Main Account
                    item {
                        StatusNoticeCard(
                            icon = Icons.Rounded.CreditCardOff,
                            title = s.noCardsIssued,
                            message = s.ble.noActiveCardsNotice,
                            actionLabel = s.back,
                            onAction = {
                                bleManager.release()
                                onBack()
                            },
                            tag = "ble_no_cards_back",
                        )
                    }
                } else {
                    // Active Card Preview with subtle breathing pulse while active
                    selectedCard?.let { card ->
                        item {
                            CardTapPulse(
                                active = permissionsGranted && engineStatus !is BleEngineStatus.Error,
                                cornerRadius = 20.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ble_active_bank_card_preview"),
                            ) {
                                VirtualCardView(
                                    card = card,
                                    isSelected = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }

                    // Permission / Hardware Guard States (non-technical phrasing)
                    if (!permissionsGranted) {
                        item {
                            StatusNoticeCard(
                                icon = Icons.Rounded.Contactless,
                                title = if (mode == BleTransferMode.SEND) s.payButton else s.receive,
                                message = s.ble.permissionRequired,
                                actionLabel = s.ble.grantPermissionButton,
                                onAction = { permissionLauncher.launch(requiredPermissions) },
                                tag = "ble_grant_permission_button",
                            )
                        }
                    } else if (engineStatus is BleEngineStatus.Error) {
                        val err = (engineStatus as BleEngineStatus.Error).error
                        item {
                            when (err) {
                                BleEngineError.BLUETOOTH_OFF -> StatusNoticeCard(
                                    icon = Icons.Rounded.SensorsOff,
                                    title = s.ble.bluetoothOffTitle,
                                    message = s.ble.bringCloseHint,
                                    actionLabel = s.ble.enableBluetoothButton,
                                    onAction = {
                                        runCatching {
                                            enableWirelessLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                                        }.onFailure {
                                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                                        }
                                    },
                                    tag = "ble_enable_wireless_button",
                                )

                                BleEngineError.UNSUPPORTED -> StatusNoticeCard(
                                    icon = Icons.Rounded.SensorsOff,
                                    title = s.ble.unsupportedDevice,
                                    message = s.ble.unsupportedDevice,
                                    actionLabel = null,
                                    onAction = {},
                                    tag = "ble_unsupported_notice",
                                )

                                else -> StatusNoticeCard(
                                    icon = Icons.Rounded.ErrorOutline,
                                    title = s.ble.transferTitle,
                                    message = s.ble.transferFailedGeneric,
                                    actionLabel = s.retry,
                                    onAction = { restartEngine() },
                                    tag = "ble_retry_button",
                                )
                            }
                        }
                    } else if (mode == BleTransferMode.RECEIVE) {
                        // RECEIVE MODE: Choose target card + enter requested amount + Apple Pay ripple waiting stage
                        item {
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = Obsidian900,
                                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("ble_receive_waiting_card"),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    ContactlessRippleIndicator(
                                        isReceiveMode = true,
                                        isConnecting = false,
                                        size = 148.dp,
                                        contentDescription = s.ble.readyToReceive,
                                    )
                                    val reqAmount = receiveAmountInput.toLongOrNull() ?: 0L
                                    if (reqAmount > 0L) {
                                        Text(
                                            text = "${formatNumberWestern(reqAmount)} ${s.virtualEgp}",
                                            style = MaterialTheme.typography.headlineSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White,
                                        )
                                    }
                                    Text(
                                        text = s.ble.readyToReceive,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = Color.White,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = TextAlign.Center,
                                    )
                                    Text(
                                        text = s.ble.bringCloseHint,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = Color.White.copy(alpha = 0.72f),
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }

                        // Amount to Receive Input (auto-shared to payer phone)
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text(
                                        text = if (isArabic) "المبلغ المطلوب (اختياري)" else "Requested Amount (optional)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    OutlinedTextField(
                                        value = receiveAmountInput,
                                        onValueChange = { raw ->
                                            receiveAmountInput = raw.filter { it.isDigit() }.take(9)
                                        },
                                        label = { Text("${s.ble.amountHint} (${s.virtualEgp})") },
                                        singleLine = true,
                                        shape = RoundedCornerShape(12.dp),
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("receive_amount_input"),
                                    )
                                }
                            }
                        }

                        // Cards-only target selector (when user has more than 1 card)
                        if (activeCards.size > 1) {
                            item {
                                CardsOnlySelectorSection(
                                    title = s.ble.receiveTargetLabel,
                                    activeCards = activeCards,
                                    selectedCard = selectedCard,
                                    onSelectCard = { card -> selectedCardId = card.docId },
                                )
                            }
                        }
                    } else {
                        // PAY / SEND MODE
                        if (discoveredPeer == null) {
                            item {
                                PayWaitingRippleCard(
                                    engineStatus = engineStatus,
                                )
                            }
                            if (activeCards.size > 1) {
                                item {
                                    CardsOnlySelectorSection(
                                        title = s.ble.chooseSourceLabel,
                                        activeCards = activeCards,
                                        selectedCard = selectedCard,
                                        onSelectCard = { card -> selectedCardId = card.docId },
                                    )
                                }
                            }
                        } else {
                            val peer = discoveredPeer!!
                            item {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("ble_confirm_card"),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(14.dp),
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Contactless,
                                                contentDescription = s.ble.recipientFoundTitle,
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                            Text(
                                                text = s.ble.recipientFoundTitle,
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                            )
                                        }

                                        // Verified Counterparty Identity Row
                                        Surface(
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                UserAvatarBadge(
                                                    avatarPreset = peer.avatarPreset,
                                                    displayName = peer.displayName,
                                                    size = 44.dp,
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = peer.displayName,
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.onSurface,
                                                    )
                                                    Text(
                                                        text = "@${peer.username}",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    )
                                                    if (peer.prefersCard) {
                                                        Text(
                                                            text = if (isArabic) {
                                                                "إيداع في البطاقة •••• ${peer.cardLastFour}"
                                                            } else {
                                                                "To card •••• ${peer.cardLastFour}"
                                                            },
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.primary,
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Cards-only switcher if user has multiple active cards
                                        if (activeCards.size > 1) {
                                            CardsOnlySelectorSection(
                                                title = s.ble.chooseSourceLabel,
                                                activeCards = activeCards,
                                                selectedCard = selectedCard,
                                                onSelectCard = { card -> selectedCardId = card.docId },
                                            )
                                        }

                                        // Amount Input (auto-filled when receiver entered a requested amount)
                                        OutlinedTextField(
                                            value = payAmountInput,
                                            onValueChange = { raw ->
                                                payAmountInput = raw.filter { it.isDigit() }.take(9)
                                                errorMessage = null
                                            },
                                            label = { Text("${s.ble.amountHint} (${s.virtualEgp})") },
                                            supportingText = {
                                                Text(
                                                    "${if (isArabic) "المتاح بالبطاقة:" else "Card balance:"} ${formatNumberWestern(availableBalance)} ${s.virtualEgp}"
                                                )
                                            },
                                            singleLine = true,
                                            shape = RoundedCornerShape(12.dp),
                                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("ble_amount_input"),
                                        )

                                        if (errorMessage != null) {
                                            Text(
                                                text = errorMessage!!,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.error,
                                            )
                                        }

                                        // Single-Tap Pay Button — NO PIN, NO CODE
                                        Button(
                                            onClick = {
                                                val amt = payAmountInput.toLongOrNull() ?: 0L
                                                val card = selectedCard
                                                if (card == null || !card.isUsable) {
                                                    errorMessage = s.cardNotActive
                                                    return@Button
                                                }
                                                if (amt <= 0L) {
                                                    errorMessage = if (isArabic) "أدخل مبلغاً صحيحاً" else "Enter a valid amount"
                                                    return@Button
                                                }
                                                if (amt > card.balance) {
                                                    errorMessage = s.insufficientBalance
                                                    return@Button
                                                }
                                                val recipientUsesCard = peer.prefersCard
                                                val receipt = BleTransferReceipt(
                                                    transferId = BleTransferReceipt.generateTransferId(),
                                                    senderId = profile.userId,
                                                    senderUsername = profile.username,
                                                    senderName = profile.displayName,
                                                    recipientId = peer.userId,
                                                    recipientUsername = peer.username,
                                                    recipientName = peer.displayName,
                                                    senderSourceType = BleTransferSourceType.CARD,
                                                    recipientSourceType = if (recipientUsesCard) {
                                                        BleTransferSourceType.CARD
                                                    } else {
                                                        BleTransferSourceType.WALLET
                                                    },
                                                    senderCardId = card.docId,
                                                    senderCardName = card.cardName.ifBlank { card.maskedNumber },
                                                    senderCardLastFour = card.lastFour,
                                                    recipientCardId = if (recipientUsesCard) peer.cardId else "",
                                                    recipientCardName = if (recipientUsesCard) peer.cardName else "",
                                                    recipientCardLastFour = if (recipientUsesCard) peer.cardLastFour else "",
                                                    amount = amt,
                                                    createdAtMs = System.currentTimeMillis(),
                                                    syncState = if (isOnline) BleSyncState.SYNCED else BleSyncState.QUEUED_OFFLINE,
                                                )

                                                isSubmitting = true
                                                errorMessage = null
                                                scope.launch {
                                                    val settled = onSubmitTransfer(receipt)
                                                    if (settled.syncState == BleSyncState.FAILED) {
                                                        isSubmitting = false
                                                        errorMessage = when (settled.errorMessage) {
                                                            "INSUFFICIENT_BALANCE" -> s.insufficientBalance
                                                            "CARD_INACTIVE" -> s.cardNotActive
                                                            else -> s.ble.transferFailedGeneric
                                                        }
                                                        return@launch
                                                    }
                                                    bleManager.sendReceipt(settled) { _, _ ->
                                                        isSubmitting = false
                                                        isIncomingNotice = false
                                                        completedReceipt = settled
                                                        bleManager.release()
                                                    }
                                                }
                                            },
                                            enabled = !isSubmitting && payAmountInput.isNotBlank(),
                                            shape = RoundedCornerShape(14.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.primary,
                                            ),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(54.dp)
                                                .testTag("ble_confirm_pay_button"),
                                        ) {
                                            if (isSubmitting) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(20.dp),
                                                    strokeWidth = 2.dp,
                                                    color = MaterialTheme.colorScheme.onPrimary,
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.Contactless,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(20.dp),
                                                )
                                                Spacer(Modifier.width(8.dp))
                                                Text(
                                                    text = s.ble.confirmNoPinButton,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontWeight = FontWeight.SemiBold,
                                                )
                                            }
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                discoveredPeer = null
                                                payAmountInput = ""
                                                errorMessage = null
                                                bleManager.disconnectAndRescan()
                                            },
                                            enabled = !isSubmitting,
                                            shape = RoundedCornerShape(12.dp),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(48.dp)
                                                .testTag("ble_rescan_button"),
                                        ) {
                                            Text(text = if (isArabic) "إعادة المحاولة" else "Retry")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Pending Sync Queue (shown cleanly only when records exist)
                if (myPendingQueue.isNotEmpty() && completedReceipt == null) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = s.ble.pendingSyncQueueTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            val hasQueued = myPendingQueue.any { it.syncState == BleSyncState.QUEUED_OFFLINE }
                            if (hasQueued && isOnline) {
                                OutlinedButton(
                                    onClick = onSyncNow,
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("ble_sync_now_button"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Sync,
                                        contentDescription = s.ble.syncNowButton,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(s.ble.syncNowButton, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                    items(myPendingQueue, key = { it.transferId }) { item ->
                        QueueItemRow(receipt = item)
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeSwitchTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else Color.Transparent,
        shadowElevation = if (selected) 1.dp else 0.dp,
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PayWaitingRippleCard(
    engineStatus: BleEngineStatus,
) {
    val s = LocalAppStrings.current
    val headline = when (engineStatus) {
        is BleEngineStatus.DeviceNear -> s.ble.deviceApproaching
        is BleEngineStatus.Connecting -> s.ble.connecting
        else -> s.ble.scanningActive
    }
    val isConnecting = engineStatus is BleEngineStatus.Connecting

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Obsidian900,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ble_scanning_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            ContactlessRippleIndicator(
                isReceiveMode = false,
                isConnecting = isConnecting,
                size = 156.dp,
                contentDescription = headline,
            )
            Text(
                text = headline,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = s.ble.bringCloseHint,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun CardsOnlySelectorSection(
    title: String,
    activeCards: List<VirtualCard>,
    selectedCard: VirtualCard?,
    onSelectCard: (VirtualCard) -> Unit,
) {
    val s = LocalAppStrings.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        activeCards.forEach { card ->
            CardOptionTile(
                title = card.cardName.ifBlank { "Card •••• ${card.lastFour}" },
                subtitle = "•••• ${card.lastFour} • ${formatNumberWestern(card.balance)} ${s.virtualEgp}",
                selected = selectedCard?.docId == card.docId,
                onClick = { onSelectCard(card) },
                modifier = Modifier.testTag("ble_source_card_${card.lastFour}"),
            )
        }
    }
}

@Composable
private fun CardOptionTile(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            width = if (selected) 1.5.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            },
        ),
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.CreditCard,
                contentDescription = title,
                tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(22.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun PaymentSuccessCard(
    receipt: BleTransferReceipt,
    isIncoming: Boolean,
    isArabic: Boolean,
    onNewOperation: () -> Unit,
    onDone: () -> Unit,
) {
    val s = LocalAppStrings.current
    val isQueued = receipt.syncState == BleSyncState.QUEUED_OFFLINE
    val cardLastFour = if (isIncoming) receipt.recipientCardLastFour else receipt.senderCardLastFour

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("ble_success_card"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 30.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ApplePayCheckmark(
                size = 116.dp,
                contentDescription = s.ble.paymentSuccessTitle,
            )
            Text(
                text = s.ble.paymentSuccessTitle,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "${formatNumberWestern(receipt.amount)} ${s.virtualEgp}",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                fontSize = 32.sp,
            )
            SyncStatusBadge(state = receipt.syncState)
            if (isQueued) {
                Text(
                    text = s.ble.offlineSavedNote,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (isIncoming) {
                Text(
                    text = s.ble.receiverInstantNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            ReceiptMetaRow(
                label = if (isIncoming) (if (isArabic) "من" else "From") else (if (isArabic) "إلى" else "To"),
                value = if (isIncoming) "${receipt.senderName} (@${receipt.senderUsername})" else "${receipt.recipientName} (@${receipt.recipientUsername})",
            )
            if (cardLastFour.isNotBlank()) {
                ReceiptMetaRow(
                    label = if (isArabic) "البطاقة" else "Card",
                    value = "•••• $cardLastFour",
                )
            }
            ReceiptMetaRow(
                label = s.referenceNumberLabel,
                value = receipt.referenceNumber,
            )
            Spacer(Modifier.height(6.dp))
            Button(
                onClick = onDone,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("ble_done_button"),
            ) {
                Text(s.doneButton, fontWeight = FontWeight.SemiBold)
            }
            OutlinedButton(
                onClick = onNewOperation,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("ble_new_transfer_button"),
            ) {
                Text(s.ble.newTransferButton)
            }
        }
    }
}

@Composable
private fun SyncStatusBadge(state: BleSyncState) {
    val s = LocalAppStrings.current
    val (bg, fg, icon, label) = when (state) {
        BleSyncState.SYNCED -> Quad(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.primary,
            Icons.Rounded.CloudDone,
            s.ble.syncedBadge,
        )
        BleSyncState.QUEUED_OFFLINE -> Quad(
            MaterialTheme.colorScheme.secondaryContainer,
            MaterialTheme.colorScheme.secondary,
            Icons.Rounded.Schedule,
            s.ble.queuedOfflineBadge,
        )
        BleSyncState.FAILED -> Quad(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.error,
            Icons.Rounded.CloudOff,
            s.ble.syncFailedBadge,
        )
    }
    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = fg, modifier = Modifier.size(15.dp))
            Text(text = label, style = MaterialTheme.typography.labelMedium, color = fg, fontWeight = FontWeight.SemiBold)
        }
    }
}

private data class Quad<A, B, C, D>(val a: A, val b: B, val c: C, val d: D)

@Composable
private fun ReceiptMetaRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun QueueItemRow(receipt: BleTransferReceipt) {
    val s = LocalAppStrings.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = receipt.recipientName,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${formatNumberWestern(receipt.amount)} ${s.virtualEgp} • ${receipt.referenceNumber}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            SyncStatusBadge(state = receipt.syncState)
        }
    }
}

@Composable
private fun StatusNoticeCard(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String?,
    onAction: () -> Unit,
    tag: String,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(40.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null) {
                Button(
                    onClick = onAction,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag(tag),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}
