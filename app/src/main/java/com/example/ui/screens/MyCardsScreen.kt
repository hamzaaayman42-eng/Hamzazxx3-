package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.Contactless
import androidx.compose.material.icons.rounded.CreditCardOff
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.formatTimestampWestern
import com.example.data.model.CardStatus
import com.example.data.model.UiState
import com.example.data.model.VirtualCard
import com.example.data.security.BiometricAuthHelper
import com.example.data.security.BiometricCapability
import com.example.ui.components.NumericPinDialog
import com.example.ui.components.VirtualCardView
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.IncomeGreen

/**
 * Bank Accounts Vault:
 * - Gated entirely behind the user's single shared Bank Password (or OS BiometricPrompt when enabled).
 * - Displays virtual cards in a horizontal scrollable carousel at the top.
 * - Beneath the selected card details, shows ONLY 2 action buttons: Pay and Receive.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MyCardsScreen(
    cardsState: UiState<List<VirtualCard>>,
    hasMasterPassword: Boolean,
    biometricEnabled: Boolean,
    allowBiometricFromPolicy: Boolean,
    isUnlocked: Boolean,
    onUnlockedChange: (Boolean) -> Unit,
    pendingBleSyncCount: Int = 0,
    onSyncNow: () -> Unit = {},
    onSetMasterPassword: suspend (String) -> Result<Unit>,
    onVerifyMasterPassword: suspend (String) -> Result<Boolean>,
    onStartContactlessPay: (VirtualCard) -> Unit,
    onStartContactlessReceive: (VirtualCard) -> Unit,
    onBack: () -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val biometricCap = remember(context) { BiometricAuthHelper.checkCapability(context) }
    val biometricKind = remember(context) { BiometricAuthHelper.detectHardwareKind(context) }
    val biometricLabel = remember(biometricKind, isArabic) { BiometricAuthHelper.hardwareLabel(biometricKind, isArabic) }
    val canUseBiometrics = biometricEnabled && allowBiometricFromPolicy && biometricCap == BiometricCapability.AVAILABLE && activity != null

    var showPasswordDialog by remember { mutableStateOf(false) }
    var biometricError by remember { mutableStateOf<String?>(null) }
    var selectedCardId by remember { mutableStateOf<String?>(null) }

    BackHandler(onBack = onBack)

    fun launchBiometricUnlock() {
        val act = activity ?: return
        biometricError = null
        BiometricAuthHelper.authenticate(
            activity = act,
            title = s.biometricPromptTitle,
            subtitle = s.biometricPromptSubtitle,
            negativeButtonText = s.useBankPassword,
            isArabic = isArabic,
            requireConfirmation = false,
            onSuccess = { onUnlockedChange(true) },
            onFallbackToPassword = { showPasswordDialog = true },
            onError = { msg ->
                biometricError = msg
                showPasswordDialog = true
            },
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(s.bankAccountsTitle, fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("my_cards_back_button")) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = s.back)
                    }
                },
                actions = {
                    if (isUnlocked) {
                        IconButton(
                            onClick = { onUnlockedChange(false) },
                            modifier = Modifier.testTag("lock_bank_vault_button"),
                        ) {
                            Icon(Icons.Rounded.Lock, contentDescription = s.lockVault)
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        AnimatedContent(
            targetState = isUnlocked,
            transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(160)) },
            label = "bank_vault_unlock_anim",
        ) { unlocked ->
        if (!unlocked) {
            // Locked Vault Gate Screen
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(88.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = s.unlockBankVault,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp),
                        )
                    }
                }
                Spacer(Modifier.height(22.dp))
                Text(
                    text = s.unlockBankVault,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = s.unlockVaultDesc,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(28.dp))

                if (canUseBiometrics && hasMasterPassword) {
                    Button(
                        onClick = { launchBiometricUnlock() },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("vault_biometric_unlock_button"),
                    ) {
                        Icon(Icons.Rounded.Fingerprint, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(biometricLabel, fontWeight = FontWeight.Bold)
                    }
                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { showPasswordDialog = true },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("vault_password_unlock_button"),
                    ) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(s.useBankPassword, fontWeight = FontWeight.Bold)
                    }
                } else {
                    Button(
                        onClick = { showPasswordDialog = true },
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("vault_password_unlock_button"),
                    ) {
                        Icon(Icons.Rounded.LockOpen, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (hasMasterPassword) s.unlockPaymentAction else s.setMasterPayPassword,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                }

                Spacer(Modifier.height(24.dp))
                Text(
                    text = s.virtualDisclaimer,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            val loadedCards = (cardsState as? UiState.Success)?.data.orEmpty()
            val activeCardHoisted = loadedCards.firstOrNull { it.docId == selectedCardId } ?: loadedCards.firstOrNull()
            LaunchedEffect(activeCardHoisted?.docId) {
                if (activeCardHoisted != null && selectedCardId != activeCardHoisted.docId) {
                    selectedCardId = activeCardHoisted.docId
                }
            }
            val carouselState = rememberLazyListState()
            val snapBehavior = rememberSnapFlingBehavior(lazyListState = carouselState)

            // Unlocked Bank Accounts Vault
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                when (cardsState) {
                    is UiState.Loading -> {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(48.dp),
                                contentAlignment = Alignment.Center,
                            ) { CircularProgressIndicator() }
                        }
                    }

                    is UiState.Error -> {
                        item {
                            Text(
                                text = cardsState.message,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }

                    is UiState.Success -> {
                        val cards = cardsState.data
                        if (cards.isEmpty()) {
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 48.dp, horizontal = 24.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.CreditCardOff,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(48.dp),
                                    )
                                    Text(s.noCardsIssued, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                    Text(
                                        s.noCardsIssuedDesc,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        } else {
                            val activeCard = activeCardHoisted ?: cards.first()

                            // Horizontal Scrollable Cards Carousel at Top
                            item {
                                LazyRow(
                                    state = carouselState,
                                    flingBehavior = snapBehavior,
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                ) {
                                    items(cards, key = { it.docId }) { card ->
                                        val isSel = card.docId == activeCard.docId
                                        val cardScale by animateFloatAsState(
                                            targetValue = if (isSel) 1f else 0.94f,
                                            animationSpec = tween(220),
                                            label = "card_select_scale",
                                        )
                                        VirtualCardView(
                                            card = card,
                                            isSelected = isSel,
                                            modifier = Modifier
                                                .width(320.dp)
                                                .scale(cardScale)
                                                .clickable { selectedCardId = card.docId }
                                                .testTag("bank_card_item_${card.lastFour}"),
                                        )
                                    }
                                }
                                if (cards.size > 1) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        cards.forEach { card ->
                                            val sel = card.docId == activeCard.docId
                                            Surface(
                                                shape = CircleShape,
                                                color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                                                modifier = Modifier
                                                    .height(6.dp)
                                                    .width(if (sel) 20.dp else 6.dp),
                                            ) {}
                                        }
                                    }
                                }
                            }

                            // Selected Card Basic Details Panel
                            item {
                                val isExpired = activeCard.isExpiredAt()
                                val statusColor = when {
                                    activeCard.parsedStatus == CardStatus.CANCELLED || isExpired -> ExpenseRed
                                    activeCard.parsedStatus == CardStatus.FROZEN -> Color(0xFF64748B)
                                    else -> IncomeGreen
                                }
                                Card(
                                    shape = RoundedCornerShape(16.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(18.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = activeCard.displayCardName(isArabic),
                                                style = MaterialTheme.typography.titleLarge,
                                                fontWeight = FontWeight.Bold,
                                            )
                                            Surface(
                                                color = statusColor.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(50),
                                            ) {
                                                Text(
                                                    text = when {
                                                        activeCard.parsedStatus == CardStatus.CANCELLED -> s.cancelled
                                                        activeCard.parsedStatus == CardStatus.FROZEN -> s.frozen
                                                        isExpired -> s.expired
                                                        else -> s.active
                                                    },
                                                    color = statusColor,
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                                                )
                                            }
                                        }
                                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                        DetailLine(s.cardBalance, "${formatNumberWestern(activeCard.balance)} ${s.virtualEgp}")
                                        DetailLine(s.issuedLabel, activeCard.issuedDateLabel.ifBlank { formatTimestampWestern(activeCard.issuedAt) })
                                        if (activeCard.expiryDateLabel.isNotBlank() || activeCard.expiresAt != null) {
                                            DetailLine(s.expiryLabel, activeCard.expiryDateLabel.ifBlank { formatTimestampWestern(activeCard.expiresAt) })
                                        }
                                        if (activeCard.renewalHistory.isNotEmpty()) {
                                            DetailLine(s.renewalHistoryTitle, "${activeCard.renewalHistory.size}")
                                        }
                                    }
                                }
                            }

                            // ONLY 2 Primary Action Buttons Beneath Cards: Pay & Receive
                            item {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    ) {
                                        Button(
                                            onClick = { onStartContactlessPay(activeCard) },
                                            enabled = activeCard.isUsable,
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(56.dp)
                                                .testTag("bank_pay_button"),
                                        ) {
                                            Icon(Icons.Rounded.Contactless, contentDescription = s.payButton, modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(s.payButton, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        }
                                        Button(
                                            onClick = { onStartContactlessReceive(activeCard) },
                                            enabled = activeCard.isUsable,
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = MaterialTheme.colorScheme.secondary,
                                                contentColor = MaterialTheme.colorScheme.onSecondary,
                                            ),
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(56.dp)
                                                .testTag("bank_receive_button"),
                                        ) {
                                            Icon(Icons.Rounded.ArrowDownward, contentDescription = s.receive, modifier = Modifier.size(20.dp))
                                            Spacer(Modifier.width(8.dp))
                                            Text(s.receive, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                    if (pendingBleSyncCount > 0) {
                                        Surface(
                                            onClick = onSyncNow,
                                            shape = RoundedCornerShape(12.dp),
                                            color = MaterialTheme.colorScheme.secondaryContainer,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("bank_vault_sync_banner"),
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Schedule,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                                Text(
                                                    text = if (isArabic) {
                                                        "$pendingBleSyncCount عملية بانتظار المزامنة — اضغط للمزامنة"
                                                    } else {
                                                        "$pendingBleSyncCount transfer(s) queued — tap to sync"
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = MaterialTheme.colorScheme.secondary,
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.weight(1f),
                                                )
                                                Icon(
                                                    imageVector = Icons.Rounded.Sync,
                                                    contentDescription = s.ble.syncNowButton,
                                                    tint = MaterialTheme.colorScheme.secondary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                    if (!activeCard.isUsable) {
                                        Text(
                                            text = if (activeCard.isExpiredAt()) s.cardExpiredNotice else s.cardNotActive,
                                            color = MaterialTheme.colorScheme.error,
                                            style = MaterialTheme.typography.bodySmall,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item {
                    Text(
                        text = s.virtualDisclaimer,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                    )
                }
            }
        }
        }
    }

    if (showPasswordDialog) {
        NumericPinDialog(
            isSetupMode = !hasMasterPassword,
            title = if (!hasMasterPassword) s.setMasterPayPassword else s.unlockBankVault,
            subtitle = s.unlockVaultDesc,
            showBiometricButton = canUseBiometrics && hasMasterPassword,
            biometricKind = biometricKind,
            onBiometricClick = {
                showPasswordDialog = false
                launchBiometricUnlock()
            },
            externalError = biometricError,
            onDismiss = { showPasswordDialog = false },
            onSetPin = onSetMasterPassword,
            onVerifyPin = onVerifyMasterPassword,
            onSuccess = {
                showPasswordDialog = false
                biometricError = null
                onUnlockedChange(true)
            },
        )
    }
}

@Composable
private fun DetailLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
    }
}
