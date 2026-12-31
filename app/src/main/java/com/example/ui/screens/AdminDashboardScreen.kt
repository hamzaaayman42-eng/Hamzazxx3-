package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CreditCard
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Landscape
import androidx.compose.material.icons.rounded.ManageSearch
import androidx.compose.material.icons.rounded.Quiz
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.localization.formatNumberWestern
import com.example.data.localization.toWesternDigits
import com.example.data.model.AdminAuditLog
import com.example.data.model.CardStatus
import com.example.data.model.DigitalId
import com.example.data.model.FineRecord
import com.example.data.model.FineStatus
import com.example.data.model.IdDurationUnit
import com.example.data.model.IdRenewalPlan
import com.example.data.model.LandRecord
import com.example.data.model.LandTransferRequest
import com.example.data.model.QuizQuestion
import com.example.data.model.SystemSettings
import com.example.data.model.UiState
import com.example.data.model.UserDossier
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.data.model.WalletTransaction
import com.example.ui.components.TransactionRowCard
import com.example.ui.components.UserAvatarBadge
import com.example.ui.screens.admin.AdminAuditLogSection
import com.example.ui.screens.admin.AdminCardsSection
import com.example.ui.screens.admin.AdminCashOpsSection
import com.example.ui.screens.admin.AdminDigitalIdSection
import com.example.ui.screens.admin.AdminDossierSection
import com.example.ui.screens.admin.AdminFinesSection
import com.example.ui.screens.admin.AdminLandRegSection
import com.example.ui.screens.admin.AdminSettingsSection
import com.example.ui.theme.BankingAccent400
import com.example.ui.theme.BankingAccent800
import com.example.ui.theme.ExpenseRed
import com.example.ui.theme.IncomeGreen
import com.example.ui.theme.Obsidian900
import kotlinx.coroutines.launch

private data class AdminTabItem(
    val title: String,
    val icon: ImageVector,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminDashboardScreen(
    adminUid: String,
    usersState: UiState<List<UserProfile>>,
    transactionsState: UiState<List<WalletTransaction>>,
    questionsState: UiState<List<QuizQuestion>>,
    cardsState: UiState<List<VirtualCard>>,
    digitalIdsState: UiState<List<DigitalId>>,
    landsState: UiState<List<LandRecord>>,
    landRequests: List<LandTransferRequest>,
    finesList: List<FineRecord> = emptyList(),
    auditLogsState: UiState<List<AdminAuditLog>>,
    systemSettings: SystemSettings,
    onToggleDisableUser: suspend (UserProfile, Boolean) -> Result<Unit>,
    onAdjustBalance: suspend (UserProfile, Long, String) -> Result<Unit>,
    onSaveQuestion: suspend (QuizQuestion) -> Result<Unit>,
    onDeleteQuestion: suspend (String) -> Result<Unit>,
    onSeedQuestions: suspend () -> Result<Int>,
    onIssueSingleCard: suspend (UserProfile, String, String, String, Long, Int, Long?, IdDurationUnit) -> Result<String>,
    onRenewCard: suspend (VirtualCard, Long, IdDurationUnit) -> Result<String>,
    onUpdateCardStatus: suspend (VirtualCard, CardStatus, String) -> Result<Unit>,
    onLookupCardsByLastFour: suspend (String) -> Result<List<VirtualCard>>,
    onWithdrawCardNoPassword: suspend (VirtualCard, Long, String) -> Result<Long>,
    onDirectBalanceOp: suspend (UserProfile, VirtualCard?, String, Long, String) -> Result<Long>,
    onIssueDigitalId: suspend (UserProfile, String, String, Long, IdDurationUnit, String, String?) -> Result<DigitalId>,
    onRenewDigitalId: suspend (DigitalId, Long, IdDurationUnit) -> Result<String>,
    onUpdateDigitalIdPhoto: suspend (DigitalId, String) -> Result<Unit>,
    onToggleDigitalIdStatus: suspend (DigitalId, Boolean) -> Result<Unit>,
    onEditDigitalId: suspend (DigitalId, String, String, String, String?, Boolean) -> Result<Unit> = { _, _, _, _, _, _ -> Result.success(Unit) },
    onDeleteDigitalId: suspend (DigitalId) -> Result<Unit> = { Result.success(Unit) },
    onDeleteCard: suspend (VirtualCard) -> Result<Unit> = { Result.success(Unit) },
    onDeleteLand: suspend (LandRecord) -> Result<Unit> = { Result.success(Unit) },
    onSyncCardDirectory: (suspend () -> Result<Int>)? = null,
    onApproveFine: suspend (FineRecord, Long, String) -> Result<Unit> = { _, _, _ -> Result.success(Unit) },
    onRejectFine: suspend (FineRecord, String) -> Result<Unit> = { _, _ -> Result.success(Unit) },
    onDeleteFine: suspend (FineRecord) -> Result<Unit> = { Result.success(Unit) },
    onFetchIdPhoto: suspend (String) -> String? = { null },
    onFullSystemWipe: (suspend (Boolean, Boolean, Boolean, Boolean, Boolean, Boolean, Boolean) -> Result<Int>)? = null,
    onLoadUserDossier: suspend (String) -> Result<UserDossier?>,
    onRegisterLand: suspend (DigitalId, String, String, String, Long, Long, VirtualCard?, String, String, String, Boolean, Long, String) -> Result<LandRecord>,
    onSaveSystemSettings: suspend (Boolean, Boolean, Long, Long, String, String, List<IdRenewalPlan>) -> Result<Unit>,
    onSetAdminPin: (suspend (String) -> Result<Unit>)? = null,
    onVerifyAdminPin: (suspend (String) -> Result<Boolean>)? = null,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    val s = LocalAppStrings.current
    val isArabic = s.language == AppLanguage.AR
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var userSearch by remember { mutableStateOf("") }
    var adjustTarget by remember { mutableStateOf<UserProfile?>(null) }
    var editingQuestion by remember { mutableStateOf<QuizQuestion?>(null) }

    val usersList = (usersState as? UiState.Success)?.data.orEmpty()
    val cardsList = (cardsState as? UiState.Success)?.data.orEmpty()
    val idsList = (digitalIdsState as? UiState.Success)?.data.orEmpty()
    val landsList = (landsState as? UiState.Success)?.data.orEmpty()
    val logsList = (auditLogsState as? UiState.Success)?.data.orEmpty()
    val activeCardsCount = remember(cardsList) { cardsList.count { it.parsedStatus == CardStatus.ACTIVE && !it.isExpiredAt() } }

    val showMsg: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val pendingFinesCount = remember(finesList) {
        finesList.count { it.parsedStatus == FineStatus.PENDING_REVIEW }
    }
    val tabs = remember(s, isArabic, pendingFinesCount) {
        listOf(
            AdminTabItem(s.adminSearchById, Icons.Rounded.ManageSearch),        // 0
            AdminTabItem(s.adminCardsManager, Icons.Rounded.CreditCard),        // 1
            AdminTabItem(s.adminCashOps, Icons.Rounded.AccountBalanceWallet),   // 2
            AdminTabItem(s.adminIssueId, Icons.Rounded.Badge),                  // 3
            AdminTabItem(s.adminLandReg, Icons.Rounded.Landscape),              // 4
            AdminTabItem(s.adminSettingsTab, Icons.Rounded.Settings),           // 5
            AdminTabItem(s.adminUsersTab, Icons.Rounded.Group),                 // 6
            AdminTabItem(s.adminTxTab, Icons.Rounded.ReceiptLong),              // 7
            AdminTabItem(s.adminAuditTab, Icons.Rounded.History),               // 8
            AdminTabItem(s.adminQuizTab, Icons.Rounded.Quiz),                   // 9
            AdminTabItem(
                if (isArabic) {
                    if (pendingFinesCount > 0) "الغرامات ($pendingFinesCount)" else "الغرامات"
                } else {
                    if (pendingFinesCount > 0) "Fines ($pendingFinesCount)" else "Fines"
                },
                Icons.Rounded.Gavel,
            ),                                                                   // 10
        )
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        floatingActionButton = {
            if (selectedTab == 9) {
                FloatingActionButton(
                    onClick = { editingQuestion = QuizQuestion() },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.testTag("admin_add_question_fab"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = "Add question")
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Executive Obsidian Command Header + KPI Strip
            Surface(
                color = Obsidian900,
                shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.08f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                        ) {
                            IconButton(
                                onClick = onBack,
                                modifier = Modifier.testTag("admin_back_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = s.back,
                                    tint = Color.White,
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = s.adminHubTitle,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.VerifiedUser,
                                    contentDescription = null,
                                    tint = BankingAccent400,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Text(
                                text = s.adminOwnerBadge,
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.68f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = BankingAccent800,
                            border = BorderStroke(1.dp, BankingAccent400.copy(alpha = 0.35f)),
                        ) {
                            Box(
                                modifier = Modifier.padding(8.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AdminPanelSettings,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }

                    // 4-Metric Executive KPI Strip
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        AdminKpiTile(
                            label = s.adminUsersTab,
                            value = formatNumberWestern(usersList.size.toLong()),
                            icon = Icons.Rounded.Group,
                            onClick = { selectedTab = 6 },
                            modifier = Modifier.weight(1f),
                        )
                        AdminKpiTile(
                            label = s.cardsCount,
                            value = formatNumberWestern(activeCardsCount.toLong()),
                            icon = Icons.Rounded.CreditCard,
                            onClick = { selectedTab = 1 },
                            modifier = Modifier.weight(1f),
                        )
                        AdminKpiTile(
                            label = if (isArabic) "الهويات" else "IDs",
                            value = formatNumberWestern(idsList.size.toLong()),
                            icon = Icons.Rounded.Badge,
                            onClick = { selectedTab = 3 },
                            modifier = Modifier.weight(1f),
                        )
                        AdminKpiTile(
                            label = s.landsCount,
                            value = formatNumberWestern(landsList.size.toLong()),
                            icon = Icons.Rounded.Landscape,
                            onClick = { selectedTab = 4 },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Modern Pill-Chip Section Switcher
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(tabs) { idx, item ->
                    val isSelected = selectedTab == idx
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) BankingAccent800 else MaterialTheme.colorScheme.surface,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (isSelected) BankingAccent800 else MaterialTheme.colorScheme.outlineVariant,
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { selectedTab = idx },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.title,
                                tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            // Section Content Area
            when (selectedTab) {
                0 -> LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { AdminDossierSection(onLoadDossier = onLoadUserDossier) }
                    item { Spacer(Modifier.height(16.dp)) }
                }

                1 -> LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        AdminCardsSection(
                            users = usersList,
                            digitalIds = idsList,
                            cards = cardsList,
                            onIssueSingleCard = onIssueSingleCard,
                            onRenewCard = onRenewCard,
                            onUpdateStatus = onUpdateCardStatus,
                            onDeleteCard = onDeleteCard,
                            onSyncCardDirectory = onSyncCardDirectory,
                            onMessage = showMsg,
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }

                2 -> LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        AdminCashOpsSection(
                            users = usersList,
                            cards = cardsList,
                            onLookupByLastFour = onLookupCardsByLastFour,
                            onWithdrawCardNoPassword = onWithdrawCardNoPassword,
                            onDirectBalanceOp = onDirectBalanceOp,
                            onMessage = showMsg,
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }

                3 -> LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        AdminDigitalIdSection(
                            users = usersList,
                            digitalIds = idsList,
                            onIssueId = onIssueDigitalId,
                            onRenewId = onRenewDigitalId,
                            onUpdateIdPhoto = onUpdateDigitalIdPhoto,
                            onToggleIdStatus = onToggleDigitalIdStatus,
                            onEditId = onEditDigitalId,
                            onDeleteId = onDeleteDigitalId,
                            onFetchIdPhoto = onFetchIdPhoto,
                            onMessage = showMsg,
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }

                4 -> LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        AdminLandRegSection(
                            digitalIds = idsList,
                            users = usersList,
                            cards = cardsList,
                            lands = landsList,
                            landRequests = landRequests,
                            onRegisterLand = onRegisterLand,
                            onDeleteLand = onDeleteLand,
                            onMessage = showMsg,
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }

                5 -> LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        AdminSettingsSection(
                            currentSettings = systemSettings,
                            onSaveSettings = onSaveSystemSettings,
                            onSetAdminPin = onSetAdminPin,
                            onVerifyAdminPin = onVerifyAdminPin,
                            onFullSystemWipe = onFullSystemWipe,
                            onMessage = showMsg,
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }

                6 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        OutlinedTextField(
                            value = userSearch,
                            onValueChange = { userSearch = it },
                            placeholder = { Text(s.search) },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        when (usersState) {
                            is UiState.Loading -> Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(32.dp),
                                contentAlignment = Alignment.Center,
                            ) { CircularProgressIndicator() }

                            is UiState.Error -> Text(usersState.message, color = MaterialTheme.colorScheme.error)

                            is UiState.Success -> {
                                val totalBalances = usersState.data.sumOf { it.balance } +
                                    cardsList.filter { it.parsedStatus != CardStatus.CANCELLED }.sumOf { it.balance }
                                Surface(
                                    color = MaterialTheme.colorScheme.surface,
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = "${s.accountsCount}: ${formatNumberWestern(usersState.data.size.toLong())}",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        Text(
                                            text = "${formatNumberWestern(totalBalances)} ${s.virtualEgp}",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }

                                val filtered = usersState.data.filter { u ->
                                    val q = userSearch.trim().lowercase().removePrefix("@")
                                    q.isBlank() || u.username.lowercase().contains(q) || u.displayName.lowercase().contains(q)
                                }

                                LazyColumn(
                                    contentPadding = PaddingValues(bottom = 24.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    items(filtered, key = { it.effectiveUid }) { user ->
                                        Card(
                                            shape = RoundedCornerShape(16.dp),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(14.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                            ) {
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                                ) {
                                                    UserAvatarBadge(
                                                        displayName = user.displayName,
                                                        avatarPreset = user.avatarPreset,
                                                        photoUrl = user.photoUrl,
                                                        avatarBase64 = user.syncedAvatarBase64,
                                                        size = 44.dp,
                                                    )
                                                    Column(modifier = Modifier.weight(1f)) {
                                                        Text(
                                                            text = user.displayName,
                                                            style = MaterialTheme.typography.titleSmall,
                                                            fontWeight = FontWeight.Bold,
                                                        )
                                                        Row(
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        ) {
                                                            Text(
                                                                text = "@${user.username}",
                                                                style = MaterialTheme.typography.bodySmall,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            )
                                                            Surface(
                                                                shape = RoundedCornerShape(6.dp),
                                                                color = (if (user.disabled) ExpenseRed else IncomeGreen).copy(alpha = 0.14f),
                                                            ) {
                                                                Text(
                                                                    text = if (user.disabled) s.suspended else s.active,
                                                                    style = MaterialTheme.typography.labelSmall,
                                                                    fontWeight = FontWeight.SemiBold,
                                                                    color = if (user.disabled) ExpenseRed else IncomeGreen,
                                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                                )
                                                            }
                                                        }
                                                    }
                                                    Text(
                                                        text = "${formatNumberWestern(user.balance)} ${s.virtualEgp}",
                                                        style = MaterialTheme.typography.titleSmall,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                    )
                                                }
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                ) {
                                                    OutlinedButton(
                                                        onClick = { adjustTarget = user },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(48.dp),
                                                        shape = RoundedCornerShape(12.dp),
                                                    ) {
                                                        Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                                        Spacer(Modifier.width(6.dp))
                                                        Text(s.editCardBalance, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                                    }
                                                    if (user.effectiveUid != adminUid) {
                                                        OutlinedButton(
                                                            onClick = {
                                                                scope.launch {
                                                                    onToggleDisableUser(user, !user.disabled)
                                                                        .onSuccess { showMsg(s.operationSuccess) }
                                                                        .onFailure { showMsg(it.message ?: "Error") }
                                                                }
                                                            },
                                                            colors = ButtonDefaults.outlinedButtonColors(
                                                                contentColor = if (user.disabled) IncomeGreen else ExpenseRed,
                                                            ),
                                                            border = BorderStroke(
                                                                1.dp,
                                                                (if (user.disabled) IncomeGreen else ExpenseRed).copy(alpha = 0.4f),
                                                            ),
                                                            modifier = Modifier
                                                                .weight(1f)
                                                                .height(48.dp),
                                                            shape = RoundedCornerShape(12.dp),
                                                        ) {
                                                            Icon(
                                                                imageVector = if (user.disabled) Icons.Rounded.CheckCircle else Icons.Rounded.Block,
                                                                contentDescription = null,
                                                                modifier = Modifier.size(16.dp),
                                                            )
                                                            Spacer(Modifier.width(6.dp))
                                                            Text(
                                                                text = if (user.disabled) s.activateCard else s.suspended,
                                                                maxLines = 1,
                                                                overflow = TextOverflow.Ellipsis,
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
                    }
                }

                7 -> {
                    when (transactionsState) {
                        is UiState.Loading -> Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator() }

                        is UiState.Error -> Text(transactionsState.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))

                        is UiState.Success -> {
                            LazyColumn(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                items(transactionsState.data, key = { it.docId }) { tx ->
                                    TransactionRowCard(
                                        transaction = tx,
                                        currentUserId = adminUid,
                                        showFullParties = true,
                                    )
                                }
                            }
                        }
                    }
                }

                8 -> LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item { AdminAuditLogSection(logs = logsList) }
                    item { Spacer(Modifier.height(16.dp)) }
                }

                9 -> {
                    when (questionsState) {
                        is UiState.Loading -> Box(
                            Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center,
                        ) { CircularProgressIndicator() }

                        is UiState.Error -> Text(questionsState.message, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))

                        is UiState.Success -> {
                            LazyColumn(
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                if (questionsState.data.isEmpty()) {
                                    item {
                                        Card(
                                            shape = RoundedCornerShape(16.dp),
                                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(18.dp),
                                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Text(s.noData, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                                Button(
                                                    onClick = {
                                                        scope.launch {
                                                            onSeedQuestions()
                                                                .onSuccess { count -> showMsg("+$count questions") }
                                                                .onFailure { showMsg(it.message ?: "Error") }
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier
                                                        .height(48.dp)
                                                        .testTag("admin_seed_questions_button"),
                                                ) {
                                                    Text(if (isArabic) "إضافة 25 سؤالاً افتراضياً" else "Seed 25 Default Questions")
                                                }
                                            }
                                        }
                                    }
                                }

                                items(questionsState.data, key = { it.docId }) { q ->
                                    Card(
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            verticalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically,
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(8.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                ) {
                                                    Text(
                                                        text = q.category,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        fontWeight = FontWeight.SemiBold,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                                    )
                                                }
                                                Text(
                                                    text = if (q.active) s.active else s.suspended,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = if (q.active) IncomeGreen else ExpenseRed,
                                                )
                                            }
                                            Text(
                                                text = q.questionText,
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.SemiBold,
                                            )
                                            val answerText = q.options.getOrNull(q.correctIndex.toInt()).orEmpty()
                                            Text(
                                                text = answerText,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = IncomeGreen,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f))
                                            Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                                IconButton(onClick = { editingQuestion = q }) {
                                                    Icon(Icons.Rounded.Edit, contentDescription = "Edit")
                                                }
                                                IconButton(onClick = {
                                                    scope.launch {
                                                        onDeleteQuestion(q.docId)
                                                            .onSuccess { showMsg(s.operationSuccess) }
                                                            .onFailure { showMsg(it.message ?: "Error") }
                                                    }
                                                }) {
                                                    Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = ExpenseRed)
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                10 -> LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item {
                        AdminFinesSection(
                            fines = finesList,
                            hourlyPenaltyRate = systemSettings.fineHourlyPenalty.coerceAtLeast(1L),
                            onApproveFine = onApproveFine,
                            onRejectFine = onRejectFine,
                            onDeleteFine = onDeleteFine,
                            onMessage = showMsg,
                        )
                    }
                    item { Spacer(Modifier.height(16.dp)) }
                }
            }
        }
    }

    adjustTarget?.let { target ->
        AdjustBalanceDialog(
            user = target,
            onDismiss = { adjustTarget = null },
            onConfirm = { delta, reason ->
                scope.launch {
                    onAdjustBalance(target, delta, reason)
                        .onSuccess {
                            showMsg(s.operationSuccess)
                            adjustTarget = null
                        }
                        .onFailure { showMsg(it.message ?: "Error") }
                }
            },
        )
    }

    editingQuestion?.let { question ->
        QuestionEditorDialog(
            initial = question,
            onDismiss = { editingQuestion = null },
            onSave = { updated ->
                scope.launch {
                    onSaveQuestion(updated)
                        .onSuccess {
                            showMsg(s.operationSuccess)
                            editingQuestion = null
                        }
                        .onFailure { showMsg(it.message ?: "Error") }
                }
            },
        )
    }
}

@Composable
private fun AdminKpiTile(
    label: String,
    value: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.07f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(BankingAccent400.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = BankingAccent400,
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = value,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AdjustBalanceDialog(
    user: UserProfile,
    onDismiss: () -> Unit,
    onConfirm: (delta: Long, reason: String) -> Unit,
) {
    val s = LocalAppStrings.current
    var isAdd by remember { mutableStateOf(true) }
    var amountText by remember { mutableStateOf("") }
    var reasonText by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text("@${user.username}", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${formatNumberWestern(user.balance)} ${s.virtualEgp}", fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = isAdd, onClick = { isAdd = true }, label = { Text("${s.operationAdd} (+)") })
                    FilterChip(selected = !isAdd, onClick = { isAdd = false }, label = { Text("${s.operationDeduct} (-)") })
                }
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it.toWesternDigits().filter { c -> c.isDigit() }.take(7) },
                    label = { Text(s.amountLabel) },
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = reasonText,
                    onValueChange = { reasonText = it.take(160) },
                    label = { Text(s.reasonMandatory) },
                    shape = RoundedCornerShape(12.dp),
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val value = amountText.toLongOrNull() ?: return@Button
                    onConfirm(if (isAdd) value else -value, reasonText.trim())
                },
                enabled = (amountText.toLongOrNull() ?: 0L) > 0L && reasonText.trim().length >= 2,
                shape = RoundedCornerShape(12.dp),
            ) {
                Text(s.confirm)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        },
    )
}

@Composable
private fun QuestionEditorDialog(
    initial: QuizQuestion,
    onDismiss: () -> Unit,
    onSave: (QuizQuestion) -> Unit,
) {
    val s = LocalAppStrings.current
    var text by remember { mutableStateOf(initial.questionText) }
    var category by remember { mutableStateOf(initial.category.ifBlank { "معلومات عامة" }) }
    var opt0 by remember { mutableStateOf(initial.options.getOrNull(0).orEmpty()) }
    var opt1 by remember { mutableStateOf(initial.options.getOrNull(1).orEmpty()) }
    var opt2 by remember { mutableStateOf(initial.options.getOrNull(2).orEmpty()) }
    var opt3 by remember { mutableStateOf(initial.options.getOrNull(3).orEmpty()) }
    var correctIdx by remember { mutableIntStateOf(initial.correctIndex.toInt().coerceIn(0, 3)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text(s.adminQuizTab, fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                OutlinedTextField(value = text, onValueChange = { text = it.take(300) }, label = { Text("Question") }, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = category, onValueChange = { category = it.take(60) }, label = { Text("Category") }, shape = RoundedCornerShape(12.dp), singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = opt0, onValueChange = { opt0 = it.take(120) }, label = { Text("1") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                OutlinedTextField(value = opt1, onValueChange = { opt1 = it.take(120) }, label = { Text("2") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                OutlinedTextField(value = opt2, onValueChange = { opt2 = it.take(120) }, label = { Text("3") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                OutlinedTextField(value = opt3, onValueChange = { opt3 = it.take(120) }, label = { Text("4") }, shape = RoundedCornerShape(12.dp), singleLine = true)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (0..3).forEach { i ->
                        FilterChip(selected = correctIdx == i, onClick = { correctIdx = i }, label = { Text("${i + 1}") })
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initial.copy(
                            questionText = text.trim(),
                            category = category.trim(),
                            options = listOf(opt0.trim(), opt1.trim(), opt2.trim(), opt3.trim()),
                            correctIndex = correctIdx.toLong(),
                            difficulty = "MEDIUM",
                            active = true,
                        )
                    )
                },
                enabled = text.trim().length >= 5 && listOf(opt0, opt1, opt2, opt3).all { it.isNotBlank() },
                shape = RoundedCornerShape(12.dp),
            ) { Text(s.save) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        },
    )
}
