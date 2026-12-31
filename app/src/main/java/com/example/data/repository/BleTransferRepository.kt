package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.model.CardStatus
import com.example.proximity.BleTransferReceipt
import com.example.proximity.BleTransferSourceType
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await
import java.io.IOException

enum class BleCommitOutcome {
    SYNCED,
    ALREADY_SYNCED,
    RETRY_OFFLINE,
    FAILED_PERMANENT,
}

data class BleCommitResult(
    val outcome: BleCommitOutcome,
    val errorCode: String = "",
)

/**
 * Executes direct BLE proximity transfers atomically against Firestore without needing any
 * pre-created online session doc, transfer code, or QR code.
 *
 * Uses [FieldValue.increment] for the recipient side so the sender never reads the recipient's
 * private wallet or card balance. Strictly idempotent by [BleTransferReceipt.transferId] and
 * [BleTransferReceipt.referenceNumber].
 */
class BleTransferRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    suspend fun commitReceipt(receipt: BleTransferReceipt): BleCommitResult {
        val uid = auth.currentUser?.uid
            ?: return BleCommitResult(BleCommitOutcome.RETRY_OFFLINE, "UNAUTHENTICATED")

        if (!receipt.isValid) {
            return BleCommitResult(BleCommitOutcome.FAILED_PERMANENT, "INVALID_RECEIPT")
        }
        if (receipt.senderId != uid) {
            return BleCommitResult(BleCommitOutcome.FAILED_PERMANENT, "SENDER_MISMATCH")
        }

        return try {
            // 1. Validate ONLY sender's own document (owner-readable, never reads recipient card/balance)
            if (receipt.senderSourceType == BleTransferSourceType.CARD) {
                val cardSnap = db.collection("virtual_cards").document(receipt.senderCardId).get().await()
                if (!cardSnap.exists()) {
                    return BleCommitResult(BleCommitOutcome.FAILED_PERMANENT, "CARD_NOT_FOUND")
                }
                val status = cardSnap.getString("status").orEmpty()
                if (status != CardStatus.ACTIVE.name) {
                    return BleCommitResult(BleCommitOutcome.FAILED_PERMANENT, "CARD_INACTIVE")
                }
                val cardBal = cardSnap.getLong("balance") ?: 0L
                if (receipt.amount > cardBal) {
                    return BleCommitResult(BleCommitOutcome.FAILED_PERMANENT, "INSUFFICIENT_BALANCE")
                }
            } else {
                val userSnap = db.collection("users").document(uid).get().await()
                if (!userSnap.exists()) {
                    return BleCommitResult(BleCommitOutcome.FAILED_PERMANENT, "SENDER_NOT_FOUND")
                }
                if (userSnap.getBoolean("disabled") == true) {
                    return BleCommitResult(BleCommitOutcome.FAILED_PERMANENT, "ACCOUNT_DISABLED")
                }
                val walletBal = userSnap.getLong("balance") ?: 0L
                if (receipt.amount > walletBal) {
                    return BleCommitResult(BleCommitOutcome.FAILED_PERMANENT, "INSUFFICIENT_BALANCE")
                }
            }

            // 2. Build atomic WriteBatch (debit sender + credit recipient via increment + immutable ledger)
            val batch = db.batch()
            val txId = receipt.transferId
            val txRef = db.collection("transactions").document(txId)

            val txType = if (receipt.isWalletToWallet) "TRANSFER" else "CARD_PAYMENT"

            if (receipt.senderSourceType == BleTransferSourceType.CARD) {
                val senderCardRef = db.collection("virtual_cards").document(receipt.senderCardId)
                batch.update(
                    senderCardRef,
                    mapOf(
                        "balance" to FieldValue.increment(-receipt.amount),
                        "lastTxId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            } else {
                val senderUserRef = db.collection("users").document(uid)
                batch.update(
                    senderUserRef,
                    mapOf(
                        "balance" to FieldValue.increment(-receipt.amount),
                        "lastTransferId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            if (receipt.recipientSourceType == BleTransferSourceType.CARD) {
                val recipientCardRef = db.collection("virtual_cards").document(receipt.recipientCardId)
                batch.update(
                    recipientCardRef,
                    mapOf(
                        "balance" to FieldValue.increment(receipt.amount),
                        "lastTxId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            } else {
                val recipientUserRef = db.collection("users").document(receipt.recipientId)
                batch.update(
                    recipientUserRef,
                    mapOf(
                        "balance" to FieldValue.increment(receipt.amount),
                        "lastTransferId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
            }

            val txPayload = mutableMapOf<String, Any>(
                "senderId" to uid,
                "recipientId" to receipt.recipientId,
                "senderUsername" to receipt.senderUsername,
                "recipientUsername" to receipt.recipientUsername,
                "senderName" to receipt.senderName.take(60),
                "recipientName" to receipt.recipientName.take(60),
                "amount" to receipt.amount,
                "type" to txType,
                "method" to "BLE",
                "status" to "COMPLETED",
                "participantIds" to listOf(uid, receipt.recipientId),
                "referenceNumber" to receipt.referenceNumber,
                "note" to "BLE Proximity • ${receipt.referenceNumber}",
                "createdAt" to FieldValue.serverTimestamp(),
            )
            if (receipt.senderSourceType == BleTransferSourceType.CARD) {
                txPayload["senderCardId"] = receipt.senderCardId
                if (receipt.senderCardName.isNotBlank()) {
                    txPayload["cardName"] = receipt.senderCardName.take(60)
                }
                if (receipt.senderCardLastFour.length == 4) {
                    txPayload["cardLastFour"] = receipt.senderCardLastFour
                }
            } else if (receipt.recipientSourceType == BleTransferSourceType.CARD) {
                if (receipt.recipientCardName.isNotBlank()) {
                    txPayload["cardName"] = receipt.recipientCardName.take(60)
                }
                if (receipt.recipientCardLastFour.length == 4) {
                    txPayload["cardLastFour"] = receipt.recipientCardLastFour
                }
            }
            if (receipt.recipientSourceType == BleTransferSourceType.CARD) {
                txPayload["recipientCardId"] = receipt.recipientCardId
            }

            batch.set(txRef, txPayload)
            batch.commit().await()
            BleCommitResult(BleCommitOutcome.SYNCED)
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
                FirebaseFirestoreException.Code.ABORTED,
                -> BleCommitResult(BleCommitOutcome.RETRY_OFFLINE, e.code.name)

                FirebaseFirestoreException.Code.ALREADY_EXISTS,
                FirebaseFirestoreException.Code.PERMISSION_DENIED,
                -> {
                    if (isAlreadyCommittedByReference(uid, receipt.referenceNumber)) {
                        BleCommitResult(BleCommitOutcome.ALREADY_SYNCED)
                    } else {
                        BleCommitResult(BleCommitOutcome.FAILED_PERMANENT, e.code.name)
                    }
                }

                else -> BleCommitResult(BleCommitOutcome.RETRY_OFFLINE, e.code.name)
            }
        } catch (_: IOException) {
            BleCommitResult(BleCommitOutcome.RETRY_OFFLINE, "NETWORK_IO")
        } catch (e: Exception) {
            BleCommitResult(BleCommitOutcome.RETRY_OFFLINE, e.message.orEmpty().take(80))
        }
    }

    private suspend fun isAlreadyCommittedByReference(uid: String, referenceNumber: String): Boolean =
        runCatching {
            val snap = db.collection("transactions")
                .whereArrayContains("participantIds", uid)
                .whereEqualTo("referenceNumber", referenceNumber)
                .limit(1)
                .get()
                .await()
            !snap.isEmpty
        }.getOrDefault(false)
}
