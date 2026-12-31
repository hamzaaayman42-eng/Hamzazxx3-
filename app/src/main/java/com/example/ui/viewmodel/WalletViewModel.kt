package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.ContactlessSession
import com.example.data.model.DigitalId
import com.example.data.model.IdRenewalPlan
import com.example.data.model.IdSelfRenewalResult
import com.example.data.model.LandRecord
import com.example.data.model.ProximitySession
import com.example.data.model.QuizQuestion
import com.example.data.model.QuizResultSummary
import com.example.data.model.SystemSettings
import com.example.data.model.TransferMethod
import com.example.data.model.UiState
import com.example.data.model.UserProfile
import com.example.data.model.UsernameEntry
import com.example.data.model.VirtualCard
import com.example.data.model.WalletTransaction
import com.example.data.model.IdDirectoryEntry
import com.example.data.model.LandTransferRequest
import com.example.data.model.LandTransferStatus
import com.example.data.model.CardDirectoryEntry
import com.example.data.model.FineRecord
import com.example.data.model.FineStatus
import com.example.data.model.RentalUnit
import com.example.data.repository.BankingRepository
import com.example.data.repository.BleCommitOutcome
import com.example.data.repository.BleTransferRepository
import com.example.data.repository.ContactlessRepository
import com.example.data.repository.DirectRecipientResult
import com.example.data.repository.DirectTransferRepository
import com.example.data.repository.FinesRepository
import com.example.data.repository.LandTradingRepository
import com.example.data.repository.WalletRepository
import com.example.data.storage.OfflineBleTransferQueue
import com.example.proximity.BleSyncState
import com.example.proximity.BleTransferReceipt
import com.example.proximity.NetworkConnectivityObserver
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class WalletViewModel(
    private val repository: WalletRepository,
    private val bankingRepository: BankingRepository,
    private val contactlessRepository: ContactlessRepository,
    private val landTradingRepository: LandTradingRepository,
    private val bleTransferRepository: BleTransferRepository,
    private val finesRepository: FinesRepository,
    private val directTransferRepository: DirectTransferRepository,
    private val offlineBleQueue: OfflineBleTransferQueue,
    private val networkObserver: NetworkConnectivityObserver,
    val currentUserId: String,
) : ViewModel() {

    val profileState: StateFlow<UiState<UserProfile?>> = repository.observeUserProfile(currentUserId)
        .map<UserProfile?, UiState<UserProfile?>> { UiState.Success(it) }
        .catch { error ->
            handleFlowError("profile", error) { emit(UiState.Error(it)) }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val transactionsState: StateFlow<UiState<List<WalletTransaction>>> =
        repository.observeUserTransactions(currentUserId)
            .map<List<WalletTransaction>, UiState<List<WalletTransaction>>> { UiState.Success(it) }
            .catch { error ->
                handleFlowError("transactions", error) { emit(UiState.Error(it)) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val directoryState: StateFlow<UiState<List<UsernameEntry>>> =
        repository.observeActiveDirectory()
            .map<List<UsernameEntry>, UiState<List<UsernameEntry>>> { UiState.Success(it) }
            .catch { error ->
                handleFlowError("directory", error) { emit(UiState.Error(it)) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val userCardsState: StateFlow<UiState<List<VirtualCard>>> =
        bankingRepository.observeUserCards(currentUserId)
            .map<List<VirtualCard>, UiState<List<VirtualCard>>> { UiState.Success(it) }
            .catch { error ->
                handleFlowError("cards", error) { emit(UiState.Error(it)) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val userDigitalIdState: StateFlow<UiState<DigitalId?>> =
        bankingRepository.observeUserDigitalId(currentUserId)
            .map<DigitalId?, UiState<DigitalId?>> { UiState.Success(it) }
            .catch { error ->
                handleFlowError("digital_id", error) { emit(UiState.Error(it)) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val userLandsState: StateFlow<UiState<List<LandRecord>>> =
        bankingRepository.observeUserLands(currentUserId)
            .map<List<LandRecord>, UiState<List<LandRecord>>> { UiState.Success(it) }
            .catch { error ->
                handleFlowError("lands", error) { emit(UiState.Error(it)) }
            }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), UiState.Loading)

    val systemSettingsState: StateFlow<SystemSettings> =
        bankingRepository.observeSystemSettings()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), SystemSettings())

    val incomingLandRequestsState: StateFlow<List<LandTransferRequest>> =
        landTradingRepository.observeIncomingRequests(currentUserId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val outgoingLandRequestsState: StateFlow<List<LandTransferRequest>> =
        landTradingRepository.observeOutgoingRequests(currentUserId)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val myReceivedFinesState: StateFlow<List<FineRecord>> =
        finesRepository.observeMyReceivedFines(currentUserId)
            .catch { error -> handleFlowError("received_fines", error) { emit(emptyList()) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val mySubmittedFinesState: StateFlow<List<FineRecord>> =
        finesRepository.observeMySubmittedFines(currentUserId)
            .catch { error -> handleFlowError("submitted_fines", error) { emit(emptyList()) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val unpaidFinesCount: StateFlow<Int> =
        myReceivedFinesState.map { list ->
            list.count { it.parsedStatus == FineStatus.APPROVED }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    private val _isAdmin = MutableStateFlow(repository.isCurrentUserAdminByEmail())
    val isAdmin: StateFlow<Boolean> = _isAdmin.asStateFlow()

    private val _hasMasterPaymentPassword = MutableStateFlow(false)
    val hasMasterPaymentPassword: StateFlow<Boolean> = _hasMasterPaymentPassword.asStateFlow()

    private val _hasAdminPin = MutableStateFlow(false)
    val hasAdminPin: StateFlow<Boolean> = _hasAdminPin.asStateFlow()

    private val _quizQuestions = MutableStateFlow<List<QuizQuestion>>(emptyList())
    val quizQuestions: StateFlow<List<QuizQuestion>> = _quizQuestions.asStateFlow()

    private val _quizLoading = MutableStateFlow(false)
    val quizLoading: StateFlow<Boolean> = _quizLoading.asStateFlow()

    private val _quizResult = MutableStateFlow<QuizResultSummary?>(null)
    val quizResult: StateFlow<QuizResultSummary?> = _quizResult.asStateFlow()

    val bleQueueState: StateFlow<List<BleTransferReceipt>> =
        offlineBleQueue.observeQueue()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), emptyList())

    val pendingBleSyncCount: StateFlow<Int> =
        bleQueueState.map { list ->
            list.count { it.syncState == BleSyncState.QUEUED_OFFLINE && it.senderId == currentUserId }
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), 0)

    val isOnlineState: StateFlow<Boolean> =
        networkObserver.observeNetworkAvailability()
            .stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                networkObserver.isNetworkAvailable(),
            )

    private val bleFlushMutex = Mutex()

    init {
        viewModelScope.launch {
            val adminFlag = repository.checkIsAdmin(currentUserId)
            _isAdmin.value = adminFlag
            _hasMasterPaymentPassword.value = bankingRepository.hasMasterPaymentPassword(currentUserId)
            if (adminFlag) {
                _hasAdminPin.value = bankingRepository.hasAdminPin(currentUserId)
            }
        }
        viewModelScope.launch {
            networkObserver.observeNetworkAvailability().collect { online ->
                if (online) {
                    flushPendingBleQueue()
                }
            }
        }
    }

    fun loadQuizQuestionsIfNeeded() {
        if (_quizQuestions.value.isNotEmpty() || _quizLoading.value) return
        viewModelScope.launch {
            _quizLoading.value = true
            _quizQuestions.value = repository.fetchQuizQuestions()
            _quizLoading.value = false
        }
    }

    suspend fun refreshMasterPaymentPasswordStatus(): Boolean {
        val exists = bankingRepository.hasMasterPaymentPassword(currentUserId)
        _hasMasterPaymentPassword.value = exists
        return exists
    }

    suspend fun setMasterPaymentPassword(password: String): Result<Unit> {
        val res = bankingRepository.setMasterPaymentPassword(password)
        if (res.isSuccess) _hasMasterPaymentPassword.value = true
        return res
    }

    suspend fun verifyMasterPaymentPassword(password: String): Result<Boolean> =
        bankingRepository.verifyMasterPaymentPassword(password)

    suspend fun refreshAdminPinStatus(): Boolean {
        val exists = bankingRepository.hasAdminPin(currentUserId)
        _hasAdminPin.value = exists
        return exists
    }

    suspend fun setAdminPin(pin: String): Result<Unit> {
        val res = bankingRepository.setAdminPin(pin)
        if (res.isSuccess) _hasAdminPin.value = true
        return res
    }

    suspend fun verifyAdminPin(pin: String): Result<Boolean> =
        bankingRepository.verifyAdminPin(pin)

    suspend fun fetchIdPhotoBase64(idNumber: String): String? =
        bankingRepository.fetchIdPhotoBase64(idNumber)

    suspend fun selfRenewDigitalId(
        digitalId: DigitalId,
        card: VirtualCard,
        plan: IdRenewalPlan,
        ownerName: String,
    ): Result<IdSelfRenewalResult> =
        bankingRepository.selfRenewDigitalId(digitalId, card, plan, ownerName)

    suspend fun checkUsernameAvailability(username: String): Result<Boolean> =
        repository.isUsernameAvailable(username)

    suspend fun registerAccount(
        username: String,
        displayName: String,
        avatarPreset: Int,
        darkModeEnabled: Boolean,
    ): Result<UserProfile> = repository.registerAccount(username, displayName, avatarPreset, darkModeEnabled)

    suspend fun submitQuizReward(profile: UserProfile, score: Int): Result<QuizResultSummary> {
        val result = repository.submitQuizReward(profile, score)
        result.onSuccess { _quizResult.value = it }
        return result
    }

    fun clearQuizResult() {
        _quizResult.value = null
    }

    suspend fun lookupRecipient(username: String): Result<UsernameEntry?> =
        repository.lookupRecipientByUsername(username)

    suspend fun lookupDirectRecipient(query: String): Result<DirectRecipientResult?> =
        directTransferRepository.lookupRecipient(query)

    suspend fun executeDirectTransfer(
        transferId: String,
        senderProfile: UserProfile,
        senderCard: VirtualCard?,
        recipient: DirectRecipientResult,
        recipientCard: CardDirectoryEntry?,
        amount: Long,
        note: String,
    ): Result<WalletTransaction> = directTransferRepository.executeDirectTransfer(
        transferId = transferId,
        senderProfile = senderProfile,
        senderCard = senderCard,
        recipient = recipient,
        recipientCard = recipientCard,
        amount = amount,
        note = note,
    )

    suspend fun submitFine(
        reporterProfile: UserProfile,
        defendantUid: String,
        defendantUsername: String,
        defendantName: String,
        defendantIdNumber: String,
        baseAmount: Long,
        description: String,
    ): Result<FineRecord> = finesRepository.submitFine(
        reporterProfile = reporterProfile,
        defendantUid = defendantUid,
        defendantUsername = defendantUsername,
        defendantName = defendantName,
        defendantIdNumber = defendantIdNumber,
        baseAmount = baseAmount,
        description = description,
    )

    suspend fun payFine(
        fine: FineRecord,
        payerProfile: UserProfile,
        card: VirtualCard?,
    ): Result<Long> = finesRepository.payFineAtomically(fine, payerProfile, card)

    suspend fun executeTransfer(
        transferId: String,
        recipientUsername: String,
        amount: Long,
        method: TransferMethod,
        note: String,
    ): Result<WalletTransaction> =
        repository.executeTransfer(transferId, recipientUsername, amount, method, note)

    suspend fun updateProfile(
        profile: UserProfile,
        displayName: String,
        avatarPreset: Int,
    ): Result<Unit> = repository.updateProfileDetails(profile, displayName, avatarPreset)

    suspend fun updateProfilePhoto(avatarBase64: String?): Result<Unit> =
        repository.updateProfilePhoto(avatarBase64)

    suspend fun changeUsername(
        profile: UserProfile,
        rawNewUsername: String,
    ): Result<String> = repository.changeUsername(profile, rawNewUsername)

    fun syncDarkModeToCloud(enabled: Boolean) {
        viewModelScope.launch {
            repository.updateDarkModePreference(enabled)
        }
    }

    suspend fun publishProximitySession(
        code: String,
        profile: UserProfile,
        requestedAmount: Long,
        active: Boolean = true,
    ): Result<ProximitySession> =
        repository.createOrUpdateProximitySession(code, profile, requestedAmount, active)

    suspend fun lookupProximitySession(code: String): Result<ProximitySession?> =
        repository.lookupProximitySession(code)

    // Contactless card-to-card dual-device handshake
    suspend fun createContactlessWaitingSession(
        receiverProfile: UserProfile,
        receiverCard: VirtualCard,
        amount: Long,
        channel: String,
    ): Result<ContactlessSession> =
        contactlessRepository.createWaitingSession(receiverProfile, receiverCard, amount, channel)

    fun observeContactlessSession(sessionId: String): kotlinx.coroutines.flow.Flow<ContactlessSession?> =
        contactlessRepository.observeSession(sessionId)

    suspend fun joinContactlessSession(
        token: String,
        senderProfile: UserProfile,
        senderCard: VirtualCard,
        senderIdPhotoBase64: String?,
        channel: String,
    ): Result<ContactlessSession> =
        contactlessRepository.joinSessionAsSender(token, senderProfile, senderCard, senderIdPhotoBase64, channel)

    suspend fun approveContactlessAsReceiver(sessionId: String): Result<Unit> =
        contactlessRepository.approveAsReceiver(sessionId)

    suspend fun executeContactlessCardPayment(session: ContactlessSession): Result<String> =
        contactlessRepository.executeAtomicCardPayment(session)

    suspend fun cancelContactlessSession(sessionId: String): Result<Unit> =
        contactlessRepository.cancelSession(sessionId)

    // P2P Land Trading
    suspend fun lookupBuyerByFourDigitId(idNumber: String): Result<IdDirectoryEntry?> =
        landTradingRepository.lookupBuyerByFourDigitId(idNumber)

    suspend fun createLandSaleRequest(
        land: LandRecord,
        sellerProfile: UserProfile,
        sellerIdNumber: String,
        sellerPayoutCard: VirtualCard?,
        buyerEntry: IdDirectoryEntry,
        salePrice: Long,
    ): Result<LandTransferRequest> = landTradingRepository.createSaleRequest(
        land, sellerProfile, sellerIdNumber, sellerPayoutCard, buyerEntry, salePrice
    )

    suspend fun cancelOrRejectLandRequest(
        request: LandTransferRequest,
        newStatus: LandTransferStatus,
    ): Result<Unit> = landTradingRepository.cancelOrRejectRequest(request, newStatus)

    suspend fun executeAtomicLandPurchase(
        request: LandTransferRequest,
        buyerProfile: UserProfile,
        buyerIdNumber: String,
        buyerPaymentCard: VirtualCard?,
    ): Result<Unit> = landTradingRepository.executeAtomicLandPurchase(
        request, buyerProfile, buyerIdNumber, buyerPaymentCard
    )

    suspend fun createLandRentalRequest(
        land: LandRecord,
        ownerProfile: UserProfile,
        ownerIdNumber: String,
        ownerPayoutCard: VirtualCard?,
        tenantEntry: IdDirectoryEntry,
        rentalUnit: RentalUnit,
        ratePerUnit: Long,
        durationCount: Long,
    ): Result<LandTransferRequest> = landTradingRepository.createRentalRequest(
        land, ownerProfile, ownerIdNumber, ownerPayoutCard, tenantEntry, rentalUnit, ratePerUnit, durationCount
    )

    suspend fun executeAtomicLandRental(
        request: LandTransferRequest,
        tenantProfile: UserProfile,
        tenantPaymentCard: VirtualCard?,
    ): Result<Unit> = landTradingRepository.executeAtomicLandRental(
        request, tenantProfile, tenantPaymentCard
    )

    // Automatic BLE proximity transfers (offline queue + idempotent sync)
    suspend fun submitBleProximityTransfer(receipt: BleTransferReceipt): BleTransferReceipt {
        // Persist first as QUEUED_OFFLINE so a sudden kill/drop never loses the receipt
        val queued = receipt.copy(syncState = BleSyncState.QUEUED_OFFLINE, errorMessage = "")
        offlineBleQueue.enqueue(queued)

        if (!networkObserver.isNetworkAvailable()) {
            return queued
        }
        val commit = bleTransferRepository.commitReceipt(queued)
        return when (commit.outcome) {
            BleCommitOutcome.SYNCED,
            BleCommitOutcome.ALREADY_SYNCED,
            -> {
                offlineBleQueue.markSynced(queued.transferId)
                queued.copy(syncState = BleSyncState.SYNCED)
            }
            BleCommitOutcome.RETRY_OFFLINE -> {
                queued
            }
            BleCommitOutcome.FAILED_PERMANENT -> {
                offlineBleQueue.markFailed(queued.transferId, commit.errorCode)
                queued.copy(syncState = BleSyncState.FAILED, errorMessage = commit.errorCode)
            }
        }
    }

    fun flushPendingBleQueue() {
        viewModelScope.launch {
            bleFlushMutex.withLock {
                if (!networkObserver.isNetworkAvailable()) return@withLock
                val pending = offlineBleQueue.getPending().filter { it.senderId == currentUserId }
                for (item in pending) {
                    val result = bleTransferRepository.commitReceipt(item)
                    when (result.outcome) {
                        BleCommitOutcome.SYNCED,
                        BleCommitOutcome.ALREADY_SYNCED,
                        -> offlineBleQueue.markSynced(item.transferId)
                        BleCommitOutcome.FAILED_PERMANENT ->
                            offlineBleQueue.markFailed(item.transferId, result.errorCode)
                        BleCommitOutcome.RETRY_OFFLINE -> break
                    }
                }
            }
        }
    }

    suspend fun removeBleQueueItem(transferId: String) {
        offlineBleQueue.remove(transferId)
    }

    private suspend fun handleFlowError(
        tag: String,
        error: Throwable,
        emitError: suspend (String) -> Unit,
    ) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) throw error
        val root = fsError ?: error
        Log.w(TAG, "Error observing $tag", root)
        emitError(root.message ?: "Error loading $tag")
    }

    private companion object {
        const val TAG = "WalletVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
