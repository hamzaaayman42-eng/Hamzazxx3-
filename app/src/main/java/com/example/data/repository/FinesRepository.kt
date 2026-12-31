package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.AuditActionType
import com.example.data.model.BOOTSTRAPPED_ADMIN_NAME
import com.example.data.model.CardStatus
import com.example.data.model.FINE_PAYMENT_WINDOW_MILLIS
import com.example.data.model.FineRecord
import com.example.data.model.FineStatus
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.data.model.computeFinePenalty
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
import java.util.Date
import java.util.UUID

/**
 * Handles submitting user fines, Admin review (approve / reject / delete),
 * real-time observation, and atomic payment with hourly late penalty calculation.
 */
class FinesRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Please sign in first.")

    private fun adminLabel(): String =
        auth.currentUser?.displayName?.takeIf { it.isNotBlank() } ?: BOOTSTRAPPED_ADMIN_NAME

    fun observeMyReceivedFines(userId: String): Flow<List<FineRecord>> =
        db.collection("fines")
            .whereEqualTo("defendantId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(FineRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.approvedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logIfStillSignedIn(error, OperationType.LIST, "fines", userId)
                throw error
            }

    fun observeMySubmittedFines(userId: String): Flow<List<FineRecord>> =
        db.collection("fines")
            .whereEqualTo("reporterId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(FineRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logIfStillSignedIn(error, OperationType.LIST, "fines", userId)
                throw error
            }

    fun observeAllFinesAdmin(): Flow<List<FineRecord>> =
        db.collection("fines")
            .snapshots()
            .map { snap ->
                snap.toObjects(FineRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                auth.currentUser?.uid?.let { logIfStillSignedIn(error, OperationType.LIST, "fines", it) }
                throw error
            }

    suspend fun submitFine(
        reporterProfile: UserProfile,
        defendantUid: String,
        defendantUsername: String,
        defendantName: String,
        defendantIdNumber: String,
        baseAmount: Long,
        description: String,
    ): Result<FineRecord> {
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanDesc = description.trim().take(300)
        if (defendantUid.isBlank() || defendantUid == uid) {
            return Result.failure(IllegalArgumentException("INVALID_DEFENDANT"))
        }
        if (baseAmount <= 0L || baseAmount > 100_000_000L) {
            return Result.failure(IllegalArgumentException("INVALID_AMOUNT"))
        }
        if (cleanDesc.length < 3) {
            return Result.failure(IllegalArgumentException("DESCRIPTION_REQUIRED"))
        }

        val fineId = "fine_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val payload = buildMap<String, Any> {
            put("fineId", fineId)
            put("reporterId", uid)
            put("reporterUsername", reporterProfile.username)
            put("reporterName", reporterProfile.displayName.take(80))
            put("defendantId", defendantUid)
            put("defendantUsername", defendantUsername)
            put("defendantName", defendantName.take(80))
            if (defendantIdNumber.isNotBlank()) put("defendantIdNumber", defendantIdNumber)
            put("baseAmount", baseAmount)
            put("description", cleanDesc)
            put("status", FineStatus.PENDING_REVIEW.name)
            put("hourlyPenalty", 100L)
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
        }

        return try {
            db.collection("fines").document(fineId).set(payload).await()
            Result.success(
                FineRecord(
                    docId = fineId,
                    fineId = fineId,
                    reporterId = uid,
                    reporterUsername = reporterProfile.username,
                    reporterName = reporterProfile.displayName,
                    defendantId = defendantUid,
                    defendantUsername = defendantUsername,
                    defendantName = defendantName,
                    defendantIdNumber = defendantIdNumber,
                    baseAmount = baseAmount,
                    description = cleanDesc,
                    status = FineStatus.PENDING_REVIEW.name,
                    hourlyPenalty = 100L,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "fines/$fineId")
            Result.failure(e)
        }
    }

    suspend fun adminApproveFine(
        fine: FineRecord,
        hourlyPenalty: Long = 100L,
        adminNote: String = "",
    ): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (fine.parsedStatus != FineStatus.PENDING_REVIEW) {
            return Result.failure(IllegalStateException("Fine is not pending review"))
        }
        val safePenalty = hourlyPenalty.coerceIn(1L, 1_000_000L)
        val nowMillis = System.currentTimeMillis()
        val dueDate = Date(nowMillis + FINE_PAYMENT_WINDOW_MILLIS)
        val cleanNote = adminNote.trim().take(200)
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"

        return try {
            val batch = db.batch()
            val fineUpdate = buildMap<String, Any> {
                put("status", FineStatus.APPROVED.name)
                put("adminId", adminId)
                if (cleanNote.isNotBlank()) put("adminNote", cleanNote)
                put("hourlyPenalty", safePenalty)
                put("approvedAt", FieldValue.serverTimestamp())
                put("dueAt", Timestamp(dueDate))
                put("updatedAt", FieldValue.serverTimestamp())
            }
            batch.update(db.collection("fines").document(fine.effectiveId), fineUpdate)
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.APPROVE_FINE.name,
                    "targetUserId" to fine.defendantId,
                    "targetLabel" to "Fine @${fine.defendantUsername} (${fine.baseAmount})",
                    "amount" to fine.baseAmount,
                    "reason" to "Approved fine: ${fine.description}".take(240),
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "fines/${fine.effectiveId}")
            Result.failure(e)
        }
    }

    suspend fun adminRejectFine(
        fine: FineRecord,
        reason: String,
    ): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (fine.parsedStatus != FineStatus.PENDING_REVIEW) {
            return Result.failure(IllegalStateException("Fine is not pending review"))
        }
        val cleanReason = reason.trim().ifBlank { "Rejected by admin" }.take(200)
        val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"

        return try {
            val batch = db.batch()
            batch.update(
                db.collection("fines").document(fine.effectiveId),
                mapOf(
                    "status" to FineStatus.REJECTED.name,
                    "adminId" to adminId,
                    "adminNote" to cleanReason,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.REJECT_FINE.name,
                    "targetUserId" to fine.defendantId,
                    "targetLabel" to "Rejected fine @${fine.defendantUsername}",
                    "amount" to fine.baseAmount,
                    "reason" to cleanReason,
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "fines/${fine.effectiveId}")
            Result.failure(e)
        }
    }

    suspend fun adminDeleteFine(fine: FineRecord): Result<Unit> {
        val adminId = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        return try {
            val logId = "log_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            val batch = db.batch()
            batch.delete(db.collection("fines").document(fine.effectiveId))
            batch.set(
                db.collection("admin_audit_logs").document(logId),
                mapOf(
                    "adminId" to adminId,
                    "adminName" to adminLabel(),
                    "actionType" to AuditActionType.REJECT_FINE.name,
                    "targetUserId" to fine.defendantId,
                    "targetLabel" to "Deleted fine @${fine.defendantUsername}",
                    "reason" to "Admin deleted fine record ${fine.effectiveId}",
                    "createdAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "fines/${fine.effectiveId}")
            Result.failure(e)
        }
    }

    /**
     * Atomically pays an approved fine from an active VirtualCard OR the defendant's Main Wallet.
     * Transaction ID equals fine.effectiveId so Firestore rules prevent double-payment and verify
     * exact card/wallet debit in a single atomic batch.
     */
    suspend fun payFineAtomically(
        fine: FineRecord,
        payerProfile: UserProfile,
        card: VirtualCard?,
    ): Result<Long> {
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (fine.defendantId != uid) {
            return Result.failure(IllegalArgumentException("NOT_DEFENDANT"))
        }
        if (fine.parsedStatus != FineStatus.APPROVED) {
            return Result.failure(IllegalStateException("FINE_NOT_APPROVED"))
        }
        if (card != null && (card.ownerId != uid || card.parsedStatus != CardStatus.ACTIVE || card.isExpiredAt())) {
            return Result.failure(IllegalStateException("CARD_NOT_USABLE"))
        }

        val fineId = fine.effectiveId
        val txId = fineId // 1:1 mapping enables atomic cross-check in Firestore rules
        val fineRef = db.collection("fines").document(fineId)
        val txRef = db.collection("transactions").document(txId)

        return try {
            val totalPaid = db.runTransaction { tx ->
                val fineSnap = tx.get(fineRef)
                val status = fineSnap.getString("status").orEmpty()
                if (status != FineStatus.APPROVED.name) {
                    throw IllegalStateException("FINE_NOT_APPROVED")
                }
                val baseAmount = fineSnap.getLong("baseAmount") ?: fine.baseAmount
                val hourlyRate = (fineSnap.getLong("hourlyPenalty") ?: fine.hourlyPenalty).coerceAtLeast(1L)
                val dueMillis = fineSnap.getTimestamp("dueAt")?.toDate()?.time
                    ?: fineSnap.getTimestamp("approvedAt")?.toDate()?.time?.plus(FINE_PAYMENT_WINDOW_MILLIS)
                val breakdown = computeFinePenalty(
                    baseAmount = baseAmount,
                    dueAtMillis = dueMillis,
                    nowMillis = System.currentTimeMillis(),
                    hourlyPenalty = hourlyRate,
                )
                val totalDue = breakdown.totalDue

                if (card != null) {
                    val cardRef = db.collection("virtual_cards").document(card.docId)
                    val cardSnap = tx.get(cardRef)
                    val cStatus = cardSnap.getString("status").orEmpty()
                    if (cStatus != CardStatus.ACTIVE.name) {
                        throw IllegalStateException("CARD_NOT_USABLE")
                    }
                    val cardBal = cardSnap.getLong("balance") ?: 0L
                    if (cardBal < totalDue) {
                        throw IllegalArgumentException("INSUFFICIENT_BALANCE")
                    }
                    tx.update(
                        cardRef,
                        mapOf(
                            "balance" to (cardBal - totalDue),
                            "lastTxId" to txId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    val userRef = db.collection("users").document(uid)
                    val userSnap = tx.get(userRef)
                    val walletBal = userSnap.getLong("balance") ?: 0L
                    if (walletBal < totalDue) {
                        throw IllegalArgumentException("INSUFFICIENT_BALANCE")
                    }
                    tx.update(
                        userRef,
                        mapOf(
                            "balance" to (walletBal - totalDue),
                            "lastTransferId" to txId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }

                val fineUpdates = buildMap<String, Any> {
                    put("status", FineStatus.PAID.name)
                    put("paidAt", FieldValue.serverTimestamp())
                    put("paidAmount", totalDue)
                    put("paidPenalty", breakdown.latePenalty)
                    put("paidTxId", txId)
                    put("paidSourceType", if (card != null) "CARD" else "WALLET")
                    if (card != null) put("paidCardLastFour", card.lastFour)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.update(fineRef, fineUpdates)

                val noteText = buildString {
                    append(fine.description.take(120))
                    if (breakdown.latePenalty > 0L) {
                        append(" (+${breakdown.latePenalty} late fee / ${breakdown.overdueHours}h)")
                    }
                }.take(240)

                val txMap = buildMap<String, Any> {
                    put("senderId", uid)
                    put("recipientId", "SYSTEM")
                    put("senderUsername", payerProfile.username)
                    put("recipientUsername", "system")
                    put("senderName", payerProfile.displayName.take(60))
                    put("recipientName", "Fines Treasury")
                    put("amount", totalDue)
                    put("type", "FINE_PAYMENT")
                    put("method", "FINE")
                    put("status", "COMPLETED")
                    put("participantIds", listOf(uid))
                    put("note", noteText)
                    if (card != null) {
                        put("senderCardId", card.docId)
                        put("cardLastFour", card.lastFour)
                        if (card.cardName.isNotBlank()) put("cardName", card.cardName.take(60))
                    }
                    put("referenceNumber", fineId.take(24).uppercase(java.util.Locale.US))
                    put("createdAt", FieldValue.serverTimestamp())
                }
                tx.set(txRef, txMap)
                totalDue
            }.await()
            Result.success(totalPaid)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException && e !is IllegalStateException) {
                handleFirestoreError(e, OperationType.WRITE, "fines/$fineId")
            }
            Result.failure(e)
        }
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
