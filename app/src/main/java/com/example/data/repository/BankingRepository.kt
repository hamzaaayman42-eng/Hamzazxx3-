package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.localization.formatDateWestern
import com.example.data.model.AdminAuditLog
import com.example.data.model.AuditActionType
import com.example.data.model.BOOTSTRAPPED_ADMIN_NAME
import com.example.data.model.CardStatus
import com.example.data.model.DigitalId
import com.example.data.model.IdDurationUnit
import com.example.data.model.IdRenewalPlan
import com.example.data.model.IdSelfRenewalResult
import com.example.data.model.LandRecord
import com.example.data.model.SystemSettings
import com.example.data.model.UserDossier
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.data.model.WalletTransaction
import com.example.data.model.computeExpiryDate
import com.example.data.model.computeStackedExpiryDate
import com.example.data.model.isValidFourDigitIdFormat
import com.example.data.security.PasswordHasher
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import java.util.Date
import java.util.UUID

/**
 * Handles virtual banking cards, dual salted PBKDF2 passwords, unique 4-digit Digital IDs,
 * compressed ID photos, atomic virtual Land Registration, and immutable admin audit logs.
 */
class BankingRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val random = SecureRandom()

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Please sign in first.")

    private fun adminLabel(): String =
        auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: BOOTSTRAPPED_ADMIN_NAME

    // ---------------- MASTER PAYMENT PASSWORD (USER-OWNED) ----------------

    suspend fun hasMasterPaymentPassword(userId: String): Boolean = try {
        db.collection("payment_secrets").document(userId).get().await().exists()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    suspend fun setMasterPaymentPassword(password: String): Result<Unit> {
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val clean = password.trim()
        if (clean.length < 4) {
            return Result.failure(IllegalArgumentException("Password must be at least 4 characters"))
        }
        return try {
            val hashed = PasswordHasher.hash(clean)
            val ref = db.collection("payment_secrets").document(uid)
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "passwordSalt" to hashed.saltBase64,
                        "passwordHash" to hashed.hashBase64,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "passwordSalt" to hashed.saltBase64,
                        "passwordHash" to hashed.hashBase64,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "payment_secrets/$uid")
            Result.failure(e)
        }
    }

    suspend fun verifyMasterPaymentPassword(password: String): Result<Boolean> {
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val snap = db.collection("payment_secrets").document(uid).get().await()
            if (!snap.exists()) return Result.success(false)
            val salt = snap.getString("passwordSalt").orEmpty()
            val hash = snap.getString("passwordHash").orEmpty()
            Result.success(PasswordHasher.verify(password.trim(), salt, hash))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "payment_secrets/$uid")
            Result.failure(e)
        }
    }

    // ---------------- ADMIN CONTROL CENTER PIN (ADMIN-ONLY HASH) ----------------

    suspend fun hasAdminPin(userId: String): Boolean = try {
        db.collection("admin_secrets").document(userId).get().await().exists()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        false
    }

    suspend fun setAdminPin(pin: String): Result<Unit> {
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val clean = pin.trim()
        if (clean.length < 4) {
            return Result.failure(IllegalArgumentException("PIN must be at least 4 digits"))
        }
        return try {
            val hashed = PasswordHasher.hash(clean)
            val ref = db.collection("admin_secrets").document(uid)
            val existing = ref.get().await()
            if (existing.exists()) {
                ref.update(
                    mapOf(
                        "passwordSalt" to hashed.saltBase64,
                        "passwordHash" to hashed.hashBase64,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "passwordSalt" to hashed.saltBase64,
                        "passwordHash" to hashed.hashBase64,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "admin_secrets/$uid")
            Result.failure(e)
        }
    }

    suspend fun verifyAdminPin(pin: String): Result<Boolean> {
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val snap = db.collection("admin_secrets").document(uid).get().await()
            if (!snap.exists()) return Result.success(false)
            val salt = snap.getString("passwordSalt").orEmpty()
            val hash = snap.getString("passwordHash").orEmpty()
            Result.success(PasswordHasher.verify(pin.trim(), salt, hash))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "admin_secrets/$uid")
            Result.failure(e)
        }
    }

    // ---------------- OBSERVE USER ASSETS ----------------

    fun observeUserCards(userId: String): Flow<List<VirtualCard>> =
        db.collection("virtual_cards")
            .whereEqualTo("ownerId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(VirtualCard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logIfStillSignedIn(error, OperationType.LIST, "virtual_cards", userId)
                throw error
            }

    fun observeUserDigitalId(userId: String): Flow<DigitalId?> =
        db.collection("digital_ids")
            .whereEqualTo("userId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(DigitalId::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.issuedAt ?: it.createdAt ?: Timestamp(0, 0) }
                    .firstOrNull()
            }
            .catch { error ->
                logIfStillSignedIn(error, OperationType.LIST, "digital_ids", userId)
                throw error
            }

    suspend fun fetchIdPhotoBase64(idNumber: String): String? {
        if (!isValidFourDigitIdFormat(idNumber)) return null
        return try {
            val snap = db.collection("id_photos").document(idNumber).get().await()
            if (snap.exists()) snap.getString("imageBase64") else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }

    fun observeUserLands(userId: String): Flow<List<LandRecord>> =
        db.collection("land_records")
            .whereEqualTo("ownerId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(LandRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logIfStillSignedIn(error, OperationType.LIST, "land_records", userId)
                throw error
            }

    // ---------------- ADMIN OBSERVERS ----------------

    fun observeAllCardsAdmin(): Flow<List<VirtualCard>> =
        db.collection("virtual_cards")
            .snapshots()
            .map { snap ->
                snap.toObjects(VirtualCard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                auth.currentUser?.uid?.let { logIfStillSignedIn(error, OperationType.LIST, "virtual_cards", it) }
                throw error
            }

    fun observeAllDigitalIdsAdmin(): Flow<List<DigitalId>> =
        db.collection("digital_ids")
            .snapshots()
            .map { snap ->
                snap.toObjects(DigitalId::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.issuedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                auth.currentUser?.uid?.let { logIfStillSignedIn(error, OperationType.LIST, "digital_ids", it) }
                throw error
            }

    fun observeAllLandsAdmin(): Flow<List<LandRecord>> =
        db.collection("land_records")
            .snapshots()
            .map { snap ->
                snap.toObjects(LandRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                auth.currentUser?.uid?.let { logIfStillSignedIn(error, OperationType.LIST, "land_records", it) }
                throw error
            }

    fun observeAuditLogsAdmin(): Flow<List<AdminAuditLog>> =
        db.collection("admin_audit_logs")
            .snapshots()
            .map { snap ->
                snap.toObjects(AdminAuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                auth.currentUser?.uid?.let { logIfStillSignedIn(error, OperationType.LIST, "admin_audit_logs", it) }
                throw error
            }

    // ---------------- ADMIN: ISSUE & MANAGE VIRTUAL CARDS (V3: STRICTLY 1 CARD + VERIFIED ID) ----------------

    suspend fun adminIssueSingleVirtualCard(
        targetUser: UserProfile,
        cardholderName: String,
        cardName: String,
        linkedDigitalIdNumber: String,
        initialBalance: Long,
        cardTheme: Int,
        expiryDurationValue: Long?,
        expiryDurationUnit: IdDurationUnit,
    ): Result<String> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanId = linkedDigitalIdNumber.trim()
        if (!isValidFourDigitIdFormat(cleanId)) {
            return Result.failure(IllegalArgumentException("ACTIVE_ID_REQUIRED"))
        }
        val cleanCardName = cardName.trim().take(60)
        if (cleanCardName.isBlank()) {
            return Result.failure(IllegalArgumentException("Card name is required"))
        }
        val cleanHolder = cardholderName.trim().ifBlank { targetUser.displayName }.take(60)
        val safeBalance = initialBalance.coerceIn(0L, 100_000_000L)
        val safeTheme = cardTheme.coerceIn(0, 4)

        return try {
            val idSnap = db.collection("digital_ids").document(cleanId).get().await()
            if (!idSnap.exists()) {
                return Result.failure(IllegalArgumentException("ACTIVE_ID_REQUIRED"))
            }
            val digitalId = idSnap.toObject(DigitalId::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            if (digitalId == null || digitalId.userId != targetUser.effectiveUid || !digitalId.isCurrentlyActive()) {
                return Result.failure(IllegalArgumentException("ACTIVE_ID_REQUIRED"))
            }

            val nowMillis = System.currentTimeMillis()
            val issuedDate = Date(nowMillis)
            val issuedTs = Timestamp(issuedDate)
            val issuedLabel = formatDateWestern(issuedDate)
            val expiresDate = if (expiryDurationValue != null && expiryDurationValue > 0L) {
                computeExpiryDate(nowMillis, expiryDurationValue, expiryDurationUnit)
            } else {
                computeExpiryDate(nowMillis, 365L, IdDurationUnit.DAYS)
            }
            val expiresTs = Timestamp(expiresDate)
            val expiryLabel = formatDateWestern(expiresDate)

            val cardId = "card_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val lastFour = "%04d".format(java.util.Locale.US, random.nextInt(10000))
            val maskedNumber = "•••• •••• •••• $lastFour"
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"

            val cardMap = mapOf<String, Any>(
                "ownerId" to targetUser.effectiveUid,
                "ownerUsername" to targetUser.username,
                "ownerName" to cleanHolder,
                "cardName" to cleanCardName,
                "linkedIdNumber" to cleanId,
                "maskedNumber" to maskedNumber,
                "lastFour" to lastFour,
                "cardTheme" to safeTheme,
                "balance" to safeBalance,
                "status" to CardStatus.ACTIVE.name,
                "issuedDateLabel" to issuedLabel,
                "expiryDateLabel" to expiryLabel,
                "issuedAt" to issuedTs,
                "expiresAt" to expiresTs,
                "renewalHistory" to emptyList<Map<String, Any>>(),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            val logMap = buildMap<String, Any> {
                put("adminId", adminId)
                put("adminName", adminLabel())
                put("actionType", AuditActionType.ISSUE_CARD.name)
                put("targetUserId", targetUser.effectiveUid)
                put("targetIdNumber", cleanId)
                put("targetLabel", "$cleanCardName •••• $lastFour")
                if (safeBalance > 0L) put("amount", safeBalance)
                put("reason", "Issued single card '$cleanCardName' (ID $cleanId) for @${targetUser.username}")
                put("createdAt", FieldValue.serverTimestamp())
            }
            val dirMap = buildMap<String, Any> {
                put("cardId", cardId)
                put("ownerId", targetUser.effectiveUid)
                put("ownerUsername", targetUser.username)
                put("ownerIdNumber", cleanId)
                put("cardName", cleanCardName)
                put("lastFour", lastFour)
                put("cardTheme", safeTheme)
                put("active", true)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            val batch = db.batch()
            batch.set(db.collection("virtual_cards").document(cardId), cardMap)
            batch.set(db.collection("card_directory").document(cardId), dirMap)
            batch.set(db.collection("admin_audit_logs").document(logId), logMap)
            batch.commit().await()
            Result.success(lastFour)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "virtual_cards")
            Result.failure(e)
        }
    }

    suspend fun adminRenewCard(
        card: VirtualCard,
        durationValue: Long,
        durationUnit: IdDurationUnit,
    ): Result<String> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val safeDuration = durationValue.coerceIn(1L, 36_500L)
        val nowMillis = System.currentTimeMillis()
        val nowDate = Date(nowMillis)
        val newExpiry = computeExpiryDate(nowMillis, safeDuration, durationUnit)
        val newExpiryLabel = formatDateWestern(newExpiry)
        val renewedAtLabel = formatDateWestern(nowDate, "dd/MM/yyyy HH:mm")
        val entry = mapOf<String, Any>(
            "renewedAtLabel" to renewedAtLabel,
            "newExpiryLabel" to newExpiryLabel,
            "duration" to "$safeDuration ${durationUnit.name}",
            "adminName" to adminLabel(),
        )
        val updatedHistory = (card.renewalHistory + entry).takeLast(50)
        return try {
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val batch = db.batch()
            batch.update(
                db.collection("virtual_cards").document(card.docId),
                mapOf(
                    "status" to CardStatus.ACTIVE.name,
                    "expiresAt" to Timestamp(newExpiry),
                    "expiryDateLabel" to newExpiryLabel,
                    "renewalHistory" to updatedHistory,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                db.collection("card_directory").document(card.docId),
                cardDirectoryMap(card, active = true),
            )
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.RENEW_CARD.name,
                    "targetUserId" to card.ownerId,
                    "targetIdNumber" to card.linkedIdNumber,
                    "targetLabel" to "${card.cardName.ifBlank { "Card" }} •••• ${card.lastFour}",
                    "reason" to "Renewed card in place until $newExpiryLabel (auto-reactivated)",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(newExpiryLabel)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "virtual_cards/${card.docId}")
            Result.failure(e)
        }
    }

    suspend fun adminWithdrawFromCardNoPassword(
        card: VirtualCard,
        amount: Long,
        reason: String,
    ): Result<Long> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (amount <= 0L || amount > 100_000_000L) {
            return Result.failure(IllegalArgumentException("Invalid withdrawal amount"))
        }
        val cleanReason = reason.trim().ifBlank { "Admin virtual card withdrawal" }.take(200)
        return try {
            if (card.parsedStatus != CardStatus.ACTIVE) {
                return Result.failure(IllegalStateException("Card is not active"))
            }
            val txId = "wd_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val cardRef = db.collection("virtual_cards").document(card.docId)
            val txRef = db.collection("transactions").document(txId)
            val logRef = db.collection("admin_audit_logs").document(logId)

            val newBalance = db.runTransaction { tx ->
                val snap = tx.get(cardRef)
                val status = snap.getString("status").orEmpty()
                if (status != CardStatus.ACTIVE.name) throw IllegalStateException("Card is not active")
                val currentBal = snap.getLong("balance") ?: 0L
                if (amount > currentBal) throw IllegalArgumentException("INSUFFICIENT_BALANCE")
                val updated = currentBal - amount
                tx.update(
                    cardRef,
                    mapOf(
                        "balance" to updated,
                        "lastTxId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.set(
                    txRef,
                    buildMap<String, Any> {
                        put("senderId", adminId)
                        put("recipientId", card.ownerId)
                        put("senderUsername", "admin")
                        put("recipientUsername", card.ownerUsername)
                        put("senderName", adminLabel())
                        put("recipientName", card.ownerName)
                        put("amount", -amount)
                        put("type", "CARD_WITHDRAW")
                        put("method", "CARD")
                        put("status", "COMPLETED")
                        put("participantIds", listOf(adminId, card.ownerId))
                        put("note", cleanReason)
                        if (card.cardName.isNotBlank()) put("cardName", card.cardName.take(60))
                        put("cardLastFour", card.lastFour)
                        put("createdAt", FieldValue.serverTimestamp())
                    }
                )
                tx.set(
                    logRef,
                    mapOf(
                        "adminId" to adminId,
                        "adminName" to adminLabel(),
                        "actionType" to AuditActionType.WITHDRAW_CARD.name,
                        "targetUserId" to card.ownerId,
                        "targetLabel" to "@${card.ownerUsername} •••• ${card.lastFour}",
                        "amount" to -amount,
                        "reason" to cleanReason,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
                updated
            }.await()
            Result.success(newBalance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException && e !is IllegalStateException) {
                handleFirestoreError(e, OperationType.WRITE, "virtual_cards/${card.docId}")
            }
            Result.failure(e)
        }
    }

    suspend fun adminIssueVirtualCards(
        targetUser: UserProfile,
        cardCount: Int,
        initialBalance: Long,
        cardTheme: Int,
        cardPassword: String,
        expiryDateLabel: String,
    ): Result<List<String>> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanPassword = cardPassword.trim()
        if (cleanPassword.length < 4) {
            return Result.failure(IllegalArgumentException("Card password must be at least 4 characters"))
        }
        val count = cardCount.coerceIn(1, 5)
        val safeBalance = initialBalance.coerceIn(0L, 100_000_000L)
        val safeTheme = cardTheme.coerceIn(0, 4)
        val issuedLabel = formatDateWestern(Date())
        val cleanExpiry = expiryDateLabel.trim().take(32)

        return try {
            val createdLastFours = mutableListOf<String>()
            val batch = db.batch()
            repeat(count) { i ->
                val cardId = "card_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                val lastFour = "%04d".format(java.util.Locale.US, random.nextInt(10000))
                val maskedNumber = "•••• •••• •••• $lastFour"
                val themeIdx = (safeTheme + i) % 5
                val hashed = PasswordHasher.hash(cleanPassword)

                val cardMap = buildMap<String, Any> {
                    put("ownerId", targetUser.effectiveUid)
                    put("ownerUsername", targetUser.username)
                    put("ownerName", targetUser.displayName.take(60))
                    put("maskedNumber", maskedNumber)
                    put("lastFour", lastFour)
                    put("cardTheme", themeIdx)
                    put("balance", safeBalance)
                    put("status", CardStatus.ACTIVE.name)
                    put("issuedDateLabel", issuedLabel)
                    if (cleanExpiry.isNotBlank()) put("expiryDateLabel", cleanExpiry)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                val secretMap = mapOf(
                    "cardId" to cardId,
                    "passwordSalt" to hashed.saltBase64,
                    "passwordHash" to hashed.hashBase64,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
                val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                val logMap = buildMap<String, Any> {
                    put("adminId", adminId)
                    put("adminName", adminLabel())
                    put("actionType", AuditActionType.ISSUE_CARD.name)
                    put("targetUserId", targetUser.effectiveUid)
                    put("targetLabel", "@${targetUser.username} •••• $lastFour")
                    if (safeBalance > 0L) put("amount", safeBalance)
                    put("reason", "Issued virtual card •••• $lastFour")
                    put("createdAt", FieldValue.serverTimestamp())
                }
                batch.set(db.collection("virtual_cards").document(cardId), cardMap)
                batch.set(
                    db.collection("card_directory").document(cardId),
                    mapOf(
                        "cardId" to cardId,
                        "ownerId" to targetUser.effectiveUid,
                        "ownerUsername" to targetUser.username,
                        "ownerIdNumber" to "",
                        "cardName" to "",
                        "lastFour" to lastFour,
                        "cardTheme" to themeIdx,
                        "active" to true,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                batch.set(db.collection("card_secrets").document(cardId), secretMap)
                batch.set(db.collection("admin_audit_logs").document(logId), logMap)
                createdLastFours.add(lastFour)
            }
            batch.commit().await()
            Result.success(createdLastFours)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "virtual_cards")
            Result.failure(e)
        }
    }

    suspend fun adminUpdateCardStatus(
        card: VirtualCard,
        newStatus: CardStatus,
        reason: String,
    ): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanReason = reason.trim().ifBlank { "Card status changed to ${newStatus.name}" }.take(200)
        return try {
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val batch = db.batch()
            batch.update(
                db.collection("virtual_cards").document(card.docId),
                mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                db.collection("card_directory").document(card.docId),
                cardDirectoryMap(card, active = (newStatus == CardStatus.ACTIVE)),
            )
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.UPDATE_CARD.name,
                    "targetUserId" to card.ownerId,
                    "targetLabel" to "@${card.ownerUsername} •••• ${card.lastFour}",
                    "reason" to cleanReason,
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "virtual_cards/${card.docId}")
            Result.failure(e)
        }
    }

    suspend fun adminUpdateCardTheme(card: VirtualCard, newTheme: Int): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val batch = db.batch()
            batch.update(
                db.collection("virtual_cards").document(card.docId),
                mapOf(
                    "cardTheme" to newTheme.coerceIn(0, 4),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                db.collection("card_directory").document(card.docId),
                cardDirectoryMap(card, themeOverride = newTheme.coerceIn(0, 4)),
            )
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.UPDATE_CARD.name,
                    "targetUserId" to card.ownerId,
                    "targetLabel" to "@${card.ownerUsername} •••• ${card.lastFour}",
                    "reason" to "Updated card design theme",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "virtual_cards/${card.docId}")
            Result.failure(e)
        }
    }

    suspend fun adminResetCardPassword(card: VirtualCard, newPassword: String): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val clean = newPassword.trim()
        if (clean.length < 4) {
            return Result.failure(IllegalArgumentException("Password must be at least 4 characters"))
        }
        return try {
            val hashed = PasswordHasher.hash(clean)
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val batch = db.batch()
            batch.set(
                db.collection("card_secrets").document(card.docId),
                mapOf(
                    "cardId" to card.docId,
                    "passwordSalt" to hashed.saltBase64,
                    "passwordHash" to hashed.hashBase64,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.UPDATE_CARD.name,
                    "targetUserId" to card.ownerId,
                    "targetLabel" to "@${card.ownerUsername} •••• ${card.lastFour}",
                    "reason" to "Reset independent card password",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "card_secrets/${card.docId}")
            Result.failure(e)
        }
    }

    // ---------------- ADMIN: CARD LOOKUP & WITHDRAWAL ----------------

    suspend fun adminFindCardsByLastFour(lastFour: String): Result<List<VirtualCard>> {
        val clean = lastFour.trim()
        if (!clean.matches(Regex("^[0-9]{4}$"))) {
            return Result.failure(IllegalArgumentException("Enter exactly 4 Western digits (0-9)"))
        }
        return try {
            val snap = db.collection("virtual_cards")
                .whereEqualTo("lastFour", clean)
                .get()
                .await()
            val cards = snap.toObjects(VirtualCard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            Result.success(cards)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "virtual_cards")
            Result.failure(e)
        }
    }

    suspend fun adminWithdrawFromCard(
        card: VirtualCard,
        cardPassword: String,
        amount: Long,
        reason: String,
    ): Result<Long> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (amount <= 0L || amount > 100_000_000L) {
            return Result.failure(IllegalArgumentException("Invalid withdrawal amount"))
        }
        val cleanReason = reason.trim().ifBlank { "Virtual card withdrawal" }.take(200)
        return try {
            if (card.parsedStatus != CardStatus.ACTIVE) {
                return Result.failure(IllegalStateException("Card is not active"))
            }
            val secretSnap = db.collection("card_secrets").document(card.docId).get().await()
            if (!secretSnap.exists()) {
                return Result.failure(IllegalStateException("Card password secret not found"))
            }
            val salt = secretSnap.getString("passwordSalt").orEmpty()
            val hash = secretSnap.getString("passwordHash").orEmpty()
            if (!PasswordHasher.verify(cardPassword.trim(), salt, hash)) {
                return Result.failure(IllegalArgumentException("WRONG_PASSWORD"))
            }

            val txId = "wd_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val cardRef = db.collection("virtual_cards").document(card.docId)
            val txRef = db.collection("transactions").document(txId)
            val logRef = db.collection("admin_audit_logs").document(logId)

            val newBalance = db.runTransaction { tx ->
                val snap = tx.get(cardRef)
                val status = snap.getString("status").orEmpty()
                if (status != CardStatus.ACTIVE.name) {
                    throw IllegalStateException("Card is not active")
                }
                val currentBal = snap.getLong("balance") ?: 0L
                if (amount > currentBal) {
                    throw IllegalArgumentException("INSUFFICIENT_BALANCE")
                }
                val updated = currentBal - amount
                tx.update(
                    cardRef,
                    mapOf(
                        "balance" to updated,
                        "lastTxId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.set(
                    txRef,
                    mapOf(
                        "senderId" to adminId,
                        "recipientId" to card.ownerId,
                        "senderUsername" to "admin",
                        "recipientUsername" to card.ownerUsername,
                        "senderName" to adminLabel(),
                        "recipientName" to card.ownerName,
                        "amount" to -amount,
                        "type" to "CARD_WITHDRAW",
                        "method" to "CARD",
                        "status" to "COMPLETED",
                        "participantIds" to listOf(adminId, card.ownerId),
                        "note" to cleanReason,
                        "cardLastFour" to card.lastFour,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.set(
                    logRef,
                    mapOf(
                        "adminId" to adminId,
                        "adminName" to adminLabel(),
                        "actionType" to AuditActionType.WITHDRAW_CARD.name,
                        "targetUserId" to card.ownerId,
                        "targetLabel" to "@${card.ownerUsername} •••• ${card.lastFour}",
                        "amount" to -amount,
                        "reason" to cleanReason,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
                updated
            }.await()

            Result.success(newBalance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException && e !is IllegalStateException) {
                handleFirestoreError(e, OperationType.WRITE, "virtual_cards/${card.docId}")
            }
            Result.failure(e)
        }
    }

    /**
     * Direct balance management for a user's Main Wallet or a specific Virtual Card.
     * mode: "ADD", "DEDUCT", or "SET"
     */
    suspend fun adminDirectBalanceOperation(
        targetUser: UserProfile,
        card: VirtualCard?,
        mode: String,
        amount: Long,
        reason: String,
    ): Result<Long> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanReason = reason.trim().take(200)
        if (cleanReason.length < 2) {
            return Result.failure(IllegalArgumentException("Reason is required"))
        }
        if (amount < 0L || amount > 100_000_000L || (mode != "SET" && amount == 0L)) {
            return Result.failure(IllegalArgumentException("Invalid amount"))
        }
        val txId = "adj_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"

        return try {
            val newBalance = db.runTransaction { tx ->
                val targetRef = if (card != null) {
                    db.collection("virtual_cards").document(card.docId)
                } else {
                    db.collection("users").document(targetUser.effectiveUid)
                }
                val snap = tx.get(targetRef)
                val current = snap.getLong("balance") ?: 0L
                val updated = when (mode) {
                    "ADD" -> current + amount
                    "DEDUCT" -> current - amount
                    "SET" -> amount
                    else -> throw IllegalArgumentException("Invalid mode")
                }
                if (updated < 0L) throw IllegalArgumentException("INSUFFICIENT_BALANCE")
                val delta = updated - current
                if (delta == 0L) {
                    return@runTransaction updated
                }
                val txFieldKey = if (card != null) "lastTxId" else "lastTransferId"
                tx.update(
                    targetRef,
                    mapOf(
                        "balance" to updated,
                        txFieldKey to txId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                val txType = if (delta > 0L) "ADMIN_DEPOSIT" else "ADMIN_ADJUST"
                val txMap = buildMap<String, Any> {
                    put("senderId", adminId)
                    put("recipientId", targetUser.effectiveUid)
                    put("senderUsername", "admin")
                    put("recipientUsername", targetUser.username)
                    put("senderName", adminLabel())
                    put("recipientName", targetUser.displayName)
                    put("amount", delta)
                    put("type", txType)
                    put("method", if (card != null) "CARD" else "ADMIN")
                    put("status", "COMPLETED")
                    put("participantIds", listOf(adminId, targetUser.effectiveUid))
                    put("note", cleanReason)
                    if (card != null) put("cardLastFour", card.lastFour)
                    put("createdAt", FieldValue.serverTimestamp())
                }
                tx.set(db.collection("transactions").document(txId), txMap)
                tx.set(
                    db.collection("admin_audit_logs").document(logId),
                    mapOf(
                        "adminId" to adminId,
                        "adminName" to adminLabel(),
                        "actionType" to AuditActionType.ADJUST_BALANCE.name,
                        "targetUserId" to targetUser.effectiveUid,
                        "targetLabel" to if (card != null) "@${targetUser.username} •••• ${card.lastFour}" else "@${targetUser.username} Wallet",
                        "amount" to delta,
                        "reason" to cleanReason,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
                updated
            }.await()
            Result.success(newBalance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException) {
                handleFirestoreError(e, OperationType.WRITE, "transactions/$txId")
            }
            Result.failure(e)
        }
    }

    // ---------------- ADMIN: DIGITAL ID (UNIQUE 4-DIGIT) ----------------

    suspend fun adminIssueDigitalId(
        targetUser: UserProfile,
        fullName: String,
        extraDetails: String,
        durationValue: Long,
        durationUnit: IdDurationUnit,
        customFourDigitId: String,
        photoBase64: String?,
    ): Result<DigitalId> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = fullName.trim()
        if (cleanName.length < 2 || cleanName.length > 80) {
            return Result.failure(IllegalArgumentException("Full name must be 2–80 characters"))
        }
        val safeDuration = durationValue.coerceIn(1L, 36_500L)
        val cleanDetails = extraDetails.trim().take(300)

        return try {
            val chosenId = if (customFourDigitId.isNotBlank()) {
                val trimmed = customFourDigitId.trim()
                if (!isValidFourDigitIdFormat(trimmed)) {
                    return Result.failure(IllegalArgumentException("ID must be 4 digits (1000–9999)"))
                }
                val exists = db.collection("digital_ids").document(trimmed).get().await().exists()
                if (exists) {
                    return Result.failure(IllegalArgumentException("This 4-digit ID is already assigned"))
                }
                trimmed
            } else {
                generateUniqueFourDigitId()
            }

            val nowMillis = System.currentTimeMillis()
            val issuedDate = Date(nowMillis)
            val expiresDate = computeExpiryDate(nowMillis, safeDuration, durationUnit)
            val issuedTs = Timestamp(issuedDate)
            val expiresTs = Timestamp(expiresDate)
            val hasPhoto = !photoBase64.isNullOrBlank()
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"

            val idMap = buildMap<String, Any> {
                put("idNumber", chosenId)
                put("userId", targetUser.effectiveUid)
                put("username", targetUser.username)
                put("fullName", cleanName)
                if (cleanDetails.isNotBlank()) put("extraDetails", cleanDetails)
                put("status", "ACTIVE")
                put("durationValue", safeDuration)
                put("durationUnit", durationUnit.name)
                put("issuedAt", issuedTs)
                put("expiresAt", expiresTs)
                put("hasPhoto", hasPhoto)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            val batch = db.batch()
            batch.set(db.collection("digital_ids").document(chosenId), idMap + ("renewalHistory" to emptyList<Map<String, Any>>()))
            batch.set(
                db.collection("id_directory").document(chosenId),
                mapOf(
                    "idNumber" to chosenId,
                    "userId" to targetUser.effectiveUid,
                    "username" to targetUser.username,
                    "displayName" to cleanName,
                    "active" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            if (hasPhoto && photoBase64 != null) {
                batch.set(
                    db.collection("id_photos").document(chosenId),
                    mapOf(
                        "userId" to targetUser.effectiveUid,
                        "imageBase64" to photoBase64,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                // Auto-sync Digital ID photo to user's profile avatar
                batch.update(
                    db.collection("users").document(targetUser.effectiveUid),
                    mapOf(
                        "syncedAvatarBase64" to photoBase64.take(145_000),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.ISSUE_ID.name,
                    "targetUserId" to targetUser.effectiveUid,
                    "targetIdNumber" to chosenId,
                    "targetLabel" to "$cleanName (ID $chosenId)",
                    "reason" to "Issued Digital ID for $safeDuration ${durationUnit.name}",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()

            Result.success(
                DigitalId(
                    docId = chosenId,
                    idNumber = chosenId,
                    userId = targetUser.effectiveUid,
                    username = targetUser.username,
                    fullName = cleanName,
                    extraDetails = cleanDetails,
                    status = "ACTIVE",
                    durationValue = safeDuration,
                    durationUnit = durationUnit.name,
                    issuedAt = issuedTs,
                    expiresAt = expiresTs,
                    hasPhoto = hasPhoto,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "digital_ids")
            Result.failure(e)
        }
    }

    private suspend fun generateUniqueFourDigitId(): String {
        repeat(25) {
            val candidate = (1000 + random.nextInt(9000)).toString()
            val exists = db.collection("digital_ids").document(candidate).get().await().exists()
            if (!exists) return candidate
        }
        throw IllegalStateException("Could not allocate a unique 4-digit ID, please retry")
    }

    suspend fun adminToggleDigitalIdStatus(digitalId: DigitalId, suspend: Boolean): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val newStatus = if (suspend) "SUSPENDED" else "ACTIVE"
        return try {
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val batch = db.batch()
            batch.update(
                db.collection("digital_ids").document(digitalId.idNumber),
                mapOf(
                    "status" to newStatus,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                db.collection("id_directory").document(digitalId.idNumber),
                mapOf(
                    "idNumber" to digitalId.idNumber,
                    "userId" to digitalId.userId,
                    "username" to digitalId.username,
                    "displayName" to digitalId.fullName,
                    "active" to !suspend,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.SUSPEND_ID.name,
                    "targetUserId" to digitalId.userId,
                    "targetIdNumber" to digitalId.idNumber,
                    "targetLabel" to "ID ${digitalId.idNumber}",
                    "reason" to "Digital ID set to $newStatus",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "digital_ids/${digitalId.idNumber}")
            Result.failure(e)
        }
    }

    suspend fun adminRenewDigitalId(
        digitalId: DigitalId,
        durationValue: Long,
        durationUnit: IdDurationUnit,
    ): Result<String> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val safeDuration = durationValue.coerceIn(1L, 36_500L)
        val nowMillis = System.currentTimeMillis()
        val nowTs = Timestamp(Date(nowMillis))
        val newExpiry = computeExpiryDate(nowMillis, safeDuration, durationUnit)
        val newExpiryLabel = formatDateWestern(newExpiry, "dd/MM/yyyy HH:mm")
        val renewedAtLabel = formatDateWestern(Date(nowMillis), "dd/MM/yyyy HH:mm")
        val entry = mapOf<String, Any>(
            "renewedAtLabel" to renewedAtLabel,
            "newExpiryLabel" to newExpiryLabel,
            "duration" to "$safeDuration ${durationUnit.name}",
            "adminName" to adminLabel(),
        )
        val updatedHistory = (digitalId.renewalHistory + entry).takeLast(50)
        return try {
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val batch = db.batch()
            batch.update(
                db.collection("digital_ids").document(digitalId.idNumber),
                mapOf(
                    "status" to "ACTIVE",
                    "durationValue" to safeDuration,
                    "durationUnit" to durationUnit.name,
                    "expiresAt" to Timestamp(newExpiry),
                    "lastRenewedAt" to nowTs,
                    "renewalHistory" to updatedHistory,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                db.collection("id_directory").document(digitalId.idNumber),
                mapOf(
                    "idNumber" to digitalId.idNumber,
                    "userId" to digitalId.userId,
                    "username" to digitalId.username,
                    "displayName" to digitalId.fullName,
                    "active" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.RENEW_ID.name,
                    "targetUserId" to digitalId.userId,
                    "targetIdNumber" to digitalId.idNumber,
                    "targetLabel" to "${digitalId.fullName} (ID ${digitalId.idNumber})",
                    "reason" to "Renewed ID for $safeDuration ${durationUnit.name} until $newExpiryLabel (auto-reactivated)",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(newExpiryLabel)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "digital_ids/${digitalId.idNumber}")
            Result.failure(e)
        }
    }

    /**
     * Self-service Digital ID renewal paid atomically from one of the owner's active virtual bank cards.
     * Supports stacking on top of remaining validity and self-reactivation of suspended IDs.
     */
    suspend fun selfRenewDigitalId(
        digitalId: DigitalId,
        card: VirtualCard,
        plan: IdRenewalPlan,
        ownerName: String,
    ): Result<IdSelfRenewalResult> {
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (digitalId.userId != uid || !isValidFourDigitIdFormat(digitalId.idNumber)) {
            return Result.failure(IllegalArgumentException("ID_OWNERSHIP_MISMATCH"))
        }
        if (card.ownerId != uid || !card.isUsable) {
            return Result.failure(IllegalStateException("CARD_NOT_ACTIVE"))
        }
        if (!plan.active || plan.price <= 0L || plan.durationValue <= 0L) {
            return Result.failure(IllegalArgumentException("PLAN_UNAVAILABLE"))
        }
        if (card.balance < plan.price) {
            return Result.failure(IllegalArgumentException("INSUFFICIENT_BALANCE"))
        }

        val txId = "idr_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val cardRef = db.collection("virtual_cards").document(card.docId)
        val idRef = db.collection("digital_ids").document(digitalId.idNumber)
        val dirRef = db.collection("id_directory").document(digitalId.idNumber)
        val txRef = db.collection("transactions").document(txId)
        val safeDuration = plan.durationValue.coerceIn(1L, 36_500L)
        val safeUnit = plan.parsedUnit

        return try {
            val result = db.runTransaction { tx ->
                // All reads before writes
                val cardSnap = tx.get(cardRef)
                val idSnap = tx.get(idRef)
                val dirSnap = tx.get(dirRef)

                if (!cardSnap.exists()) throw IllegalStateException("CARD_NOT_ACTIVE")
                if (cardSnap.getString("ownerId") != uid) throw IllegalStateException("CARD_NOT_ACTIVE")
                if (cardSnap.getString("status") != CardStatus.ACTIVE.name) throw IllegalStateException("CARD_NOT_ACTIVE")
                val cardExpiresAt = cardSnap.getTimestamp("expiresAt")
                val nowMillis = System.currentTimeMillis()
                if (cardExpiresAt != null && cardExpiresAt.toDate().time <= nowMillis) {
                    throw IllegalStateException("CARD_EXPIRED")
                }
                val currentCardBalance = cardSnap.getLong("balance") ?: 0L
                if (currentCardBalance < plan.price) throw IllegalArgumentException("INSUFFICIENT_BALANCE")

                if (!idSnap.exists()) throw IllegalStateException("ID_NOT_FOUND")
                if (idSnap.getString("userId") != uid) throw IllegalArgumentException("ID_OWNERSHIP_MISMATCH")

                val previousStatus = idSnap.getString("status") ?: "ACTIVE"
                val wasReactivated = previousStatus == "SUSPENDED"
                val currentExpiresAt = idSnap.getTimestamp("expiresAt")?.toDate()?.time
                val nowDate = Date(nowMillis)
                val nowTs = Timestamp(nowDate)
                val newExpiry = computeStackedExpiryDate(currentExpiresAt, nowMillis, safeDuration, safeUnit)
                val newExpiryLabel = formatDateWestern(newExpiry, "dd/MM/yyyy HH:mm")
                val renewedAtLabel = formatDateWestern(nowDate, "dd/MM/yyyy HH:mm")

                @Suppress("UNCHECKED_CAST")
                val existingHistory = (idSnap.get("renewalHistory") as? List<Map<String, Any>>).orEmpty()
                val entry = mapOf<String, Any>(
                    "renewedAtLabel" to renewedAtLabel,
                    "newExpiryLabel" to newExpiryLabel,
                    "duration" to "$safeDuration ${safeUnit.name}",
                    "durationLabel" to "${plan.labelAr.ifBlank { plan.labelEn }} (${plan.price})",
                    "source" to "SELF_RENEWAL",
                    "amount" to plan.price,
                    "cardLastFour" to card.lastFour,
                    "planId" to plan.id,
                )
                val updatedHistory = (existingHistory + entry).takeLast(50)

                val cleanCardName = card.displayCardName(true).take(60)
                val cleanSenderName = ownerName.trim().ifBlank { digitalId.fullName }.take(60)
                val refNumber = "IDR-${digitalId.idNumber}-${txId.takeLast(6)}".take(40)
                val txNote = "تجديد هوية ${digitalId.idNumber} (${plan.label(true)}) حتى $newExpiryLabel".take(240)

                // Atomic writes
                tx.update(
                    cardRef,
                    mapOf(
                        "balance" to currentCardBalance - plan.price,
                        "lastTxId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.update(
                    idRef,
                    mapOf(
                        "status" to "ACTIVE",
                        "durationValue" to safeDuration,
                        "durationUnit" to safeUnit.name,
                        "expiresAt" to Timestamp(newExpiry),
                        "lastRenewedAt" to nowTs,
                        "renewalHistory" to updatedHistory,
                        "lastRenewalTxId" to txId,
                        "lastRenewalCardId" to card.docId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                if (dirSnap.exists()) {
                    tx.update(
                        dirRef,
                        mapOf(
                            "active" to true,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                tx.set(
                    txRef,
                    buildMap<String, Any> {
                        put("senderId", uid)
                        put("recipientId", "SYSTEM")
                        put("senderUsername", digitalId.username)
                        put("recipientUsername", "system")
                        put("senderName", cleanSenderName)
                        put("recipientName", "إدارة الهوية الرقمية")
                        put("amount", plan.price)
                        put("type", "ID_RENEWAL")
                        put("method", "ID_RENEWAL")
                        put("status", "COMPLETED")
                        put("participantIds", listOf(uid))
                        put("note", txNote)
                        if (cleanCardName.isNotBlank()) put("cardName", cleanCardName)
                        put("cardLastFour", card.lastFour)
                        put("senderCardId", card.docId)
                        put("referenceNumber", refNumber)
                        put("renewalPlanId", plan.id)
                        put("createdAt", FieldValue.serverTimestamp())
                    },
                )
                IdSelfRenewalResult(
                    planLabel = plan.label(true),
                    amountPaid = plan.price,
                    cardLastFour = card.lastFour,
                    newExpiryLabel = newExpiryLabel,
                    wasReactivated = wasReactivated,
                )
            }.await()
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException && e !is IllegalStateException) {
                handleFirestoreError(e, OperationType.WRITE, "digital_ids/${digitalId.idNumber}")
            }
            Result.failure(e)
        }
    }

    suspend fun adminUpdateDigitalIdPhoto(
        digitalId: DigitalId,
        photoBase64: String,
    ): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val photoRef = db.collection("id_photos").document(digitalId.idNumber)
            val existingPhoto = photoRef.get().await()
            val batch = db.batch()
            if (existingPhoto.exists()) {
                batch.update(
                    photoRef,
                    mapOf(
                        "imageBase64" to photoBase64,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            } else {
                batch.set(
                    photoRef,
                    mapOf(
                        "userId" to digitalId.userId,
                        "imageBase64" to photoBase64,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.update(
                db.collection("digital_ids").document(digitalId.idNumber),
                mapOf(
                    "hasPhoto" to true,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            // Automatically mirror ID photo as the user's profile avatar
            batch.update(
                db.collection("users").document(digitalId.userId),
                mapOf(
                    "syncedAvatarBase64" to photoBase64.take(145_000),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.RENEW_ID.name,
                    "targetUserId" to digitalId.userId,
                    "targetIdNumber" to digitalId.idNumber,
                    "targetLabel" to "Photo sync ID ${digitalId.idNumber}",
                    "reason" to "Updated Digital ID photo & auto-synced profile avatar",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "id_photos/${digitalId.idNumber}")
            Result.failure(e)
        }
    }

    // ---------------- SYSTEM / BANK POLICY SETTINGS ----------------

    fun observeSystemSettings(): Flow<SystemSettings> =
        db.collection("system_settings").document("bank_policy")
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    val configured = snap.contains("idRenewalPlans")
                    val rawPlans = snap.get("idRenewalPlans") as? Map<*, *>
                    val parsedMap = buildMap<String, Map<String, Any>> {
                        rawPlans?.forEach { (k, v) ->
                            val key = k as? String ?: return@forEach
                            val entry = v as? Map<*, *> ?: return@forEach
                            val cleanEntry = buildMap<String, Any> {
                                entry.forEach { (ek, ev) ->
                                    if (ek is String && ev != null) put(ek, ev)
                                }
                            }
                            if (cleanEntry.isNotEmpty()) put(key, cleanEntry)
                        }
                    }
                    SystemSettings(
                        docId = snap.id,
                        requireReauthForSensitiveOps = snap.getBoolean("requireReauthForSensitiveOps") ?: true,
                        allowBiometricUnlock = snap.getBoolean("allowBiometricUnlock") ?: true,
                        virtualCurrencyNoticeAr = snap.getString("virtualCurrencyNoticeAr")
                            ?: SystemSettings().virtualCurrencyNoticeAr,
                        virtualCurrencyNoticeEn = snap.getString("virtualCurrencyNoticeEn")
                            ?: SystemSettings().virtualCurrencyNoticeEn,
                        contactlessMaxAmount = snap.getLong("contactlessMaxAmount") ?: 100_000L,
                        fineHourlyPenalty = (snap.getLong("fineHourlyPenalty") ?: 100L).coerceIn(1L, 1_000_000L),
                        idRenewalPlans = parsedMap,
                        idRenewalPlansConfigured = configured,
                        updatedBy = snap.getString("updatedBy").orEmpty(),
                        updatedAt = snap.getTimestamp("updatedAt"),
                    )
                } else {
                    SystemSettings()
                }
            }
            .catch { _ -> emit(SystemSettings()) }

    suspend fun adminSaveSystemSettings(
        requireReauthForSensitiveOps: Boolean,
        allowBiometricUnlock: Boolean,
        contactlessMaxAmount: Long,
        noticeAr: String,
        noticeEn: String,
        idRenewalPlans: List<IdRenewalPlan> = emptyList(),
        saveRenewalPlans: Boolean = false,
        fineHourlyPenalty: Long = 100L,
    ): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val safeMax = contactlessMaxAmount.coerceIn(100L, 100_000_000L)
        val safePenalty = fineHourlyPenalty.coerceIn(1L, 1_000_000L)
        return try {
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val settingsMap = buildMap<String, Any> {
                put("requireReauthForSensitiveOps", requireReauthForSensitiveOps)
                put("allowBiometricUnlock", allowBiometricUnlock)
                put("contactlessMaxAmount", safeMax)
                put("fineHourlyPenalty", safePenalty)
                put("virtualCurrencyNoticeAr", noticeAr.trim().take(280))
                put("virtualCurrencyNoticeEn", noticeEn.trim().take(280))
                if (saveRenewalPlans) {
                    val plansMap = buildMap<String, Map<String, Any>> {
                        idRenewalPlans.take(10).forEachIndexed { idx, plan ->
                            val cleanId = plan.id.trim()
                                .replace(Regex("[^a-zA-Z0-9_-]"), "")
                                .ifBlank { "plan_${idx + 1}" }
                                .take(40)
                            put(cleanId, plan.copy(id = cleanId).toFirestoreMap(idx))
                        }
                    }
                    put("idRenewalPlans", plansMap)
                }
                put("updatedBy", adminId)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            val batch = db.batch()
            batch.set(db.collection("system_settings").document("bank_policy"), settingsMap)
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.UPDATE_SETTINGS.name,
                    "targetLabel" to "bank_policy",
                    "reason" to if (saveRenewalPlans) {
                        "Updated bank policy, fine penalty=$safePenalty/h & ${idRenewalPlans.size.coerceAtMost(10)} ID plans"
                    } else {
                        "Updated bank security & fine settings (max=$safeMax, penalty=$safePenalty/h)"
                    },
                    "createdAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "system_settings/bank_policy")
            Result.failure(e)
        }
    }

    // ---------------- ADMIN: SEARCH BY 4-DIGIT ID -> FULL DOSSIER ----------------

    suspend fun adminLoadUserDossierById(rawIdNumber: String): Result<UserDossier?> {
        val cleanId = rawIdNumber.trim()
        if (!isValidFourDigitIdFormat(cleanId)) {
            return Result.failure(IllegalArgumentException("Enter a valid 4-digit ID (1000–9999)"))
        }
        return try {
            val idSnap = db.collection("digital_ids").document(cleanId).get().await()
            if (!idSnap.exists()) return Result.success(null)
            val digitalId = idSnap.toObject(DigitalId::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.success(null)
            val uid = digitalId.userId

            val photo = if (digitalId.hasPhoto) fetchIdPhotoBase64(cleanId) else null
            val userSnap = db.collection("users").document(uid).get().await()
            val profile = if (userSnap.exists()) {
                userSnap.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            } else null

            val cards = db.collection("virtual_cards")
                .whereEqualTo("ownerId", uid)
                .get().await()
                .toObjects(VirtualCard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }

            val lands = db.collection("land_records")
                .whereEqualTo("ownerId", uid)
                .get().await()
                .toObjects(LandRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }

            val txs = db.collection("transactions")
                .whereArrayContains("participantIds", uid)
                .get().await()
                .toObjects(WalletTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }

            val logs = db.collection("admin_audit_logs")
                .whereEqualTo("targetUserId", uid)
                .get().await()
                .toObjects(AdminAuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }

            val soldRequests = db.collection("land_transfer_requests")
                .whereEqualTo("sellerId", uid)
                .get().await()
                .toObjects(com.example.data.model.LandTransferRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }

            val purchasedRequests = db.collection("land_transfer_requests")
                .whereEqualTo("buyerId", uid)
                .get().await()
                .toObjects(com.example.data.model.LandTransferRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }

            Result.success(
                UserDossier(
                    digitalId = digitalId,
                    idPhotoBase64 = photo,
                    profile = profile,
                    cards = cards,
                    lands = lands,
                    transactions = txs,
                    auditLogs = logs,
                    soldRequests = soldRequests,
                    purchasedRequests = purchasedRequests,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "digital_ids/$cleanId")
            Result.failure(e)
        }
    }

    // ---------------- ADMIN: ATOMIC LAND REGISTRATION ----------------

    suspend fun adminRegisterLand(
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
    ): Result<LandRecord> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanParcel = landNumber.trim().take(40)
        val cleanParcelName = parcelName.trim().take(80)
        val cleanLoc = location.trim().take(160)
        val cleanRecipient = recipientEntity.trim().take(100)
        val cleanNotes = notes.trim().take(300)
        val safeStatus = if (initialStatus == "AVAILABLE") "AVAILABLE" else "OWNED"

        if (cleanParcel.length < 2 || cleanLoc.length < 2 || cleanRecipient.length < 2) {
            return Result.failure(IllegalArgumentException("Please fill all required land fields"))
        }
        if (!digitalId.isCurrentlyActive()) {
            return Result.failure(IllegalStateException("ID_EXPIRED_OR_SUSPENDED"))
        }
        if (price < 0L || amountPaid < 0L) {
            return Result.failure(IllegalArgumentException("Invalid price or amount"))
        }

        val landId = "land_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val txId = "ltx_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val sourceType = if (sourceCard != null) "CARD" else "WALLET"
        val sourceLabel = if (sourceCard != null) "Card •••• ${sourceCard.lastFour}" else "Main Wallet"

        return try {
            val landRef = db.collection("land_records").document(landId)
            val txRef = db.collection("transactions").document(txId)
            val logRef = db.collection("admin_audit_logs").document(logId)

            db.runTransaction { tx ->
                if (amountPaid > 0L) {
                    if (sourceCard != null) {
                        val cardRef = db.collection("virtual_cards").document(sourceCard.docId)
                        val cardSnap = tx.get(cardRef)
                        val status = cardSnap.getString("status").orEmpty()
                        if (status != CardStatus.ACTIVE.name) {
                            throw IllegalStateException("Card is not active")
                        }
                        val bal = cardSnap.getLong("balance") ?: 0L
                        if (amountPaid > bal) throw IllegalArgumentException("INSUFFICIENT_BALANCE")
                        tx.update(
                            cardRef,
                            mapOf(
                                "balance" to bal - amountPaid,
                                "lastTxId" to txId,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                    } else {
                        val userRef = db.collection("users").document(digitalId.userId)
                        val userSnap = tx.get(userRef)
                        val bal = userSnap.getLong("balance") ?: 0L
                        if (amountPaid > bal) throw IllegalArgumentException("INSUFFICIENT_BALANCE")
                        tx.update(
                            userRef,
                            mapOf(
                                "balance" to bal - amountPaid,
                                "lastTransferId" to txId,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            )
                        )
                    }
                }

                val landMap = buildMap<String, Any> {
                    put("landNumber", cleanParcel)
                    if (cleanParcelName.isNotBlank()) put("parcelName", cleanParcelName)
                    put("ownerId", digitalId.userId)
                    put("ownerIdNumber", digitalId.idNumber)
                    put("ownerName", digitalId.fullName)
                    put("ownerUsername", digitalId.username)
                    put("location", cleanLoc)
                    put("price", price)
                    put("amountPaid", amountPaid)
                    put("paymentSourceType", sourceType)
                    if (sourceCard != null) put("paymentSourceCardId", sourceCard.docId)
                    put("paymentSourceLabel", sourceLabel)
                    put("recipientEntity", cleanRecipient)
                    put("status", safeStatus)
                    put("activeTransferId", "")
                    if (isRentable) {
                        put("isRentable", true)
                        put("rentalStatus", "AVAILABLE_FOR_RENT")
                        put("rentalRate", rentalRate.coerceIn(0L, 100_000_000L))
                        put("rentalUnit", if (rentalUnit in listOf("MINUTES", "HOURS", "DAYS")) rentalUnit else "DAYS")
                    }
                    if (cleanNotes.isNotBlank()) put("notes", cleanNotes)
                    put("registeredBy", adminId)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.set(landRef, landMap)

                if (amountPaid > 0L) {
                    val txMap = buildMap<String, Any> {
                        put("senderId", adminId)
                        put("recipientId", digitalId.userId)
                        put("senderUsername", "admin")
                        put("recipientUsername", digitalId.username)
                        put("senderName", adminLabel())
                        put("recipientName", digitalId.fullName)
                        put("amount", -amountPaid)
                        put("type", "LAND_PURCHASE")
                        put("method", "LAND")
                        put("status", "COMPLETED")
                        put("participantIds", listOf(adminId, digitalId.userId))
                        put("note", "Land $cleanParcel — $cleanRecipient")
                        if (sourceCard != null) put("cardLastFour", sourceCard.lastFour)
                        put("landId", landId)
                        put("createdAt", FieldValue.serverTimestamp())
                    }
                    tx.set(txRef, txMap)
                }

                val logMap = buildMap<String, Any> {
                    put("adminId", adminId)
                    put("adminName", adminLabel())
                    put("actionType", AuditActionType.REGISTER_LAND.name)
                    put("targetUserId", digitalId.userId)
                    put("targetIdNumber", digitalId.idNumber)
                    put("targetLabel", "Land $cleanParcel")
                    if (amountPaid > 0L) put("amount", -amountPaid)
                    put("reason", "Registered to ID ${digitalId.idNumber} via $sourceLabel")
                    put("createdAt", FieldValue.serverTimestamp())
                }
                tx.set(logRef, logMap)
            }.await()

            Result.success(
                LandRecord(
                    docId = landId,
                    landNumber = cleanParcel,
                    parcelName = cleanParcelName,
                    ownerId = digitalId.userId,
                    ownerIdNumber = digitalId.idNumber,
                    ownerName = digitalId.fullName,
                    ownerUsername = digitalId.username,
                    location = cleanLoc,
                    price = price,
                    amountPaid = amountPaid,
                    paymentSourceType = sourceType,
                    paymentSourceCardId = sourceCard?.docId.orEmpty(),
                    paymentSourceLabel = sourceLabel,
                    recipientEntity = cleanRecipient,
                    status = safeStatus,
                    activeTransferId = "",
                    isRentable = isRentable,
                    rentalStatus = if (isRentable) "AVAILABLE_FOR_RENT" else "NONE",
                    rentalRate = if (isRentable) rentalRate.coerceIn(0L, 100_000_000L) else 0L,
                    rentalUnit = if (rentalUnit in listOf("MINUTES", "HOURS", "DAYS")) rentalUnit else "DAYS",
                    notes = cleanNotes,
                    registeredBy = adminId,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException && e !is IllegalStateException) {
                handleFirestoreError(e, OperationType.WRITE, "land_records/$landId")
            }
            Result.failure(e)
        }
    }

    // ---------------- ADMIN: EDIT DIGITAL ID & PERMANENT DELETES / FULL RESET ----------------

    suspend fun adminEditDigitalId(
        digitalId: DigitalId,
        fullName: String,
        extraDetails: String,
        status: String,
        newPhotoBase64: String?,
        removePhoto: Boolean,
    ): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = fullName.trim()
        if (cleanName.length < 2 || cleanName.length > 80) {
            return Result.failure(IllegalArgumentException("Full name must be 2–80 characters"))
        }
        val cleanDetails = extraDetails.trim().take(300)
        val safeStatus = if (status == "SUSPENDED") "SUSPENDED" else "ACTIVE"
        val resultingHasPhoto = when {
            !newPhotoBase64.isNullOrBlank() -> true
            removePhoto -> false
            else -> digitalId.hasPhoto
        }
        return try {
            val photoRef = db.collection("id_photos").document(digitalId.idNumber)
            val existingPhoto = if (!newPhotoBase64.isNullOrBlank() || removePhoto) {
                photoRef.get().await()
            } else {
                null
            }
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val batch = db.batch()
            batch.update(
                db.collection("digital_ids").document(digitalId.idNumber),
                mapOf(
                    "fullName" to cleanName,
                    "extraDetails" to cleanDetails,
                    "status" to safeStatus,
                    "hasPhoto" to resultingHasPhoto,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(
                db.collection("id_directory").document(digitalId.idNumber),
                mapOf(
                    "idNumber" to digitalId.idNumber,
                    "userId" to digitalId.userId,
                    "username" to digitalId.username,
                    "displayName" to cleanName,
                    "active" to (safeStatus == "ACTIVE"),
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            if (!newPhotoBase64.isNullOrBlank()) {
                if (existingPhoto?.exists() == true) {
                    batch.update(
                        photoRef,
                        mapOf(
                            "imageBase64" to newPhotoBase64,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    batch.set(
                        photoRef,
                        mapOf(
                            "userId" to digitalId.userId,
                            "imageBase64" to newPhotoBase64,
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }
                batch.update(
                    db.collection("users").document(digitalId.userId),
                    mapOf(
                        "syncedAvatarBase64" to newPhotoBase64.take(145_000),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            } else if (removePhoto) {
                if (existingPhoto?.exists() == true) {
                    batch.delete(photoRef)
                }
                batch.update(
                    db.collection("users").document(digitalId.userId),
                    mapOf(
                        "syncedAvatarBase64" to "",
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.EDIT_ID.name,
                    "targetUserId" to digitalId.userId,
                    "targetIdNumber" to digitalId.idNumber,
                    "targetLabel" to "$cleanName (ID ${digitalId.idNumber})",
                    "reason" to buildString {
                        append("Edited Digital ID ($safeStatus)")
                        if (!newPhotoBase64.isNullOrBlank()) append(" + updated photo")
                        else if (removePhoto) append(" + removed photo")
                    }.take(200),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "digital_ids/${digitalId.idNumber}")
            Result.failure(e)
        }
    }

    suspend fun adminDeleteDigitalId(digitalId: DigitalId): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val photoRef = db.collection("id_photos").document(digitalId.idNumber)
            val dirRef = db.collection("id_directory").document(digitalId.idNumber)
            val userRef = db.collection("users").document(digitalId.userId)
            val photoExists = photoRef.get().await().exists()
            val dirExists = dirRef.get().await().exists()
            val userExists = userRef.get().await().exists()
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"

            val batch = db.batch()
            batch.delete(db.collection("digital_ids").document(digitalId.idNumber))
            if (photoExists) batch.delete(photoRef)
            if (dirExists) batch.delete(dirRef)
            if (userExists) {
                batch.update(
                    userRef,
                    mapOf(
                        "syncedAvatarBase64" to "",
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.DELETE_ID.name,
                    "targetUserId" to digitalId.userId,
                    "targetIdNumber" to digitalId.idNumber,
                    "targetLabel" to "${digitalId.fullName} (ID ${digitalId.idNumber})",
                    "reason" to "Permanently deleted Digital ID, photo, and directory entry",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "digital_ids/${digitalId.idNumber}")
            Result.failure(e)
        }
    }

    suspend fun adminDeleteCard(card: VirtualCard): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val secretRef = db.collection("card_secrets").document(card.docId)
            val dirRef = db.collection("card_directory").document(card.docId)
            val secretExists = secretRef.get().await().exists()
            val dirExists = dirRef.get().await().exists()
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val batch = db.batch()
            batch.delete(db.collection("virtual_cards").document(card.docId))
            if (dirExists) batch.delete(dirRef)
            if (secretExists) batch.delete(secretRef)
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.DELETE_CARD.name,
                    "targetUserId" to card.ownerId,
                    "targetLabel" to "${card.cardName.ifBlank { "Card" }} •••• ${card.lastFour}",
                    "reason" to "Permanently deleted virtual bank card",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "virtual_cards/${card.docId}")
            Result.failure(e)
        }
    }

    suspend fun adminDeleteLand(land: LandRecord): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val reqSnap = db.collection("land_transfer_requests")
                .whereEqualTo("landId", land.docId)
                .get()
                .await()
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val batch = db.batch()
            batch.delete(db.collection("land_records").document(land.docId))
            reqSnap.documents.forEach { doc -> batch.delete(doc.reference) }
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.DELETE_LAND.name,
                    "targetUserId" to land.ownerId,
                    "targetLabel" to "${land.landNumber} ${land.parcelName}".trim().take(120),
                    "reason" to "Permanently deleted land record and ${reqSnap.size()} transfer requests",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "land_records/${land.docId}")
            Result.failure(e)
        }
    }

    suspend fun adminFullSystemWipe(
        wipeIds: Boolean,
        wipeCards: Boolean,
        wipeLands: Boolean,
        wipeTransactions: Boolean,
        wipeSessions: Boolean,
        wipeAuditLogs: Boolean,
        resetBalancesAndQuiz: Boolean,
    ): Result<Int> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val collectionsToWipe = buildList {
            if (wipeIds) {
                add("digital_ids")
                add("id_photos")
                add("id_directory")
            }
            if (wipeCards) {
                add("virtual_cards")
                add("card_directory")
                add("card_secrets")
            }
            if (wipeLands) {
                add("land_records")
                add("land_transfer_requests")
            }
            if (wipeTransactions) {
                add("transactions")
                add("fines")
            }
            if (wipeSessions) {
                add("contactless_sessions")
                add("proximity_sessions")
            }
            if (wipeAuditLogs) add("admin_audit_logs")
            if (resetBalancesAndQuiz) add("quiz_attempts")
        }
        if (collectionsToWipe.isEmpty() && !resetBalancesAndQuiz) {
            return Result.failure(IllegalArgumentException("No wipe options selected"))
        }
        return try {
            var affected = 0
            for (colName in collectionsToWipe) {
                val snap = db.collection(colName).get().await()
                val chunks = snap.documents.chunked(400)
                for (chunk in chunks) {
                    val batch = db.batch()
                    chunk.forEach { doc -> batch.delete(doc.reference) }
                    batch.commit().await()
                    affected += chunk.size
                }
            }
            if (resetBalancesAndQuiz || wipeIds) {
                val usersSnap = db.collection("users").get().await()
                val chunks = usersSnap.documents.chunked(400)
                for (chunk in chunks) {
                    val batch = db.batch()
                    chunk.forEach { doc ->
                        val updates = buildMap<String, Any> {
                            if (resetBalancesAndQuiz) {
                                put("balance", 0L)
                                put("quizCompleted", false)
                                put("quizScore", 0L)
                                put("quizRewardPoints", 0L)
                            }
                            if (wipeIds || resetBalancesAndQuiz) {
                                put("syncedAvatarBase64", "")
                            }
                            put("updatedAt", FieldValue.serverTimestamp())
                        }
                        batch.update(doc.reference, updates)
                    }
                    batch.commit().await()
                    affected += chunk.size
                }
            }
            val summary = buildList {
                if (wipeIds) add("IDs")
                if (wipeCards) add("Cards")
                if (wipeLands) add("Lands")
                if (wipeTransactions) add("Transactions")
                if (wipeSessions) add("Sessions")
                if (wipeAuditLogs) add("AuditLogs")
                if (resetBalancesAndQuiz) add("Balances/Quiz")
            }.joinToString(", ")
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            db.collection("admin_audit_logs").document(logId).set(
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.SYSTEM_RESET.name,
                    "targetLabel" to "System Reset ($affected ops)",
                    "reason" to "Wiped: $summary".take(240),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(affected)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "system_reset")
            Result.failure(e)
        }
    }

    suspend fun adminSyncCardDirectory(): Result<Int> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val snap = db.collection("virtual_cards").get().await()
            val cards = snap.toObjects(VirtualCard::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            var synced = 0
            for (chunk in cards.chunked(350)) {
                val batch = db.batch()
                chunk.forEach { card ->
                    if (card.docId.isNotBlank() && card.ownerId.isNotBlank()) {
                        batch.set(
                            db.collection("card_directory").document(card.docId),
                            cardDirectoryMap(card),
                        )
                        synced++
                    }
                }
                batch.commit().await()
            }
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            db.collection("admin_audit_logs").document(logId).set(
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.SYNC_CARD_DIR.name,
                    "targetLabel" to "card_directory ($synced cards)",
                    "reason" to "Synced $synced cards to non-secret transfer directory",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            ).await()
            Result.success(synced)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "card_directory")
            Result.failure(e)
        }
    }

    private fun cardDirectoryMap(
        card: VirtualCard,
        active: Boolean = card.parsedStatus == CardStatus.ACTIVE && !card.isExpiredAt(),
        themeOverride: Int? = null,
    ): Map<String, Any> = buildMap {
        put("cardId", card.docId)
        put("ownerId", card.ownerId)
        put("ownerUsername", card.ownerUsername)
        put("ownerIdNumber", card.linkedIdNumber)
        put("cardName", card.cardName.take(60))
        put("lastFour", card.lastFour)
        put("cardTheme", (themeOverride ?: card.cardTheme).coerceIn(0, 4))
        put("active", active)
        put("updatedAt", FieldValue.serverTimestamp())
    }

    private fun logIfStillSignedIn(
        error: Throwable,
        op: OperationType,
        path: String,
        expectedUid: String,
    ) {
        val fsError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (fsError == null && error is CancellationException) return
        if (auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(fsError ?: error, op, path)
        }
    }
}
