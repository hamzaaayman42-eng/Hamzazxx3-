package com.example.data.repository

import android.util.Log
import com.example.data.localization.formatDateWestern
import com.example.data.model.CardStatus
import com.example.data.model.IdDirectoryEntry
import com.example.data.model.LandRecord
import com.example.data.model.LandTransferRequest
import com.example.data.model.LandTransferStatus
import com.example.data.model.RentalUnit
import com.example.data.model.TransactionType
import com.example.data.model.TransferMethod
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.example.data.model.isValidFourDigitIdFormat
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import java.util.Date
import java.util.UUID

class LandTradingRepository(
    private val db: FirebaseFirestore,
) {
    private fun requireUid(): String =
        Firebase.auth.currentUser?.uid ?: throw IllegalStateException("Please sign in first")

    /**
     * Exact-get lookup against minimal non-PII `id_directory/{4-digit ID}`.
     * Never browses/lists other users' IDs.
     */
    suspend fun lookupBuyerByFourDigitId(rawId: String): Result<IdDirectoryEntry?> {
        val cleanId = rawId.trim()
        if (!isValidFourDigitIdFormat(cleanId)) {
            return Result.failure(IllegalArgumentException("Enter a valid 4-digit ID (1000–9999)"))
        }
        return try {
            val snap = db.collection("id_directory").document(cleanId).get().await()
            if (!snap.exists()) return Result.success(null)
            val entry = snap.toObject(IdDirectoryEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            Result.success(entry)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "lookupBuyerByFourDigitId failed", e)
            Result.failure(e)
        }
    }

    fun observeIncomingRequests(userId: String): Flow<List<LandTransferRequest>> =
        db.collection("land_transfer_requests")
            .whereEqualTo("buyerId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(LandTransferRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { err ->
                Log.w(TAG, "observeIncomingRequests error", err)
                emit(emptyList())
            }

    fun observeOutgoingRequests(userId: String): Flow<List<LandTransferRequest>> =
        db.collection("land_transfer_requests")
            .whereEqualTo("sellerId", userId)
            .snapshots()
            .map { snap ->
                snap.toObjects(LandTransferRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { err ->
                Log.w(TAG, "observeOutgoingRequests error", err)
                emit(emptyList())
            }

    fun observeAllRequestsAdmin(): Flow<List<LandTransferRequest>> =
        db.collection("land_transfer_requests")
            .snapshots()
            .map { snap ->
                snap.toObjects(LandTransferRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { err ->
                Log.w(TAG, "observeAllRequestsAdmin error", err)
                emit(emptyList())
            }

    /**
     * Atomically locks the seller's land as PENDING_TRANSFER and creates a pending sale request.
     * Prevents double-selling simultaneously.
     */
    suspend fun createSaleRequest(
        land: LandRecord,
        sellerProfile: UserProfile,
        sellerIdNumber: String,
        sellerPayoutCard: VirtualCard?,
        buyerEntry: IdDirectoryEntry,
        salePrice: Long,
    ): Result<LandTransferRequest> {
        val sellerUid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (land.ownerId != sellerUid) {
            return Result.failure(IllegalStateException("NOT_OWNER"))
        }
        if (!land.parsedStatus.isSellable || land.activeTransferId.isNotBlank()) {
            return Result.failure(IllegalStateException("LAND_ALREADY_PENDING"))
        }
        if (buyerEntry.userId == sellerUid) {
            return Result.failure(IllegalArgumentException("CANNOT_SELL_TO_SELF"))
        }
        if (!buyerEntry.active) {
            return Result.failure(IllegalStateException("BUYER_ID_INACTIVE"))
        }
        if (salePrice <= 0L || salePrice > 100_000_000L) {
            return Result.failure(IllegalArgumentException("INVALID_PRICE"))
        }
        if (!isValidFourDigitIdFormat(sellerIdNumber)) {
            return Result.failure(IllegalStateException("SELLER_ID_REQUIRED"))
        }
        if (sellerPayoutCard != null && !sellerPayoutCard.isUsable) {
            return Result.failure(IllegalStateException("PAYOUT_CARD_UNUSABLE"))
        }

        val requestId = "ltr_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val payoutType = if (sellerPayoutCard != null) "CARD" else "WALLET"

        return try {
            val landRef = db.collection("land_records").document(land.docId)
            val reqRef = db.collection("land_transfer_requests").document(requestId)

            val requestData = buildMap<String, Any> {
                put("requestId", requestId)
                put("landId", land.docId)
                put("landNumber", land.landNumber)
                if (land.parcelName.isNotBlank()) put("parcelName", land.parcelName)
                if (land.location.isNotBlank()) put("location", land.location)
                put("sellerId", sellerUid)
                put("sellerIdNumber", sellerIdNumber)
                put("sellerName", sellerProfile.displayName.ifBlank { sellerProfile.username })
                put("sellerUsername", sellerProfile.username)
                if (sellerProfile.syncedAvatarBase64.isNotBlank()) {
                    put("sellerAvatarBase64", sellerProfile.syncedAvatarBase64.take(145_000))
                }
                put("sellerPayoutType", payoutType)
                if (sellerPayoutCard != null) {
                    put("sellerCardId", sellerPayoutCard.docId)
                    put("sellerCardLastFour", sellerPayoutCard.lastFour)
                }
                put("buyerId", buyerEntry.userId)
                put("buyerIdNumber", buyerEntry.idNumber)
                put("buyerName", buyerEntry.displayName)
                put("buyerUsername", buyerEntry.username)
                put("salePrice", salePrice)
                put("status", LandTransferStatus.PENDING_APPROVAL.name)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            db.runTransaction { tx ->
                val landSnap = tx.get(landRef)
                if (!landSnap.exists()) throw IllegalStateException("LAND_NOT_FOUND")
                val ownerId = landSnap.getString("ownerId").orEmpty()
                val currentStatus = landSnap.getString("status").orEmpty()
                val activeId = landSnap.getString("activeTransferId").orEmpty()
                if (ownerId != sellerUid) throw IllegalStateException("NOT_OWNER")
                if (currentStatus == "PENDING_TRANSFER" || activeId.isNotBlank()) {
                    throw IllegalStateException("LAND_ALREADY_PENDING")
                }

                tx.update(
                    landRef,
                    mapOf(
                        "status" to "PENDING_TRANSFER",
                        "activeTransferId" to requestId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(reqRef, requestData)
            }.await()

            Result.success(
                LandTransferRequest(
                    docId = requestId,
                    requestId = requestId,
                    landId = land.docId,
                    landNumber = land.landNumber,
                    parcelName = land.parcelName,
                    location = land.location,
                    sellerId = sellerUid,
                    sellerIdNumber = sellerIdNumber,
                    sellerName = sellerProfile.displayName.ifBlank { sellerProfile.username },
                    sellerUsername = sellerProfile.username,
                    sellerAvatarBase64 = sellerProfile.syncedAvatarBase64,
                    sellerPayoutType = payoutType,
                    sellerCardId = sellerPayoutCard?.docId.orEmpty(),
                    sellerCardLastFour = sellerPayoutCard?.lastFour.orEmpty(),
                    buyerId = buyerEntry.userId,
                    buyerIdNumber = buyerEntry.idNumber,
                    buyerName = buyerEntry.displayName,
                    buyerUsername = buyerEntry.username,
                    salePrice = salePrice,
                    status = LandTransferStatus.PENDING_APPROVAL.name,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "createSaleRequest failed", e)
            Result.failure(e)
        }
    }

    /**
     * Allows the seller to cancel or the buyer to reject a pending request,
     * atomically restoring the land back to OWNED status.
     */
    suspend fun cancelOrRejectRequest(
        request: LandTransferRequest,
        newStatus: LandTransferStatus,
    ): Result<Unit> {
        requireUid()
        if (newStatus != LandTransferStatus.CANCELLED && newStatus != LandTransferStatus.REJECTED) {
            return Result.failure(IllegalArgumentException("Invalid status transition"))
        }
        val reqId = request.effectiveId
        return try {
            val reqRef = db.collection("land_transfer_requests").document(reqId)
            val landRef = db.collection("land_records").document(request.landId)

            val batch = db.batch()
            batch.update(
                reqRef,
                mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.update(
                landRef,
                mapOf(
                    "status" to "OWNED",
                    "activeTransferId" to "",
                    "updatedAt" to FieldValue.serverTimestamp(),
                ),
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "cancelOrRejectRequest failed", e)
            Result.failure(e)
        }
    }

    /**
     * Atomic P2P purchase executed by Buyer:
     * 1. Verifies request is still pending and buyer balance covers salePrice.
     * 2. Debits buyer's card or main wallet.
     * 3. Credits seller's chosen card or main wallet via FieldValue.increment (zero balance leak).
     * 4. Transfers land ownership & appends full ownershipHistory record.
     * 5. Marks land_transfer_requests/{requestId} as COMPLETED.
     * 6. Writes immutable transactions/{requestId} (type = LAND_TRANSFER, method = LAND_TRADE).
     */
    suspend fun executeAtomicLandPurchase(
        request: LandTransferRequest,
        buyerProfile: UserProfile,
        buyerIdNumber: String,
        buyerPaymentCard: VirtualCard?,
    ): Result<Unit> {
        val buyerUid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (request.buyerId != buyerUid) {
            return Result.failure(IllegalStateException("UNAUTHORIZED_BUYER"))
        }
        if (!request.parsedStatus.isPending) {
            return Result.failure(IllegalStateException("REQUEST_NOT_PENDING"))
        }
        if (!isValidFourDigitIdFormat(buyerIdNumber)) {
            return Result.failure(IllegalStateException("BUYER_ID_REQUIRED"))
        }
        if (buyerPaymentCard != null && !buyerPaymentCard.isUsable) {
            return Result.failure(IllegalStateException("CARD_UNUSABLE"))
        }

        val reqId = request.effectiveId
        val paymentType = if (buyerPaymentCard != null) "CARD" else "WALLET"
        val paymentLabel = if (buyerPaymentCard != null) {
            "Card •••• ${buyerPaymentCard.lastFour}"
        } else {
            "Main Wallet"
        }
        val dateLabel = formatDateWestern(Date(), "dd/MM/yyyy HH:mm")

        return try {
            val reqRef = db.collection("land_transfer_requests").document(reqId)
            val landRef = db.collection("land_records").document(request.landId)
            val txRef = db.collection("transactions").document(reqId)
            val buyerCardRef = buyerPaymentCard?.let { db.collection("virtual_cards").document(it.docId) }
            val buyerUserRef = db.collection("users").document(buyerUid)
            val sellerCardRef = if (request.sellerPayoutType == "CARD" && request.sellerCardId.isNotBlank()) {
                db.collection("virtual_cards").document(request.sellerCardId)
            } else null
            val sellerUserRef = db.collection("users").document(request.sellerId)

            db.runTransaction { tx ->
                val reqSnap = tx.get(reqRef)
                if (!reqSnap.exists()) throw IllegalStateException("REQUEST_NOT_FOUND")
                val status = reqSnap.getString("status").orEmpty()
                if (status != "PENDING_APPROVAL" && status != "APPROVED") {
                    throw IllegalStateException("REQUEST_NOT_PENDING")
                }
                val salePrice = reqSnap.getLong("salePrice") ?: 0L
                if (salePrice <= 0L) throw IllegalStateException("INVALID_PRICE")

                // Read & check buyer balance
                if (buyerCardRef != null) {
                    val cardSnap = tx.get(buyerCardRef)
                    if (cardSnap.getString("status") != CardStatus.ACTIVE.name) {
                        throw IllegalStateException("CARD_UNUSABLE")
                    }
                    val currentBal = cardSnap.getLong("balance") ?: 0L
                    if (currentBal < salePrice) throw IllegalStateException("INSUFFICIENT_BALANCE")
                    tx.update(
                        buyerCardRef,
                        mapOf(
                            "balance" to currentBal - salePrice,
                            "lastTxId" to reqId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    val userSnap = tx.get(buyerUserRef)
                    val currentBal = userSnap.getLong("balance") ?: 0L
                    if (currentBal < salePrice) throw IllegalStateException("INSUFFICIENT_BALANCE")
                    tx.update(
                        buyerUserRef,
                        mapOf(
                            "balance" to currentBal - salePrice,
                            "lastTransferId" to reqId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }

                // Read land to preserve ownershipHistory (buyer can't client-read, so check? Wait: rules allow transaction!)
                // Note: In Firestore client SDK, tx.get(landRef) requires client read permission.
                // To avoid PERMISSION_DENIED on buyer reading seller's land, we append history via FieldValue.arrayUnion!
                val historyEntry = mapOf<String, Any>(
                    "action" to "SALE",
                    "previousOwnerId" to request.sellerId,
                    "previousOwnerName" to request.sellerName,
                    "previousOwnerUsername" to request.sellerUsername,
                    "ownerId" to buyerUid,
                    "ownerName" to buyerProfile.displayName.ifBlank { buyerProfile.username },
                    "price" to salePrice,
                    "dateLabel" to dateLabel,
                )

                // Credit seller atomically via increment (no need to read seller's private balance)
                if (sellerCardRef != null) {
                    tx.update(
                        sellerCardRef,
                        mapOf(
                            "balance" to FieldValue.increment(salePrice),
                            "lastTxId" to reqId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    tx.update(
                        sellerUserRef,
                        mapOf(
                            "balance" to FieldValue.increment(salePrice),
                            "lastTransferId" to reqId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }

                val landUpdates = buildMap<String, Any> {
                    put("ownerId", buyerUid)
                    put("ownerIdNumber", buyerIdNumber)
                    put("ownerName", buyerProfile.displayName.ifBlank { buyerProfile.username })
                    put("ownerUsername", buyerProfile.username)
                    put("price", salePrice)
                    put("amountPaid", salePrice)
                    put("paymentSourceType", paymentType)
                    if (buyerPaymentCard != null) {
                        put("paymentSourceCardId", buyerPaymentCard.docId)
                    }
                    put("paymentSourceLabel", paymentLabel)
                    put("recipientEntity", request.sellerName)
                    put("status", "OWNED")
                    put("activeTransferId", "")
                    put("ownershipHistory", FieldValue.arrayUnion(historyEntry))
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.update(landRef, landUpdates)

                val reqUpdates = buildMap<String, Any> {
                    put("status", LandTransferStatus.COMPLETED.name)
                    put("buyerPaymentType", paymentType)
                    if (buyerPaymentCard != null) {
                        put("buyerCardId", buyerPaymentCard.docId)
                        put("buyerCardLastFour", buyerPaymentCard.lastFour)
                    }
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.update(reqRef, reqUpdates)

                val txMap = buildMap<String, Any> {
                    put("senderId", buyerUid)
                    put("recipientId", request.sellerId)
                    put("senderUsername", buyerProfile.username)
                    put("recipientUsername", request.sellerUsername)
                    put("senderName", buyerProfile.displayName.ifBlank { buyerProfile.username })
                    put("recipientName", request.sellerName)
                    put("amount", salePrice)
                    put("type", TransactionType.LAND_TRANSFER.name)
                    put("method", TransferMethod.LAND_TRADE.name)
                    put("status", "COMPLETED")
                    put("participantIds", listOf(buyerUid, request.sellerId))
                    if (buyerPaymentCard != null) put("cardLastFour", buyerPaymentCard.lastFour)
                    put("landId", request.landId)
                    put("note", "Land ${request.landNumber} — ${request.displayLandTitle}")
                    put("createdAt", FieldValue.serverTimestamp())
                }
                tx.set(txRef, txMap)
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "executeAtomicLandPurchase failed", e)
            Result.failure(e)
        }
    }

    /**
     * Atomically locks the owner's land as PENDING_TRANSFER and creates a P2P rental request.
     * Supports billing per MINUTES, HOURS, or DAYS.
     */
    suspend fun createRentalRequest(
        land: LandRecord,
        ownerProfile: UserProfile,
        ownerIdNumber: String,
        ownerPayoutCard: VirtualCard?,
        tenantEntry: IdDirectoryEntry,
        rentalUnit: RentalUnit,
        ratePerUnit: Long,
        durationCount: Long,
    ): Result<LandTransferRequest> {
        val ownerUid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (land.ownerId != ownerUid) return Result.failure(IllegalStateException("NOT_OWNER"))
        if (!land.parsedStatus.isSellable || land.activeTransferId.isNotBlank()) {
            return Result.failure(IllegalStateException("LAND_ALREADY_PENDING"))
        }
        if (land.isCurrentlyRented()) {
            return Result.failure(IllegalStateException("LAND_ALREADY_RENTED"))
        }
        if (tenantEntry.userId == ownerUid) return Result.failure(IllegalArgumentException("CANNOT_RENT_TO_SELF"))
        if (!tenantEntry.active) return Result.failure(IllegalStateException("BUYER_ID_INACTIVE"))
        if (ratePerUnit <= 0L || durationCount <= 0L || durationCount > 36_500L) {
            return Result.failure(IllegalArgumentException("INVALID_RENTAL_TERMS"))
        }
        val totalRent = ratePerUnit.checkedTimes(durationCount)
        if (totalRent <= 0L || totalRent > 100_000_000L) {
            return Result.failure(IllegalArgumentException("INVALID_PRICE"))
        }
        if (!isValidFourDigitIdFormat(ownerIdNumber)) {
            return Result.failure(IllegalStateException("SELLER_ID_REQUIRED"))
        }
        if (ownerPayoutCard != null && !ownerPayoutCard.isUsable) {
            return Result.failure(IllegalStateException("PAYOUT_CARD_UNUSABLE"))
        }

        val requestId = "lrt_${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val payoutType = if (ownerPayoutCard != null) "CARD" else "WALLET"

        return try {
            val landRef = db.collection("land_records").document(land.docId)
            val reqRef = db.collection("land_transfer_requests").document(requestId)

            val requestData = buildMap<String, Any> {
                put("requestId", requestId)
                put("landId", land.docId)
                put("landNumber", land.landNumber)
                if (land.parcelName.isNotBlank()) put("parcelName", land.parcelName)
                if (land.location.isNotBlank()) put("location", land.location)
                put("sellerId", ownerUid)
                put("sellerIdNumber", ownerIdNumber)
                put("sellerName", ownerProfile.displayName.ifBlank { ownerProfile.username })
                put("sellerUsername", ownerProfile.username)
                if (ownerProfile.syncedAvatarBase64.isNotBlank()) {
                    put("sellerAvatarBase64", ownerProfile.syncedAvatarBase64.take(145_000))
                }
                put("sellerPayoutType", payoutType)
                if (ownerPayoutCard != null) {
                    put("sellerCardId", ownerPayoutCard.docId)
                    put("sellerCardLastFour", ownerPayoutCard.lastFour)
                }
                put("buyerId", tenantEntry.userId)
                put("buyerIdNumber", tenantEntry.idNumber)
                put("buyerName", tenantEntry.displayName)
                put("buyerUsername", tenantEntry.username)
                put("salePrice", totalRent)
                put("requestType", "RENT")
                put("rentalUnit", rentalUnit.name)
                put("rentalRate", ratePerUnit)
                put("rentalDuration", durationCount)
                put("status", LandTransferStatus.PENDING_APPROVAL.name)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
            }

            db.runTransaction { tx ->
                val landSnap = tx.get(landRef)
                if (!landSnap.exists()) throw IllegalStateException("LAND_NOT_FOUND")
                val ownerId = landSnap.getString("ownerId").orEmpty()
                val currentStatus = landSnap.getString("status").orEmpty()
                val activeId = landSnap.getString("activeTransferId").orEmpty()
                if (ownerId != ownerUid) throw IllegalStateException("NOT_OWNER")
                if (currentStatus == "PENDING_TRANSFER" || activeId.isNotBlank()) {
                    throw IllegalStateException("LAND_ALREADY_PENDING")
                }

                tx.update(
                    landRef,
                    mapOf(
                        "status" to "PENDING_TRANSFER",
                        "activeTransferId" to requestId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )
                tx.set(reqRef, requestData)
            }.await()

            Result.success(
                LandTransferRequest(
                    docId = requestId,
                    requestId = requestId,
                    landId = land.docId,
                    landNumber = land.landNumber,
                    parcelName = land.parcelName,
                    location = land.location,
                    sellerId = ownerUid,
                    sellerIdNumber = ownerIdNumber,
                    sellerName = ownerProfile.displayName.ifBlank { ownerProfile.username },
                    sellerUsername = ownerProfile.username,
                    sellerAvatarBase64 = ownerProfile.syncedAvatarBase64,
                    sellerPayoutType = payoutType,
                    sellerCardId = ownerPayoutCard?.docId.orEmpty(),
                    sellerCardLastFour = ownerPayoutCard?.lastFour.orEmpty(),
                    buyerId = tenantEntry.userId,
                    buyerIdNumber = tenantEntry.idNumber,
                    buyerName = tenantEntry.displayName,
                    buyerUsername = tenantEntry.username,
                    salePrice = totalRent,
                    requestType = "RENT",
                    rentalUnit = rentalUnit.name,
                    rentalRate = ratePerUnit,
                    rentalDuration = durationCount,
                    status = LandTransferStatus.PENDING_APPROVAL.name,
                ),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "createRentalRequest failed", e)
            Result.failure(e)
        }
    }

    /**
     * Atomic P2P rental acceptance executed by Tenant:
     * Keeps ownerId as landlord, marks land rentalStatus = RENTED with expiry timestamp,
     * transfers total rent atomically, appends history entry, and writes immutable transaction.
     */
    suspend fun executeAtomicLandRental(
        request: LandTransferRequest,
        tenantProfile: UserProfile,
        tenantPaymentCard: VirtualCard?,
    ): Result<Unit> {
        val tenantUid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (request.buyerId != tenantUid) return Result.failure(IllegalStateException("UNAUTHORIZED_BUYER"))
        if (!request.parsedStatus.isPending) return Result.failure(IllegalStateException("REQUEST_NOT_PENDING"))
        if (tenantPaymentCard != null && !tenantPaymentCard.isUsable) {
            return Result.failure(IllegalStateException("CARD_UNUSABLE"))
        }

        val reqId = request.effectiveId
        val paymentType = if (tenantPaymentCard != null) "CARD" else "WALLET"
        val unit = request.parsedRentalUnit
        val nowMs = System.currentTimeMillis()
        val expiresAtDate = Date(nowMs + request.rentalDuration.coerceAtLeast(1L) * unit.millisFactor)
        val expiresAtTimestamp = Timestamp(expiresAtDate)
        val dateLabel = formatDateWestern(Date(nowMs), "dd/MM/yyyy HH:mm")

        return try {
            val reqRef = db.collection("land_transfer_requests").document(reqId)
            val landRef = db.collection("land_records").document(request.landId)
            val txRef = db.collection("transactions").document(reqId)
            val tenantCardRef = tenantPaymentCard?.let { db.collection("virtual_cards").document(it.docId) }
            val tenantUserRef = db.collection("users").document(tenantUid)
            val ownerCardRef = if (request.sellerPayoutType == "CARD" && request.sellerCardId.isNotBlank()) {
                db.collection("virtual_cards").document(request.sellerCardId)
            } else null
            val ownerUserRef = db.collection("users").document(request.sellerId)

            db.runTransaction { tx ->
                val reqSnap = tx.get(reqRef)
                if (!reqSnap.exists()) throw IllegalStateException("REQUEST_NOT_FOUND")
                val status = reqSnap.getString("status").orEmpty()
                if (status != "PENDING_APPROVAL" && status != "APPROVED") {
                    throw IllegalStateException("REQUEST_NOT_PENDING")
                }
                val totalRent = reqSnap.getLong("salePrice") ?: 0L
                if (totalRent <= 0L) throw IllegalStateException("INVALID_PRICE")

                if (tenantCardRef != null) {
                    val cardSnap = tx.get(tenantCardRef)
                    if (cardSnap.getString("status") != CardStatus.ACTIVE.name) {
                        throw IllegalStateException("CARD_UNUSABLE")
                    }
                    val currentBal = cardSnap.getLong("balance") ?: 0L
                    if (currentBal < totalRent) throw IllegalStateException("INSUFFICIENT_BALANCE")
                    tx.update(
                        tenantCardRef,
                        mapOf(
                            "balance" to currentBal - totalRent,
                            "lastTxId" to reqId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    val userSnap = tx.get(tenantUserRef)
                    val currentBal = userSnap.getLong("balance") ?: 0L
                    if (currentBal < totalRent) throw IllegalStateException("INSUFFICIENT_BALANCE")
                    tx.update(
                        tenantUserRef,
                        mapOf(
                            "balance" to currentBal - totalRent,
                            "lastTransferId" to reqId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }

                if (ownerCardRef != null) {
                    tx.update(
                        ownerCardRef,
                        mapOf(
                            "balance" to FieldValue.increment(totalRent),
                            "lastTxId" to reqId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                } else {
                    tx.update(
                        ownerUserRef,
                        mapOf(
                            "balance" to FieldValue.increment(totalRent),
                            "lastTransferId" to reqId,
                            "updatedAt" to FieldValue.serverTimestamp(),
                        ),
                    )
                }

                val historyEntry = mapOf<String, Any>(
                    "action" to "RENT",
                    "ownerId" to request.sellerId,
                    "ownerName" to request.sellerName,
                    "tenantId" to tenantUid,
                    "tenantName" to tenantProfile.displayName.ifBlank { tenantProfile.username },
                    "rentalUnit" to unit.name,
                    "rentalRate" to request.rentalRate,
                    "rentalDuration" to request.rentalDuration,
                    "price" to totalRent,
                    "dateLabel" to dateLabel,
                )

                tx.update(
                    landRef,
                    mapOf(
                        "status" to "OWNED",
                        "activeTransferId" to "",
                        "isRentable" to true,
                        "rentalStatus" to "RENTED",
                        "rentalRate" to request.rentalRate,
                        "rentalUnit" to unit.name,
                        "rentalDuration" to request.rentalDuration,
                        "rentedByUserId" to tenantUid,
                        "rentedByName" to tenantProfile.displayName.ifBlank { tenantProfile.username },
                        "rentedByUsername" to tenantProfile.username,
                        "rentalTotalPrice" to totalRent,
                        "rentalExpiresAt" to expiresAtTimestamp,
                        "ownershipHistory" to FieldValue.arrayUnion(historyEntry),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                )

                val reqUpdates = buildMap<String, Any> {
                    put("status", LandTransferStatus.COMPLETED.name)
                    put("buyerPaymentType", paymentType)
                    if (tenantPaymentCard != null) {
                        put("buyerCardId", tenantPaymentCard.docId)
                        put("buyerCardLastFour", tenantPaymentCard.lastFour)
                    }
                    put("rentalExpiresAt", expiresAtTimestamp)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.update(reqRef, reqUpdates)

                val txMap = buildMap<String, Any> {
                    put("senderId", tenantUid)
                    put("recipientId", request.sellerId)
                    put("senderUsername", tenantProfile.username)
                    put("recipientUsername", request.sellerUsername)
                    put("senderName", tenantProfile.displayName.ifBlank { tenantProfile.username })
                    put("recipientName", request.sellerName)
                    put("amount", totalRent)
                    put("type", TransactionType.LAND_TRANSFER.name)
                    put("method", TransferMethod.LAND_TRADE.name)
                    put("status", "COMPLETED")
                    put("participantIds", listOf(tenantUid, request.sellerId))
                    if (tenantPaymentCard != null) put("cardLastFour", tenantPaymentCard.lastFour)
                    put("landId", request.landId)
                    put("note", "Rent ${request.landNumber} (${request.rentalDuration} ${unit.unitShort(false)})")
                    put("createdAt", FieldValue.serverTimestamp())
                }
                tx.set(txRef, txMap)
            }.await()

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "executeAtomicLandRental failed", e)
            Result.failure(e)
        }
    }

    private fun Long.checkedTimes(other: Long): Long {
        if (this == 0L || other == 0L) return 0L
        val res = this * other
        return if (res / other != this) -1L else res
    }

    private companion object {
        const val TAG = "LandTradingRepo"
    }
}
