package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.AdminAuditLog
import com.example.data.model.CardStatus
import com.example.data.model.DigitalId
import com.example.data.model.IdDurationUnit
import com.example.data.model.IdRenewalPlan
import com.example.data.model.LandRecord
import com.example.data.model.QuizQuestion
import com.example.data.model.SystemSettings
import com.example.data.model.UiState
import com.example.data.model.UserDossier
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.data.model.WalletTransaction
import com.example.data.model.FineRecord
import com.example.data.model.LandTransferRequest
import com.example.data.repository.BankingRepository
import com.example.data.repository.FinesRepository
import com.example.data.repository.LandTradingRepository
import com.example.data.repository.WalletRepository
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

class AdminViewModel(
    private val repository: WalletRepository,
    private val bankingRepository: BankingRepository,
    private val landTradingRepository: LandTradingRepository,
    private val finesRepository: FinesRepository,
) : ViewModel() {

    val allUsersState: StateFlow<UiState<List<UserProfile>>> =
        repository.observeAllUsersAdmin()
            .map<List<UserProfile>, UiState<List<UserProfile>>> { UiState.Success(it) }
            .catch { error -> handleFlowError("users", error) { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val allTransactionsState: StateFlow<UiState<List<WalletTransaction>>> =
        repository.observeAllTransactionsAdmin()
            .map<List<WalletTransaction>, UiState<List<WalletTransaction>>> { UiState.Success(it) }
            .catch { error -> handleFlowError("transactions", error) { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val allQuestionsState: StateFlow<UiState<List<QuizQuestion>>> =
        repository.observeAllQuestionsAdmin()
            .map<List<QuizQuestion>, UiState<List<QuizQuestion>>> { UiState.Success(it) }
            .catch { error -> handleFlowError("questions", error) { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val allCardsState: StateFlow<UiState<List<VirtualCard>>> =
        bankingRepository.observeAllCardsAdmin()
            .map<List<VirtualCard>, UiState<List<VirtualCard>>> { UiState.Success(it) }
            .catch { error -> handleFlowError("cards", error) { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val allDigitalIdsState: StateFlow<UiState<List<DigitalId>>> =
        bankingRepository.observeAllDigitalIdsAdmin()
            .map<List<DigitalId>, UiState<List<DigitalId>>> { UiState.Success(it) }
            .catch { error -> handleFlowError("digital_ids", error) { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val allLandsState: StateFlow<UiState<List<LandRecord>>> =
        bankingRepository.observeAllLandsAdmin()
            .map<List<LandRecord>, UiState<List<LandRecord>>> { UiState.Success(it) }
            .catch { error -> handleFlowError("lands", error) { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val auditLogsState: StateFlow<UiState<List<AdminAuditLog>>> =
        bankingRepository.observeAuditLogsAdmin()
            .map<List<AdminAuditLog>, UiState<List<AdminAuditLog>>> { UiState.Success(it) }
            .catch { error -> handleFlowError("audit_logs", error) { emit(UiState.Error(it)) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), UiState.Loading)

    val allLandRequestsState: StateFlow<List<LandTransferRequest>> =
        landTradingRepository.observeAllRequestsAdmin()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val allFinesState: StateFlow<List<FineRecord>> =
        finesRepository.observeAllFinesAdmin()
            .catch { error -> handleFlowError("fines", error) { emit(emptyList()) } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val systemSettingsState: StateFlow<SystemSettings> =
        bankingRepository.observeSystemSettings()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), SystemSettings())

    // Existing Wallet/Quiz Admin ops
    suspend fun toggleUserDisabled(user: UserProfile, disable: Boolean): Result<Unit> =
        repository.adminToggleUserDisabled(user, disable)

    suspend fun adjustUserBalance(user: UserProfile, delta: Long, reason: String): Result<Unit> =
        repository.adminAdjustBalance(user, delta, reason)

    suspend fun saveQuestion(question: QuizQuestion): Result<Unit> =
        repository.adminSaveQuizQuestion(question)

    suspend fun deleteQuestion(docId: String): Result<Unit> =
        repository.adminDeleteQuizQuestion(docId)

    suspend fun seedDefaultQuestions(): Result<Int> =
        repository.adminSeedDefaultQuestions()

    // V3 Banking / ID / Renewal / Photo Sync / Settings ops
    suspend fun issueSingleVirtualCard(
        targetUser: UserProfile,
        cardholderName: String,
        cardName: String,
        linkedDigitalIdNumber: String,
        initialBalance: Long,
        cardTheme: Int,
        expiryDurationValue: Long?,
        expiryDurationUnit: IdDurationUnit,
    ): Result<String> = bankingRepository.adminIssueSingleVirtualCard(
        targetUser, cardholderName, cardName, linkedDigitalIdNumber, initialBalance, cardTheme, expiryDurationValue, expiryDurationUnit
    )

    suspend fun renewCard(
        card: VirtualCard,
        durationValue: Long,
        durationUnit: IdDurationUnit,
    ): Result<String> = bankingRepository.adminRenewCard(card, durationValue, durationUnit)

    suspend fun withdrawFromCardNoPassword(
        card: VirtualCard,
        amount: Long,
        reason: String,
    ): Result<Long> = bankingRepository.adminWithdrawFromCardNoPassword(card, amount, reason)

    suspend fun updateCardStatus(card: VirtualCard, status: CardStatus, reason: String): Result<Unit> =
        bankingRepository.adminUpdateCardStatus(card, status, reason)

    suspend fun updateCardTheme(card: VirtualCard, theme: Int): Result<Unit> =
        bankingRepository.adminUpdateCardTheme(card, theme)

    suspend fun findCardsByLastFour(lastFour: String): Result<List<VirtualCard>> =
        bankingRepository.adminFindCardsByLastFour(lastFour)

    suspend fun directBalanceOperation(
        targetUser: UserProfile,
        card: VirtualCard?,
        mode: String,
        amount: Long,
        reason: String,
    ): Result<Long> = bankingRepository.adminDirectBalanceOperation(targetUser, card, mode, amount, reason)

    suspend fun issueDigitalId(
        targetUser: UserProfile,
        fullName: String,
        extraDetails: String,
        durationValue: Long,
        durationUnit: IdDurationUnit,
        customFourDigitId: String,
        photoBase64: String?,
    ): Result<DigitalId> = bankingRepository.adminIssueDigitalId(
        targetUser, fullName, extraDetails, durationValue, durationUnit, customFourDigitId, photoBase64
    )

    suspend fun renewDigitalId(
        digitalId: DigitalId,
        durationValue: Long,
        durationUnit: IdDurationUnit,
    ): Result<String> = bankingRepository.adminRenewDigitalId(digitalId, durationValue, durationUnit)

    suspend fun updateDigitalIdPhoto(
        digitalId: DigitalId,
        photoBase64: String,
    ): Result<Unit> = bankingRepository.adminUpdateDigitalIdPhoto(digitalId, photoBase64)

    suspend fun toggleDigitalIdStatus(digitalId: DigitalId, suspend: Boolean): Result<Unit> =
        bankingRepository.adminToggleDigitalIdStatus(digitalId, suspend)

    suspend fun editDigitalId(
        digitalId: DigitalId,
        fullName: String,
        extraDetails: String,
        status: String,
        newPhotoBase64: String?,
        removePhoto: Boolean,
    ): Result<Unit> = bankingRepository.adminEditDigitalId(
        digitalId, fullName, extraDetails, status, newPhotoBase64, removePhoto
    )

    suspend fun deleteDigitalId(digitalId: DigitalId): Result<Unit> =
        bankingRepository.adminDeleteDigitalId(digitalId)

    suspend fun deleteCard(card: VirtualCard): Result<Unit> =
        bankingRepository.adminDeleteCard(card)

    suspend fun deleteLand(land: LandRecord): Result<Unit> =
        bankingRepository.adminDeleteLand(land)

    suspend fun fullSystemWipe(
        wipeIds: Boolean,
        wipeCards: Boolean,
        wipeLands: Boolean,
        wipeTransactions: Boolean,
        wipeSessions: Boolean,
        wipeAuditLogs: Boolean,
        resetBalancesAndQuiz: Boolean,
    ): Result<Int> = bankingRepository.adminFullSystemWipe(
        wipeIds = wipeIds,
        wipeCards = wipeCards,
        wipeLands = wipeLands,
        wipeTransactions = wipeTransactions,
        wipeSessions = wipeSessions,
        wipeAuditLogs = wipeAuditLogs,
        resetBalancesAndQuiz = resetBalancesAndQuiz,
    )

    suspend fun fetchIdPhotoBase64(idNumber: String): String? =
        bankingRepository.fetchIdPhotoBase64(idNumber)

    suspend fun loadUserDossierById(idNumber: String): Result<UserDossier?> =
        bankingRepository.adminLoadUserDossierById(idNumber)

    suspend fun approveFine(
        fine: FineRecord,
        hourlyPenalty: Long,
        adminNote: String = "",
    ): Result<Unit> = finesRepository.adminApproveFine(fine, hourlyPenalty, adminNote)

    suspend fun rejectFine(
        fine: FineRecord,
        reason: String,
    ): Result<Unit> = finesRepository.adminRejectFine(fine, reason)

    suspend fun deleteFine(fine: FineRecord): Result<Unit> =
        finesRepository.adminDeleteFine(fine)

    suspend fun syncCardDirectory(): Result<Int> =
        bankingRepository.adminSyncCardDirectory()

    suspend fun saveSystemSettings(
        requireReauthForSensitiveOps: Boolean,
        allowBiometricUnlock: Boolean,
        contactlessMaxAmount: Long,
        fineHourlyPenalty: Long,
        noticeAr: String,
        noticeEn: String,
        idRenewalPlans: List<IdRenewalPlan>,
    ): Result<Unit> = bankingRepository.adminSaveSystemSettings(
        requireReauthForSensitiveOps = requireReauthForSensitiveOps,
        allowBiometricUnlock = allowBiometricUnlock,
        contactlessMaxAmount = contactlessMaxAmount,
        noticeAr = noticeAr,
        noticeEn = noticeEn,
        idRenewalPlans = idRenewalPlans,
        saveRenewalPlans = true,
        fineHourlyPenalty = fineHourlyPenalty,
    )

    suspend fun registerLand(
        digitalId: DigitalId,
        landNumber: String,
        parcelName: String,
        location: String,
        price: Long,
        amountPaid: Long,
        sourceCard: VirtualCard?,
        recipientEntity: String,
        notes: String,
        initialStatus: String = "OWNED",
        isRentable: Boolean = false,
        rentalRate: Long = 0L,
        rentalUnit: String = "DAYS",
    ): Result<LandRecord> = bankingRepository.adminRegisterLand(
        digitalId, landNumber, parcelName, location, price, amountPaid, sourceCard, recipientEntity, notes, initialStatus, isRentable, rentalRate, rentalUnit
    )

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
        Log.w(TAG, "Admin $tag error", root)
        emitError(root.message ?: "Error loading $tag")
    }

    private companion object {
        const val TAG = "AdminVM"
    }
}
