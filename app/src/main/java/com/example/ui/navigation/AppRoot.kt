package com.example.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Group
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.Group
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.R
import com.example.data.firebase.signOutFromApp
import com.example.data.localization.AppLanguage
import com.example.data.localization.LocalAppStrings
import com.example.data.model.FineStatus
import com.example.data.model.LandTransferStatus
import com.example.data.model.TransferMethod
import com.example.data.model.UiState
import com.example.data.model.VirtualCard
import com.example.data.notifications.FineNotificationHelper
import com.example.data.repository.BankingRepository
import com.example.data.repository.BleTransferRepository
import com.example.data.repository.ContactlessRepository
import com.example.data.repository.DirectTransferRepository
import com.example.data.repository.FinesRepository
import com.example.data.repository.LandTradingRepository
import com.example.data.repository.WalletRepository
import com.example.data.storage.OfflineBleTransferQueue
import com.example.proximity.NetworkConnectivityObserver
import com.example.ui.components.NumericPinPadScreen
import com.example.ui.screens.AdminDashboardScreen
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.BleProximityTransferScreen
import com.example.ui.screens.BleTransferMode
import com.example.ui.screens.ContactlessMode
import com.example.ui.screens.ContactlessPaymentScreen
import com.example.ui.screens.FinesScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.LandTransferScreen
import com.example.ui.screens.MyCardsScreen
import com.example.ui.screens.MyDigitalIdScreen
import com.example.ui.screens.MyLandsScreen
import com.example.ui.screens.ProfileScreen
import com.example.ui.screens.QuizScreen
import com.example.ui.screens.ReceivePointsScreen
import com.example.ui.screens.SendPointsScreen
import com.example.ui.screens.SetupProfileScreen
import com.example.ui.screens.TransactionsScreen
import com.example.ui.screens.UsersDirectoryScreen
import com.example.ui.viewmodel.AdminViewModel
import com.example.ui.viewmodel.WalletViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore

private enum class MainTab(
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    HOME(Icons.Filled.AccountBalanceWallet, Icons.Outlined.AccountBalanceWallet),
    HISTORY(Icons.Filled.History, Icons.Outlined.History),
    USERS(Icons.Filled.Group, Icons.Outlined.Group),
    PROFILE(Icons.Filled.Person, Icons.Outlined.Person),
}

private sealed interface SubScreen {
    data object None : SubScreen
    data class Send(
        val prefillUsername: String = "",
        val prefillAmount: Long? = null,
        val method: TransferMethod = TransferMethod.USERNAME,
    ) : SubScreen
    data object Receive : SubScreen
    data class BleProximity(
        val initialMode: BleTransferMode = BleTransferMode.SEND,
        val preselectedCard: VirtualCard? = null,
        val returnToBankVault: Boolean = false,
    ) : SubScreen
    data object LandTransfer : SubScreen
    data object Fines : SubScreen
    data object MyCards : SubScreen
    data class Contactless(
        val mode: ContactlessMode,
        val selectedCard: VirtualCard,
    ) : SubScreen
    data object MyDigitalId : SubScreen
    data object MyLands : SubScreen
    data object Admin : SubScreen
}

@Composable
fun AppRoot(
    isDarkMode: Boolean,
    appLanguage: AppLanguage,
    biometricEnabled: Boolean,
    requireReauthForSensitiveOps: Boolean,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleLanguage: (AppLanguage) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleRequireReauth: (Boolean) -> Unit,
) {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        val uid = user.uid
        key(uid) {
            AuthenticatedWalletShell(
                uid = uid,
                userEmail = user.email.orEmpty(),
                googleDisplayName = user.displayName.orEmpty(),
                googlePhotoUrl = user.photoUrl?.toString().orEmpty(),
                isDarkMode = isDarkMode,
                appLanguage = appLanguage,
                biometricEnabled = biometricEnabled,
                requireReauthForSensitiveOps = requireReauthForSensitiveOps,
                onToggleDarkMode = onToggleDarkMode,
                onToggleLanguage = onToggleLanguage,
                onToggleBiometric = onToggleBiometric,
                onToggleRequireReauth = onToggleRequireReauth,
            )
        }
    }
}

@Composable
private fun AuthenticatedWalletShell(
    uid: String,
    userEmail: String,
    googleDisplayName: String,
    googlePhotoUrl: String,
    isDarkMode: Boolean,
    appLanguage: AppLanguage,
    biometricEnabled: Boolean,
    requireReauthForSensitiveOps: Boolean,
    onToggleDarkMode: (Boolean) -> Unit,
    onToggleLanguage: (AppLanguage) -> Unit,
    onToggleBiometric: (Boolean) -> Unit,
    onToggleRequireReauth: (Boolean) -> Unit,
) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val walletViewModel: WalletViewModel = viewModel(
        key = "wallet_$uid",
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                WalletViewModel(
                    WalletRepository(db),
                    BankingRepository(db),
                    ContactlessRepository(db),
                    LandTradingRepository(db),
                    BleTransferRepository(db),
                    FinesRepository(db),
                    DirectTransferRepository(db),
                    OfflineBleTransferQueue(app),
                    NetworkConnectivityObserver(app),
                    uid,
                )
            }
        },
    )

    val profileState by walletViewModel.profileState.collectAsStateWithLifecycle()
    val transactionsState by walletViewModel.transactionsState.collectAsStateWithLifecycle()
    val directoryState by walletViewModel.directoryState.collectAsStateWithLifecycle()
    val userCardsState by walletViewModel.userCardsState.collectAsStateWithLifecycle()
    val userDigitalIdState by walletViewModel.userDigitalIdState.collectAsStateWithLifecycle()
    val userLandsState by walletViewModel.userLandsState.collectAsStateWithLifecycle()
    val incomingLandRequests by walletViewModel.incomingLandRequestsState.collectAsStateWithLifecycle()
    val outgoingLandRequests by walletViewModel.outgoingLandRequestsState.collectAsStateWithLifecycle()
    val myReceivedFines by walletViewModel.myReceivedFinesState.collectAsStateWithLifecycle()
    val mySubmittedFines by walletViewModel.mySubmittedFinesState.collectAsStateWithLifecycle()
    val unpaidFinesCount by walletViewModel.unpaidFinesCount.collectAsStateWithLifecycle()
    val systemSettings by walletViewModel.systemSettingsState.collectAsStateWithLifecycle()
    val bleQueue by walletViewModel.bleQueueState.collectAsStateWithLifecycle()
    val pendingBleSyncCount by walletViewModel.pendingBleSyncCount.collectAsStateWithLifecycle()
    val isOnline by walletViewModel.isOnlineState.collectAsStateWithLifecycle()
    val isAdmin by walletViewModel.isAdmin.collectAsStateWithLifecycle()
    val hasMasterPassword by walletViewModel.hasMasterPaymentPassword.collectAsStateWithLifecycle()
    val hasAdminPin by walletViewModel.hasAdminPin.collectAsStateWithLifecycle()
    val quizQuestions by walletViewModel.quizQuestions.collectAsStateWithLifecycle()
    val quizLoading by walletViewModel.quizLoading.collectAsStateWithLifecycle()
    val quizResult by walletViewModel.quizResult.collectAsStateWithLifecycle()
    val pendingLandRequestsCount = remember(incomingLandRequests) {
        incomingLandRequests.count { it.parsedStatus == LandTransferStatus.PENDING_APPROVAL }
    }

    // Trigger local Android notification once per newly approved fine
    androidx.compose.runtime.LaunchedEffect(myReceivedFines, appLanguage) {
        val isAr = appLanguage == AppLanguage.AR
        myReceivedFines
            .filter { it.parsedStatus == FineStatus.APPROVED }
            .forEach { fine ->
                FineNotificationHelper.notifyIfNewApprovedFine(context, fine, isAr)
            }
    }

    val performSignOut: () -> Unit = {
        signOutFromApp(credentialManager = credentialManager, scope = scope)
    }

    var currentTab by remember { mutableStateOf(MainTab.HOME) }
    var subScreen by remember { mutableStateOf<SubScreen>(SubScreen.None) }
    var isBankVaultUnlocked by remember { mutableStateOf(false) }
    var isAdminUnlocked by remember { mutableStateOf(false) }

    val tabLabel: (MainTab) -> String = { tab ->
        when (tab) {
            MainTab.HOME -> s.navHome
            MainTab.HISTORY -> s.navHistory
            MainTab.USERS -> s.navUsers
            MainTab.PROFILE -> s.navProfile
        }
    }

    when (val state = profileState) {
        is UiState.Loading -> {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircularProgressIndicator()
                    Text(
                        text = s.loading,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 12.dp),
                    )
                }
            }
        }

        is UiState.Error -> {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(state.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }

        is UiState.Success -> {
            val profile = state.data
            when {
                profile == null -> {
                    SetupProfileScreen(
                        initialDisplayName = googleDisplayName,
                        initialPhotoUrl = googlePhotoUrl,
                        darkModeEnabled = isDarkMode,
                        onCheckUsername = walletViewModel::checkUsernameAvailability,
                        onRegister = { username, displayName, preset, dark ->
                            walletViewModel.registerAccount(username, displayName, preset, dark).map { Unit }
                        },
                        onSignOut = performSignOut,
                    )
                }

                !profile.quizCompleted || quizResult != null -> {
                    QuizScreen(
                        profile = profile,
                        questions = quizQuestions,
                        isLoadingQuestions = quizLoading,
                        savedResult = quizResult,
                        onLoadQuestions = walletViewModel::loadQuizQuestionsIfNeeded,
                        onSubmitScore = { score -> walletViewModel.submitQuizReward(profile, score) },
                        onFinishToHome = {
                            walletViewModel.clearQuizResult()
                            currentTab = MainTab.HOME
                            subScreen = SubScreen.None
                        },
                    )
                }

                subScreen is SubScreen.Send -> {
                    val sendArgs = subScreen as SubScreen.Send
                    SendPointsScreen(
                        currentProfile = profile,
                        cardsState = userCardsState,
                        prefillUsername = sendArgs.prefillUsername,
                        prefillAmount = sendArgs.prefillAmount,
                        hasMasterPassword = hasMasterPassword,
                        biometricEnabled = biometricEnabled,
                        allowBiometricFromPolicy = systemSettings.allowBiometricUnlock,
                        onSetMasterPassword = walletViewModel::setMasterPaymentPassword,
                        onVerifyMasterPassword = walletViewModel::verifyMasterPaymentPassword,
                        onLookupDirectRecipient = walletViewModel::lookupDirectRecipient,
                        onExecuteDirectTransfer = walletViewModel::executeDirectTransfer,
                        onBack = { subScreen = SubScreen.None },
                    )
                }

                subScreen is SubScreen.Fines -> {
                    FinesScreen(
                        currentProfile = profile,
                        receivedFines = myReceivedFines,
                        submittedFines = mySubmittedFines,
                        cardsState = userCardsState,
                        hasMasterPassword = hasMasterPassword,
                        biometricEnabled = biometricEnabled,
                        allowBiometricFromPolicy = systemSettings.allowBiometricUnlock,
                        onSetMasterPassword = walletViewModel::setMasterPaymentPassword,
                        onVerifyMasterPassword = walletViewModel::verifyMasterPaymentPassword,
                        onLookupTarget = walletViewModel::lookupDirectRecipient,
                        onSubmitFine = walletViewModel::submitFine,
                        onPayFine = walletViewModel::payFine,
                        onBack = { subScreen = SubScreen.None },
                    )
                }

                subScreen is SubScreen.Receive -> {
                    ReceivePointsScreen(
                        profile = profile,
                        onPublishSession = { code, amount, active ->
                            walletViewModel.publishProximitySession(code, profile, amount, active)
                        },
                        onBack = { subScreen = SubScreen.None },
                    )
                }

                subScreen is SubScreen.BleProximity -> {
                    val args = subScreen as SubScreen.BleProximity
                    val userCards = (userCardsState as? UiState.Success)?.data.orEmpty()
                    BleProximityTransferScreen(
                        profile = profile,
                        cards = userCards,
                        bleQueue = bleQueue,
                        isOnline = isOnline,
                        initialMode = args.initialMode,
                        preselectedCard = args.preselectedCard,
                        isBankVaultFlow = args.returnToBankVault,
                        onSubmitTransfer = walletViewModel::submitBleProximityTransfer,
                        onSyncNow = walletViewModel::flushPendingBleQueue,
                        onBack = {
                            subScreen = if (args.returnToBankVault) SubScreen.MyCards else SubScreen.None
                        },
                    )
                }

                subScreen is SubScreen.LandTransfer -> {
                    val currentDigitalId = (userDigitalIdState as? UiState.Success)?.data
                    LandTransferScreen(
                        currentProfile = profile,
                        digitalId = currentDigitalId,
                        landsState = userLandsState,
                        cardsState = userCardsState,
                        incomingRequests = incomingLandRequests,
                        outgoingRequests = outgoingLandRequests,
                        hasMasterPassword = hasMasterPassword,
                        biometricEnabled = biometricEnabled,
                        allowBiometricFromPolicy = systemSettings.allowBiometricUnlock,
                        onSetMasterPassword = walletViewModel::setMasterPaymentPassword,
                        onVerifyMasterPassword = walletViewModel::verifyMasterPaymentPassword,
                        onLookupBuyerById = walletViewModel::lookupBuyerByFourDigitId,
                        onCreateSaleRequest = walletViewModel::createLandSaleRequest,
                        onCreateRentalRequest = walletViewModel::createLandRentalRequest,
                        onCancelOrRejectRequest = walletViewModel::cancelOrRejectLandRequest,
                        onExecuteAtomicPurchase = walletViewModel::executeAtomicLandPurchase,
                        onExecuteAtomicRental = walletViewModel::executeAtomicLandRental,
                        onBack = { subScreen = SubScreen.None },
                    )
                }

                subScreen is SubScreen.MyCards -> {
                    MyCardsScreen(
                        cardsState = userCardsState,
                        hasMasterPassword = hasMasterPassword,
                        biometricEnabled = biometricEnabled,
                        allowBiometricFromPolicy = systemSettings.allowBiometricUnlock,
                        isUnlocked = isBankVaultUnlocked,
                        onUnlockedChange = { isBankVaultUnlocked = it },
                        pendingBleSyncCount = pendingBleSyncCount,
                        onSyncNow = walletViewModel::flushPendingBleQueue,
                        onSetMasterPassword = walletViewModel::setMasterPaymentPassword,
                        onVerifyMasterPassword = walletViewModel::verifyMasterPaymentPassword,
                        onStartContactlessPay = { card ->
                            subScreen = SubScreen.BleProximity(
                                initialMode = BleTransferMode.SEND,
                                preselectedCard = card,
                                returnToBankVault = true,
                            )
                        },
                        onStartContactlessReceive = { card ->
                            subScreen = SubScreen.BleProximity(
                                initialMode = BleTransferMode.RECEIVE,
                                preselectedCard = card,
                                returnToBankVault = true,
                            )
                        },
                        onBack = {
                            isBankVaultUnlocked = false
                            subScreen = SubScreen.None
                        },
                    )
                }

                subScreen is SubScreen.Contactless -> {
                    val args = subScreen as SubScreen.Contactless
                    val currentDigitalId = (userDigitalIdState as? UiState.Success)?.data
                    ContactlessPaymentScreen(
                        mode = args.mode,
                        profile = profile,
                        selectedCard = args.selectedCard,
                        digitalId = currentDigitalId,
                        biometricEnabled = biometricEnabled && systemSettings.allowBiometricUnlock,
                        requireReauthForSensitiveOps = requireReauthForSensitiveOps && systemSettings.requireReauthForSensitiveOps,
                        hasMasterPassword = hasMasterPassword,
                        maxContactlessAmount = systemSettings.contactlessMaxAmount,
                        onCreateWaitingSession = { card, amount, channel ->
                            walletViewModel.createContactlessWaitingSession(profile, card, amount, channel)
                        },
                        onObserveSession = walletViewModel::observeContactlessSession,
                        onJoinSession = { token, card, idPhoto, channel ->
                            walletViewModel.joinContactlessSession(token, profile, card, idPhoto, channel)
                        },
                        onApproveAsReceiver = walletViewModel::approveContactlessAsReceiver,
                        onExecutePayment = walletViewModel::executeContactlessCardPayment,
                        onCancelSession = { sid -> walletViewModel.cancelContactlessSession(sid) },
                        onFetchIdPhoto = walletViewModel::fetchIdPhotoBase64,
                        onSetMasterPassword = walletViewModel::setMasterPaymentPassword,
                        onVerifyMasterPassword = walletViewModel::verifyMasterPaymentPassword,
                        onClose = { subScreen = SubScreen.MyCards },
                    )
                }

                subScreen is SubScreen.MyDigitalId -> {
                    val activePlans = remember(systemSettings) {
                        systemSettings.effectiveRenewalPlans()
                    }
                    MyDigitalIdScreen(
                        digitalIdState = userDigitalIdState,
                        cardsState = userCardsState,
                        renewalPlans = activePlans,
                        hasMasterPassword = hasMasterPassword,
                        biometricEnabled = biometricEnabled,
                        allowBiometricFromPolicy = systemSettings.allowBiometricUnlock,
                        onSetMasterPassword = walletViewModel::setMasterPaymentPassword,
                        onVerifyMasterPassword = walletViewModel::verifyMasterPaymentPassword,
                        onSelfRenew = { id, card, plan ->
                            walletViewModel.selfRenewDigitalId(id, card, plan, profile.displayName)
                        },
                        onFetchPhoto = walletViewModel::fetchIdPhotoBase64,
                        onBack = { subScreen = SubScreen.None },
                    )
                }

                subScreen is SubScreen.MyLands -> {
                    MyLandsScreen(
                        landsState = userLandsState,
                        onOpenLandTransfer = { subScreen = SubScreen.LandTransfer },
                        onBack = { subScreen = SubScreen.None },
                    )
                }

                subScreen is SubScreen.Admin && isAdmin -> {
                    val isArabic = s.language == AppLanguage.AR
                    if (!isAdminUnlocked) {
                        NumericPinPadScreen(
                            isSetupMode = !hasAdminPin,
                            title = if (hasAdminPin) {
                                if (isArabic) "قفل مركز التحكم والإدارة" else "Admin Control Center Lock"
                            } else {
                                if (isArabic) "إنشاء الرقم السري للإدارة" else "Create Admin PIN"
                            },
                            subtitle = if (hasAdminPin) {
                                if (isArabic) "أدخل الرقم السري الخاص بالإدارة للمتابعة" else "Enter your Admin PIN to open the Control Center"
                            } else {
                                if (isArabic) "قم بإنشاء رقم سري (4 إلى 8 أرقام) لحماية مركز التحكم" else "Create a 4–8 digit PIN to protect the Admin Control Center"
                            },
                            onDismiss = { subScreen = SubScreen.None },
                            onSetPin = walletViewModel::setAdminPin,
                            onVerifyPin = walletViewModel::verifyAdminPin,
                            onSuccess = { isAdminUnlocked = true },
                        )
                    } else {
                        val adminViewModel: AdminViewModel = viewModel(
                            key = "admin_$uid",
                            factory = viewModelFactory {
                                initializer {
                                    val app = checkNotNull(this[APPLICATION_KEY])
                                    val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                                    AdminViewModel(
                                        WalletRepository(db),
                                        BankingRepository(db),
                                        LandTradingRepository(db),
                                        FinesRepository(db),
                                    )
                                }
                            },
                        )
                        val allUsers by adminViewModel.allUsersState.collectAsStateWithLifecycle()
                        val allTx by adminViewModel.allTransactionsState.collectAsStateWithLifecycle()
                        val allQ by adminViewModel.allQuestionsState.collectAsStateWithLifecycle()
                        val allCards by adminViewModel.allCardsState.collectAsStateWithLifecycle()
                        val allIds by adminViewModel.allDigitalIdsState.collectAsStateWithLifecycle()
                        val allLands by adminViewModel.allLandsState.collectAsStateWithLifecycle()
                        val allLandRequests by adminViewModel.allLandRequestsState.collectAsStateWithLifecycle()
                        val allFines by adminViewModel.allFinesState.collectAsStateWithLifecycle()
                        val auditLogs by adminViewModel.auditLogsState.collectAsStateWithLifecycle()
                        val adminSystemSettings by adminViewModel.systemSettingsState.collectAsStateWithLifecycle()

                        AdminDashboardScreen(
                            adminUid = uid,
                            usersState = allUsers,
                            transactionsState = allTx,
                            questionsState = allQ,
                            cardsState = allCards,
                            digitalIdsState = allIds,
                            landsState = allLands,
                            landRequests = allLandRequests,
                            finesList = allFines,
                            auditLogsState = auditLogs,
                            systemSettings = adminSystemSettings,
                            onToggleDisableUser = adminViewModel::toggleUserDisabled,
                            onAdjustBalance = adminViewModel::adjustUserBalance,
                            onSaveQuestion = adminViewModel::saveQuestion,
                            onDeleteQuestion = adminViewModel::deleteQuestion,
                            onSeedQuestions = adminViewModel::seedDefaultQuestions,
                            onIssueSingleCard = adminViewModel::issueSingleVirtualCard,
                            onRenewCard = adminViewModel::renewCard,
                            onUpdateCardStatus = adminViewModel::updateCardStatus,
                            onLookupCardsByLastFour = adminViewModel::findCardsByLastFour,
                            onWithdrawCardNoPassword = adminViewModel::withdrawFromCardNoPassword,
                            onDirectBalanceOp = adminViewModel::directBalanceOperation,
                            onIssueDigitalId = adminViewModel::issueDigitalId,
                            onRenewDigitalId = adminViewModel::renewDigitalId,
                            onUpdateDigitalIdPhoto = adminViewModel::updateDigitalIdPhoto,
                            onToggleDigitalIdStatus = adminViewModel::toggleDigitalIdStatus,
                            onEditDigitalId = adminViewModel::editDigitalId,
                            onDeleteDigitalId = adminViewModel::deleteDigitalId,
                            onDeleteCard = adminViewModel::deleteCard,
                            onDeleteLand = adminViewModel::deleteLand,
                            onSyncCardDirectory = adminViewModel::syncCardDirectory,
                            onApproveFine = adminViewModel::approveFine,
                            onRejectFine = adminViewModel::rejectFine,
                            onDeleteFine = adminViewModel::deleteFine,
                            onFetchIdPhoto = adminViewModel::fetchIdPhotoBase64,
                            onFullSystemWipe = adminViewModel::fullSystemWipe,
                            onLoadUserDossier = adminViewModel::loadUserDossierById,
                            onRegisterLand = adminViewModel::registerLand,
                            onSaveSystemSettings = adminViewModel::saveSystemSettings,
                            onSetAdminPin = walletViewModel::setAdminPin,
                            onVerifyAdminPin = walletViewModel::verifyAdminPin,
                            onBack = {
                                isAdminUnlocked = false
                                subScreen = SubScreen.None
                            },
                        )
                    }
                }

                else -> {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val useRail = maxWidth >= 600.dp

                        Scaffold(
                            contentWindowInsets = WindowInsets.safeDrawing,
                            bottomBar = {
                                if (!useRail) {
                                    NavigationBar(
                                        modifier = Modifier.windowInsetsPadding(WindowInsets.navigationBars),
                                    ) {
                                        MainTab.entries.forEach { tab ->
                                            val selected = currentTab == tab
                                            NavigationBarItem(
                                                selected = selected,
                                                onClick = { currentTab = tab },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = tabLabel(tab),
                                                    )
                                                },
                                                label = { Text(tabLabel(tab)) },
                                            )
                                        }
                                    }
                                }
                            },
                            containerColor = MaterialTheme.colorScheme.background,
                        ) { innerPadding ->
                            Row(
                                modifier = Modifier.fillMaxSize().padding(innerPadding),
                            ) {
                                if (useRail) {
                                    NavigationRail {
                                        MainTab.entries.forEach { tab ->
                                            val selected = currentTab == tab
                                            NavigationRailItem(
                                                selected = selected,
                                                onClick = { currentTab = tab },
                                                icon = {
                                                    Icon(
                                                        imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                        contentDescription = tabLabel(tab),
                                                    )
                                                },
                                                label = { Text(tabLabel(tab)) },
                                            )
                                        }
                                    }
                                }

                                Box(
                                    modifier = Modifier.weight(1f).fillMaxSize(),
                                    contentAlignment = Alignment.TopCenter,
                                ) {
                                    Box(modifier = Modifier.fillMaxWidth().widthIn(max = 720.dp)) {
                                        when (currentTab) {
                                            MainTab.HOME -> HomeScreen(
                                                profile = profile,
                                                cardsState = userCardsState,
                                                pendingLandRequestsCount = pendingLandRequestsCount,
                                                unpaidFinesCount = unpaidFinesCount,
                                                pendingBleSyncCount = pendingBleSyncCount,
                                                hasMasterPassword = hasMasterPassword,
                                                biometricEnabled = biometricEnabled,
                                                allowBiometricFromPolicy = systemSettings.allowBiometricUnlock,
                                                isAdmin = isAdmin,
                                                onSetMasterPassword = walletViewModel::setMasterPaymentPassword,
                                                onVerifyMasterPassword = walletViewModel::verifyMasterPaymentPassword,
                                                onToggleLanguage = {
                                                    onToggleLanguage(
                                                        if (appLanguage == AppLanguage.AR) AppLanguage.EN else AppLanguage.AR
                                                    )
                                                },
                                                onSendClick = { subScreen = SubScreen.Send() },
                                                onReceiveClick = { subScreen = SubScreen.Receive },
                                                onBleProximityClick = { subScreen = SubScreen.BleProximity() },
                                                onFinesClick = { subScreen = SubScreen.Fines },
                                                onMyCardsClick = { subScreen = SubScreen.MyCards },
                                                onLandTransferClick = { subScreen = SubScreen.LandTransfer },
                                                onMyDigitalIdClick = { subScreen = SubScreen.MyDigitalId },
                                                onMyLandsClick = { subScreen = SubScreen.MyLands },
                                                onHistoryClick = { currentTab = MainTab.HISTORY },
                                                onUsersClick = { currentTab = MainTab.USERS },
                                                onProfileClick = { currentTab = MainTab.PROFILE },
                                                onAdminClick = {
                                                    isAdminUnlocked = false
                                                    subScreen = SubScreen.Admin
                                                },
                                            )

                                            MainTab.HISTORY -> TransactionsScreen(
                                                currentUserId = uid,
                                                transactionsState = transactionsState,
                                            )

                                            MainTab.USERS -> UsersDirectoryScreen(
                                                currentUserId = uid,
                                                directoryState = directoryState,
                                                onSendToUser = { username ->
                                                    subScreen = SubScreen.Send(
                                                        prefillUsername = username,
                                                        method = TransferMethod.USERNAME,
                                                    )
                                                },
                                            )

                                            MainTab.PROFILE -> ProfileScreen(
                                                profile = profile,
                                                userEmail = userEmail,
                                                isDarkMode = isDarkMode,
                                                appLanguage = appLanguage,
                                                hasMasterPassword = hasMasterPassword,
                                                biometricEnabled = biometricEnabled,
                                                requireReauthForSensitiveOps = requireReauthForSensitiveOps,
                                                isAdmin = isAdmin,
                                                onToggleDarkMode = { enabled ->
                                                    onToggleDarkMode(enabled)
                                                    walletViewModel.syncDarkModeToCloud(enabled)
                                                },
                                                onToggleLanguage = onToggleLanguage,
                                                onToggleBiometric = onToggleBiometric,
                                                onToggleRequireReauth = onToggleRequireReauth,
                                                onSetMasterPassword = walletViewModel::setMasterPaymentPassword,
                                                onVerifyMasterPassword = walletViewModel::verifyMasterPaymentPassword,
                                                onSaveProfile = { name, preset ->
                                                    walletViewModel.updateProfile(profile, name, preset)
                                                },
                                                onUpdateProfilePhoto = walletViewModel::updateProfilePhoto,
                                                onCheckUsername = walletViewModel::checkUsernameAvailability,
                                                onChangeUsername = { newUsername ->
                                                    walletViewModel.changeUsername(profile, newUsername)
                                                },
                                                onOpenMyCards = { subScreen = SubScreen.MyCards },
                                                onOpenMyDigitalId = { subScreen = SubScreen.MyDigitalId },
                                                onOpenMyLands = { subScreen = SubScreen.MyLands },
                                                onOpenAdmin = {
                                                    isAdminUnlocked = false
                                                    subScreen = SubScreen.Admin
                                                },
                                                onSignOut = performSignOut,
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
