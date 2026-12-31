package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.CardDirectoryEntry
import com.example.data.model.CardStatus
import com.example.data.model.IdDirectoryEntry
import com.example.data.model.UserProfile
import com.example.data.model.UsernameEntry
import com.example.data.model.VirtualCard
import com.example.data.model.WalletTransaction
import com.example.data.model.isValidFourDigitIdFormat
import com.example.data.model.isValidUsernameFormat
import com.example.data.model.normalizeUsernameInput
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.util.UUID

data class DirectRecipientResult(
    val userId: String,
    val username: String,
    val displayName: String,
    val idNumber: String,
    val photoUrl: String,
    val avatarPreset: Int,
    val active: Boolean,
    val activeCards: List<CardDirectoryEntry>,
)

/**
 * Remote Direct Transfer repository supporting lookup by @username OR 4-digit Digital ID,
 * listing the recipient's active bank accounts via non-secret /card_directory,
 * and atomic Card/Wallet <-> Card/Wallet transfers without proximity.
 */
class DirectTransferRepository(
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

    suspend fun lookupRecipient(rawQuery: String): Result<DirectRecipientResult?> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) return Result.success(null)

        return try {
            val found: DirectRecipientResult? = if (isValidFourDigitIdFormat(trimmed)) {
                val idSnap = db.collection("id_directory").document(trimmed).get().await()
                if (!idSnap.exists()) {
                    null
                } else {
                    val entry = idSnap.toObject(IdDirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (entry == null || entry.userId.isBlank()) {
                        null
                    } else {
                        val cards = fetchActiveRecipientCards(entry.userId)
                        val userEntry = runCatching {
                            db.collection("usernames").document(entry.username).get().await()
                                .toObject(UsernameEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                        }.getOrNull()
                        DirectRecipientResult(
                            userId = entry.userId,
                            username = entry.username,
                            displayName = userEntry?.displayName?.ifBlank { entry.displayName } ?: entry.displayName,
                            idNumber = entry.idNumber,
                            photoUrl = userEntry?.photoUrl.orEmpty(),
                            avatarPreset = userEntry?.avatarPreset ?: 0,
                            active = userEntry?.active ?: true,
                            activeCards = cards,
                        )
                    }
                }
            } else {
                val norm = normalizeUsernameInput(trimmed)
                if (!isValidUsernameFormat(norm)) {
                    return Result.failure(IllegalArgumentException("INVALID_QUERY"))
                }
                val snap = db.collection("usernames").document(norm).get().await()
                if (!snap.exists()) {
                    null
                } else {
                    val entry = snap.toObject(UsernameEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    if (entry == null || entry.userId.isBlank()) {
                        null
                    } else {
                        val cards = fetchActiveRecipientCards(entry.userId)
                        val idNum = cards.firstOrNull { it.ownerIdNumber.isNotBlank() }?.ownerIdNumber.orEmpty()
                        DirectRecipientResult(
                            userId = entry.userId,
                            username = entry.username,
                            displayName = entry.displayName,
                            idNumber = idNum,
                            photoUrl = entry.photoUrl,
                            avatarPreset = entry.avatarPreset,
                            active = entry.active,
                            activeCards = cards,
                        )
                    }
                }
            }
            Result.success(found)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "usernames/id_directory")
            Result.failure(e)
        }
    }

    private suspend fun fetchActiveRecipientCards(ownerUid: String): List<CardDirectoryEntry> {
        return try {
            val snap = db.collection("card_directory")
                .whereEqualTo("ownerId", ownerUid)
                .whereEqualTo("active", true)
                .get()
                .await()
            snap.toObjects(CardDirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                .sortedBy { it.lastFour }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * Atomically transfers funds remotely between ANY combination of Main Wallet and Active Bank Cards:
     * - Wallet -> Wallet (type="TRANSFER", method="USERNAME")
     * - Card -> Card, Card -> Wallet, Wallet -> Card (type="CARD_PAYMENT", method="DIRECT")
     */
    suspend fun executeDirectTransfer(
        transferId: String,
        senderProfile: UserProfile,
        senderCard: VirtualCard?,
        recipient: DirectRecipientResult,
        recipientCard: CardDirectoryEntry?,
        amount: Long,
        note: String,
    ): Result<WalletTransaction> {
        val senderUid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (recipient.userId.isBlank() || recipient.userId == senderUid) {
            return Result.failure(IllegalArgumentException("CANNOT_TRANSFER_SELF"))
        }
        if (amount <= 0L || amount > 100_000_000L) {
            return Result.failure(IllegalArgumentException("INVALID_AMOUNT"))
        }
        if (senderCard != null && (senderCard.ownerId != senderUid || senderCard.parsedStatus != CardStatus.ACTIVE || senderCard.isExpiredAt())) {
            return Result.failure(IllegalStateException("SENDER_CARD_UNUSABLE"))
        }
        val cleanNote = note.trim().take(200)
        val txId = transferId.ifBlank { "dir_${UUID.randomUUID().toString().replace("-", "").take(18)}" }
        val refNum = "DR-${txId.takeLast(8).uppercase(java.util.Locale.US)}"
        val usesAnyCard = senderCard != null || recipientCard != null
        val txType = if (usesAnyCard) "CARD_PAYMENT" else "TRANSFER"
        val txMethod = if (usesAnyCard) "DIRECT" else "USERNAME"

        return try {
            val txRef = db.collection("transactions").document(txId)
            val senderUserRef = db.collection("users").document(senderUid)
            val recipientUserRef = db.collection("users").document(recipient.userId)
            val senderCardRef = senderCard?.let { db.collection("virtual_cards").document(it.docId) }
            val recipientCardRef = recipientCard?.let { db.collection("virtual_cards").document(it.effectiveCardId) }

            val createdTx = db.runTransaction { tx ->
                val existingTx = tx.get(txRef)
                if (existingTx.exists()) {
                    throw IllegalStateException("DUPLICATE_TX")
                }

                // Read sender source balance
                val senderBal: Long = if (senderCardRef != null) {
                    val cSnap = tx.get(senderCardRef)
                    if (cSnap.getString("status") != CardStatus.ACTIVE.name) {
                        throw IllegalStateException("SENDER_CARD_UNUSABLE")
                    }
                    cSnap.getLong("balance") ?: 0L
                } else {
                    val uSnap = tx.get(senderUserRef)
                    if (uSnap.getBoolean("disabled") == true) {
                        throw IllegalStateException("SENDER_DISABLED")
                    }
                    uSnap.getLong("balance") ?: 0L
                }
                if (senderBal < amount) {
                    throw IllegalArgumentException("INSUFFICIENT_BALANCE")
                }

                // Read recipient destination balance
                val recipientBal: Long = if (recipientCardRef != null) {
                    val cSnap = tx.get(recipientCardRef)
                    if (cSnap.getString("status") != CardStatus.ACTIVE.name) {
                        throw IllegalStateException("RECIPIENT_CARD_UNUSABLE")
                    }
                    cSnap.getLong("balance") ?: 0L
                } else {
                    val uSnap = tx.get(recipientUserRef)
                    if (uSnap.getBoolean("disabled") == true) {
                        throw IllegalStateException("RECIPIENT_DISABLED")
                    }
                    uSnap.getLong("balance") ?: 0L
                }

                // Debit sender
                if (senderCardRef != null) {
                    tx.update(
                        senderCardRef,
                        mapOf(
                            "balance" to (senderBal - amount),
                            "lastTxId" to txId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    tx.update(
                        senderUserRef,
                        mapOf(
                            "balance" to (senderBal - amount),
                            "lastTransferId" to txId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }

                // Credit recipient
                if (recipientCardRef != null) {
                    tx.update(
                        recipientCardRef,
                        mapOf(
                            "balance" to (recipientBal + amount),
                            "lastTxId" to txId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    tx.update(
                        recipientUserRef,
                        mapOf(
                            "balance" to (recipientBal + amount),
                            "lastTransferId" to txId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }

                val cardLast4 = recipientCard?.lastFour?.takeIf { it.isNotBlank() }
                    ?: senderCard?.lastFour.orEmpty()
                val cardLabel = recipientCard?.cardName?.takeIf { it.isNotBlank() }
                    ?: senderCard?.cardName.orEmpty()

                val txMap = buildMap<String, Any> {
                    put("senderId", senderUid)
                    put("recipientId", recipient.userId)
                    put("senderUsername", senderProfile.username)
                    put("recipientUsername", recipient.username)
                    put("senderName", senderProfile.displayName.take(60))
                    put("recipientName", recipient.displayName.take(60))
                    put("amount", amount)
                    put("type", txType)
                    put("method", txMethod)
                    put("status", "COMPLETED")
                    put("participantIds", listOf(senderUid, recipient.userId))
                    if (cleanNote.isNotBlank()) put("note", cleanNote)
                    if (cardLabel.isNotBlank()) put("cardName", cardLabel.take(60))
                    if (cardLast4.isNotBlank()) put("cardLastFour", cardLast4)
                    if (senderCard != null) put("senderCardId", senderCard.docId)
                    if (recipientCard != null) put("recipientCardId", recipientCard.effectiveCardId)
                    put("referenceNumber", refNum)
                    put("createdAt", FieldValue.serverTimestamp())
                }
                tx.set(txRef, txMap)

                WalletTransaction(
                    docId = txId,
                    senderId = senderUid,
                    recipientId = recipient.userId,
                    senderUsername = senderProfile.username,
                    recipientUsername = recipient.username,
                    senderName = senderProfile.displayName,
                    recipientName = recipient.displayName,
                    amount = amount,
                    type = txType,
                    method = txMethod,
                    status = "COMPLETED",
                    participantIds = listOf(senderUid, recipient.userId),
                    note = cleanNote,
                    cardName = cardLabel,
                    cardLastFour = cardLast4,
                    referenceNumber = refNum,
                )
            }.await()
            Result.success(createdTx)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException && e !is IllegalStateException) {
                handleFirestoreError(e, OperationType.WRITE, "transactions/$txId")
            }
            Result.failure(e)
        }
    }
}
