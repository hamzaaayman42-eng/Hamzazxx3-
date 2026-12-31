package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBackIos
import androidx.compose.material.icons.automirrored.rounded.ArrowForwardIos
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.model.CardStatus
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.data.security.BiometricAuthHelper
import com.example.data.security.BiometricCapability
import com.example.ui.components.BrandLogoBadge
import com.example.ui.components.NumericPinDialog
import com.example.ui.components.UserAvatarBadge
import com.example.ui.theme.Obsidian900

/**
 * Executive Banking Home Dashboard.
 * Displays total virtual bank balance («رصيدي») hidden by default and unlocked via numeric Bank PIN or biometrics.
 * Strictly hides bank cards, card numbers, and confidential 4-digit Digital IDs.
 * Proximity feature completely removed.
 */
@Composable
fun HomeScreen(
    profile: UserProfile,
    cardsState: UiState<List<VirtualCard>>,
    pendingLandRequestsCount: Int,
    unpaidFinesCount: Int = 0,
    pendingBleSyncCount: Int = 0,
    hasMasterPassword: Boolean,
    biometricEnabled: Boolean,
    allowBiometricFromPolicy: Boolean,
    isAdmin: Boolean,
    onSetMasterPassword: suspend (String) -> Result<Unit>,
    onVerifyMasterPassword: suspend (String) -> Result<Boolean>,
    onToggleLanguage: () -> Unit,
    onSendClick: () -> Unit,
    onReceiveClick: () -> Unit,
    onBleProximityClick: () -> Unit,
    onFinesClick: () -> Unit = {},
    onMyCardsClick: () -> Unit,
    onLandTransferClick: () -> Unit,
    onMyDigitalIdClick: () -> Unit,
    onMyLandsClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onUsersClick: () -> Unit,
    onProfileClick: () -> Unit,
    onAdminClick: () -> Unit,
) {
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val biometricCap = remember(context) { BiometricAuthHelper.checkCapability(context) }
    val biometricKind = remember(context) { BiometricAuthHelper.detectHardwareKind(context) }
    val canUseBiometrics = biometricEnabled && allowBiometricFromPolicy &&
        biometricCap == BiometricCapability.AVAILABLE && activity != null

    val totalBankCardsBalance: Long = remember(cardsState) {
        val cards = (cardsState as? UiState.Success)?.data.orEmpty()
        cards.filter { it.parsedStatus != CardStatus.CANCELLED }.sumOf { it.balance }
    }
    val totalAllMoney: Long = remember(totalBankCardsBalance, profile.balance) {
        (totalBankCardsBalance + profile.balance).coerceAtLeast(0L)
    }

    var isBalanceVisible by remember { mutableStateOf(false) }
    var showBalancePinDialog by remember { mutableStateOf(false) }
    var biometricError by remember { mutableStateOf<String?>(null) }

    val triggerBiometricReveal: () -> Unit = {
        if (canUseBiometrics && activity != null) {
            biometricError = null
            BiometricAuthHelper.authenticate(
                activity = activity,
                title = s.myBalanceTitle,
                subtitle = s.biometricPromptSubtitle,
                negativeButtonText = s.useBankPassword,
                isArabic = isArabic,
                requireConfirmation = false,
                onSuccess = {
                    showBalancePinDialog = false
                    isBalanceVisible = true
                },
                onFallbackToPassword = {
                    showBalancePinDialog = true
                },
                onError = { msg ->
                    biometricError = msg
                    showBalancePinDialog = true
                },
            )
        } else {
            showBalancePinDialog = true
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Executive Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    BrandLogoBadge(size = 40.dp)
                    Column {
                        Text(
                            text = s.appShort,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = if (isArabic) "أموال الوسيمي • محفظة افتراضية" else "Al Wasimi Money • Virtual Banking",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Surface(
                        onClick = onToggleLanguage,
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.testTag("home_language_toggle"),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Rounded.Language, contentDescription = s.languageTitle, modifier = Modifier.size(16.dp))
                            Text(
                                text = s.switchLangLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    }
                    if (isAdmin) {
                        IconButton(
                            onClick = onAdminClick,
                            modifier = Modifier.testTag("home_admin_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AdminPanelSettings,
                                contentDescription = s.adminPanel,
                                tint = MaterialTheme.colorScheme.tertiary,
                            )
                        }
                    }
                }
            }
        }

        // Disabled Account Alert
        if (profile.disabled) {
            item {
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            text = if (isArabic) "هذا الحساب معطل حالياً من قِبل الإدارة." else "This account is currently suspended by admin.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }

        // Urgent Unpaid Approved Fine Banner
        if (unpaidFinesCount > 0) {
            item {
                Card(
                    onClick = onFinesClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = com.example.ui.theme.ExpenseRed.copy(alpha = 0.14f)),
                    border = BorderStroke(1.5.dp, com.example.ui.theme.ExpenseRed),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_unpaid_fines_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Gavel,
                            contentDescription = null,
                            tint = com.example.ui.theme.ExpenseRed,
                            modifier = Modifier.size(24.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isArabic) {
                                    "لديك $unpaidFinesCount غرامة معتمدة واجبة السداد!"
                                } else {
                                    "You have $unpaidFinesCount approved fine(s) due!"
                                },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = com.example.ui.theme.ExpenseRed,
                            )
                            Text(
                                text = if (isArabic) {
                                    "اضغط للسداد خلال ساعة قبل زيادة +100 جنيه كل ساعة"
                                } else {
                                    "Tap to pay within 1 hour before +100 EGP/hr penalty"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }

        // Compact Executive Profile + «رصيدي» Privacy Balance Card
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = Obsidian900),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_balance_card"),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    // Profile Summary Row (tap opens Profile)
                    Surface(
                        onClick = onProfileClick,
                        color = Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_profile_summary_card"),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            UserAvatarBadge(
                                displayName = profile.displayName,
                                avatarPreset = profile.avatarPreset,
                                photoUrl = profile.photoUrl,
                                avatarBase64 = profile.syncedAvatarBase64,
                                size = 46.dp,
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = profile.displayName,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "@${profile.username}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color.White.copy(alpha = 0.65f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Icon(
                                imageVector = if (isArabic) Icons.AutoMirrored.Rounded.ArrowBackIos else Icons.AutoMirrored.Rounded.ArrowForwardIos,
                                contentDescription = s.navProfile,
                                tint = Color.White.copy(alpha = 0.5f),
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }

                    HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                    // «رصيدي» Total Virtual Bank Balance (Masked by Default)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = s.myBalanceTitle,
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White.copy(alpha = 0.72f),
                            )
                            AnimatedContent(
                                targetState = isBalanceVisible,
                                transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(150)) },
                                label = "home_balance_reveal",
                            ) { visible ->
                                if (visible) {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.Bottom,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Text(
                                                text = formatNumberWestern(totalAllMoney),
                                                fontSize = 32.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Color.White,
                                                modifier = Modifier.testTag("home_revealed_balance_text"),
                                            )
                                            Text(
                                                text = s.virtualEgp,
                                                style = MaterialTheme.typography.labelMedium,
                                                color = Color.White.copy(alpha = 0.72f),
                                                modifier = Modifier.padding(bottom = 5.dp),
                                            )
                                        }
                                        Text(
                                            text = if (isArabic) "إجمالي أموالك المتاحة" else "Total available balance",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.62f),
                                        )
                                    }
                                } else {
                                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Text(
                                            text = "••••••",
                                            fontSize = 32.sp,
                                            letterSpacing = 4.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color.White.copy(alpha = 0.85f),
                                            modifier = Modifier.testTag("home_masked_balance_text"),
                                        )
                                        Text(
                                            text = s.myBalanceHiddenHint,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.55f),
                                        )
                                    }
                                }
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.10f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
                        ) {
                            IconButton(
                                onClick = {
                                    if (isBalanceVisible) {
                                        isBalanceVisible = false
                                    } else if (hasMasterPassword && canUseBiometrics) {
                                        triggerBiometricReveal()
                                    } else {
                                        biometricError = null
                                        showBalancePinDialog = true
                                    }
                                },
                                modifier = Modifier.testTag("home_balance_eye_button"),
                            ) {
                                Icon(
                                    imageVector = if (isBalanceVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = if (isBalanceVisible) s.hideBalanceLabel else s.revealBalanceLabel,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Featured Bank Accounts Vault Shortcut (locked entry — zero card numbers exposed)
        item {
            Card(
                onClick = onMyCardsClick,
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_my_cards_button"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AccountBalance,
                                contentDescription = s.bankAccountsTitle,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = s.bankAccountsTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isArabic) "البطاقات البنكية والدفع والاستلام"
                            else "Your cards, pay & receive",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (pendingBleSyncCount > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.secondary,
                            ) {
                                Text(
                                    text = pendingBleSyncCount.toString(),
                                    color = MaterialTheme.colorScheme.onSecondary,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = s.unlockBankVault,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // Prominent Land Transfer & Ownership Shortcut with Incoming Request Badge
        item {
            Card(
                onClick = onLandTransferClick,
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (pendingLandRequestsCount > 0) MaterialTheme.colorScheme.secondary
                    else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_land_transfer_button"),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.size(44.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SwapHoriz,
                                contentDescription = s.landTransferTitle,
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = s.landTransferTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = if (isArabic) "بيع وإيجار الأراضي ونقل الملكية بأمان بين المستخدمين"
                            else "Sell, rent, and transfer land ownership securely",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (pendingLandRequestsCount > 0) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondary,
                        ) {
                            Text(
                                text = pendingLandRequestsCount.toString(),
                                color = MaterialTheme.colorScheme.onSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }
                }
            }
        }

        // Direct Transfer & Fines Quick Action Cards
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Card(
                    onClick = onSendClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_direct_transfer_button"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Send,
                                    contentDescription = if (isArabic) "تحويل مباشر" else "Direct Transfer",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isArabic) "تحويل مباشر" else "Direct Send",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (isArabic) "يوزر أو هوية" else "@user / ID",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                    }
                }

                Card(
                    onClick = onFinesClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(
                        width = 1.dp,
                        color = if (unpaidFinesCount > 0) com.example.ui.theme.ExpenseRed else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("home_fines_button"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            color = com.example.ui.theme.ExpenseRed.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.size(40.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.Gavel,
                                    contentDescription = if (isArabic) "الغرامات" else "Fines",
                                    tint = com.example.ui.theme.ExpenseRed,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isArabic) "الغرامات" else "Fines",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (unpaidFinesCount > 0) {
                                    if (isArabic) "$unpaidFinesCount مطلوب" else "$unpaidFinesCount due"
                                } else {
                                    if (isArabic) "بلاغ أو سداد" else "Report / Pay"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (unpaidFinesCount > 0) com.example.ui.theme.ExpenseRed else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (unpaidFinesCount > 0) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }

        // Main Services Grid (clean, symmetrical, no duplicate Send/Receive/Bluetooth cards)
        item {
            Text(
                text = s.quickServices,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp),
            )
        }

        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HomeShortcutCard(
                        icon = Icons.Rounded.Badge,
                        label = s.myDigitalId,
                        onClick = onMyDigitalIdClick,
                        modifier = Modifier.weight(1f).testTag("home_my_id_button"),
                    )
                    HomeShortcutCard(
                        icon = Icons.Rounded.Landscape,
                        label = s.myLands,
                        onClick = onMyLandsClick,
                        modifier = Modifier.weight(1f).testTag("home_my_lands_button"),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HomeShortcutCard(
                        icon = Icons.Rounded.History,
                        label = s.navHistory,
                        onClick = onHistoryClick,
                        modifier = Modifier.weight(1f).testTag("home_history_button"),
                    )
                    HomeShortcutCard(
                        icon = Icons.Rounded.Group,
                        label = s.navUsers,
                        onClick = onUsersClick,
                        modifier = Modifier.weight(1f).testTag("home_users_button"),
                    )
                }
            }
        }

        // Admin Shortcut Banner
        if (isAdmin) {
            item {
                Card(
                    onClick = onAdminClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_admin_banner"),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AdminPanelSettings,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(26.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = s.adminHubTitle,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Text(
                                text = s.adminOwnerBadge,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.8f),
                            )
                        }
                    }
                }
            }
        }

        // Virtual Simulation Disclaimer
        item {
            Text(
                text = s.virtualDisclaimer,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }

        item { Spacer(Modifier.height(8.dp)) }
    }

    if (showBalancePinDialog) {
        NumericPinDialog(
            isSetupMode = !hasMasterPassword,
            title = if (hasMasterPassword) s.revealBalanceLabel else s.setMasterPayPassword,
            subtitle = if (hasMasterPassword) {
                if (isArabic) "أدخل الرقم السري للبنك لإظهار رصيدك" else "Enter your numeric Bank PIN to reveal your balance"
            } else {
                null
            },
            onDismiss = {
                showBalancePinDialog = false
                biometricError = null
            },
            onSetPin = onSetMasterPassword,
            onVerifyPin = onVerifyMasterPassword,
            onSuccess = {
                showBalancePinDialog = false
                biometricError = null
                isBalanceVisible = true
            },
            showBiometricButton = canUseBiometrics,
            biometricKind = biometricKind,
            onBiometricClick = triggerBiometricReveal,
            externalError = biometricError,
        )
    }
}

@Composable
private fun HomeShortcutCard(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.height(74.dp),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
