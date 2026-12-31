package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.CardStatus
import com.example.data.model.ContactlessSession
import com.example.data.model.ContactlessStatus
import com.example.data.model.UserProfile
import com.example.data.model.VirtualCard
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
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
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class ContactlessRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val random = SecureRandom()
    private val alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"

    private fun requireUid(): String =
        auth.currentUser?.uid ?: throw IllegalStateException("Please sign in first.")

    private fun generateToken(): String = buildString(6) {
        repeat(6) { append(alphabet[random.nextInt(alphabet.length)]) }
    }

    fun sessionIdForToken(token: String): String = "cs_${token.trim().uppercase()}"

    fun generateReferenceNumber(): String {
        val date = SimpleDateFormat("yyyyMMdd", Locale.US).format(Date())
        val suffix = "%04d".format(Locale.US, random.nextInt(10000))
        return "REF-$date-$suffix"
    }

    suspend fun createWaitingSession(
        receiverProfile: UserProfile,
        receiverCard: VirtualCard,
        amount: Long,
        channel: String = "CONTACTLESS",
    ): Result<ContactlessSession> {
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (amount <= 0L || amount > 100_000_000L) {
            return Result.failure(IllegalArgumentException("Invalid amount"))
        }
        if (!receiverCard.isUsable) {
            return Result.failure(IllegalStateException("Selected card is not active or expired"))
        }
        return try {
            var token = generateToken()
            var sessionId = sessionIdForToken(token)
            repeat(5) {
                val snap = db.collection("contactless_sessions").document(sessionId).get().await()
                if (!snap.exists()) return@repeat
                token = generateToken()
                sessionId = sessionIdForToken(token)
            }
            val expiresAt = Timestamp(Date(System.currentTimeMillis() + 5 * 60_000L))
            val cardName = receiverCard.cardName.ifBlank { receiverCard.parsedTheme.labelEn }.take(60)
            val safeChannel = if (channel in listOf("BLE", "NFC", "CONTACTLESS")) channel else "CONTACTLESS"
            val payload = mapOf(
                "sessionId" to sessionId,
                "token" to token,
                "status" to ContactlessStatus.WAITING_SENDER.name,
                "channel" to safeChannel,
                "amount" to amount,
                "recipientId" to uid,
                "recipientUsername" to receiverProfile.username,
                "recipientName" to receiverProfile.displayName.take(80),
                "recipientCardId" to receiverCard.docId,
                "recipientCardName" to cardName,
                "recipientCardLastFour" to receiverCard.lastFour,
                "receiverApproved" to false,
                "senderApproved" to false,
                "expiresAt" to expiresAt,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
            db.collection("contactless_sessions").document(sessionId).set(payload).await()
            Result.success(
                ContactlessSession(
                    docId = sessionId,
                    sessionId = sessionId,
                    token = token,
                    status = ContactlessStatus.WAITING_SENDER.name,
                    channel = safeChannel,
                    amount = amount,
                    recipientId = uid,
                    recipientUsername = receiverProfile.username,
                    recipientName = receiverProfile.displayName,
                    recipientCardId = receiverCard.docId,
                    recipientCardName = cardName,
                    recipientCardLastFour = receiverCard.lastFour,
                    expiresAt = expiresAt,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "contactless_sessions")
            Result.failure(e)
        }
    }

    fun observeSession(sessionId: String): Flow<ContactlessSession?> =
        db.collection("contactless_sessions").document(sessionId)
            .snapshots()
            .map { snap ->
                if (snap.exists()) {
                    snap.toObject(ContactlessSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }
            .catch { error ->
                if (error !is CancellationException) {
                    handleFirestoreError(error, OperationType.GET, "contactless_sessions/$sessionId")
                }
                throw error
            }

    suspend fun joinSessionAsSender(
        rawToken: String,
        senderProfile: UserProfile,
        senderCard: VirtualCard,
        senderIdPhotoBase64: String?,
        channel: String,
    ): Result<ContactlessSession> {
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanToken = rawToken.trim().uppercase()
        if (!cleanToken.matches(Regex("^[A-Z0-9]{6}$"))) {
            return Result.failure(IllegalArgumentException("Invalid 6-character token"))
        }
        if (!senderCard.isUsable) {
            return Result.failure(IllegalStateException("Selected card is not active or expired"))
        }
        val sessionId = sessionIdForToken(cleanToken)
        return try {
            val ref = db.collection("contactless_sessions").document(sessionId)
            val snap = ref.get().await()
            if (!snap.exists()) {
                return Result.failure(IllegalArgumentException("No waiting payment session found for this code"))
            }
            val session = snap.toObject(ContactlessSession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?: return Result.failure(IllegalArgumentException("Invalid session"))
            if (session.parsedStatus != ContactlessStatus.WAITING_SENDER) {
                return Result.failure(IllegalStateException("This session is no longer waiting for a sender"))
            }
            if (session.recipientId == uid) {
                return Result.failure(IllegalArgumentException("You cannot pay your own device"))
            }
            val exp = session.expiresAt?.toDate()?.time ?: 0L
            if (exp > 0L && System.currentTimeMillis() > exp) {
                return Result.failure(IllegalStateException("Session expired"))
            }

            val cardName = senderCard.cardName.ifBlank { senderCard.parsedTheme.labelEn }.take(60)
            val safeChannel = if (channel in listOf("BLE", "NFC", "CONTACTLESS")) channel else "CONTACTLESS"
            val updates = buildMap<String, Any> {
                put("senderId", uid)
                put("senderUsername", senderProfile.username)
                put("senderName", senderProfile.displayName.take(80))
                put("senderCardId", senderCard.docId)
                put("senderCardName", cardName)
                put("senderCardLastFour", senderCard.lastFour)
                if (senderProfile.syncedAvatarBase64.isNotBlank()) {
                    put("senderAvatarBase64", senderProfile.syncedAvatarBase64.take(150_000))
                }
                if (!senderIdPhotoBase64.isNullOrBlank()) {
                    put("senderIdPhotoBase64", senderIdPhotoBase64.take(180_000))
                }
                put("channel", safeChannel)
                put("status", ContactlessStatus.MATCHED.name)
                put("updatedAt", FieldValue.serverTimestamp())
            }
            ref.update(updates).await()
            Result.success(
                session.copy(
                    senderId = uid,
                    senderUsername = senderProfile.username,
                    senderName = senderProfile.displayName,
                    senderCardId = senderCard.docId,
                    senderCardName = cardName,
                    senderCardLastFour = senderCard.lastFour,
                    senderAvatarBase64 = senderProfile.syncedAvatarBase64,
                    senderIdPhotoBase64 = senderIdPhotoBase64.orEmpty(),
                    channel = safeChannel,
                    status = ContactlessStatus.MATCHED.name,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "contactless_sessions/$sessionId")
            Result.failure(e)
        }
    }

    suspend fun approveAsReceiver(sessionId: String): Result<Unit> {
        return try {
            db.collection("contactless_sessions").document(sessionId)
                .update(
                    mapOf(
                        "receiverApproved" to true,
                        "status" to ContactlessStatus.RECEIVER_APPROVED.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "contactless_sessions/$sessionId")
            Result.failure(e)
        }
    }

    suspend fun executeAtomicCardPayment(
        session: ContactlessSession,
    ): Result<String> {
        val uid = try {
            requireUid()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val sessionId = session.sessionId
        val referenceNumber = generateReferenceNumber()
        return try {
            val sessionRef = db.collection("contactless_sessions").document(sessionId)
            val senderCardRef = db.collection("virtual_cards").document(session.senderCardId)
            val recipientCardRef = db.collection("virtual_cards").document(session.recipientCardId)
            val txRef = db.collection("transactions").document(sessionId)

            db.runTransaction { tx ->
                val sessSnap = tx.get(sessionRef)
                val statusRaw = sessSnap.getString("status").orEmpty()
                if (statusRaw == ContactlessStatus.COMPLETED.name) {
                    throw IllegalStateException("Payment already completed")
                }
                val senderCardSnap = tx.get(senderCardRef)
                val recipientCardSnap = tx.get(recipientCardRef)

                val senderStatus = senderCardSnap.getString("status").orEmpty()
                val recipientStatus = recipientCardSnap.getString("status").orEmpty()
                if (senderStatus != CardStatus.ACTIVE.name || recipientStatus != CardStatus.ACTIVE.name) {
                    throw IllegalStateException("One of the cards is not active")
                }
                val senderBalance = senderCardSnap.getLong("balance") ?: 0L
                val recipientBalance = recipientCardSnap.getLong("balance") ?: 0L
                if (session.amount > senderBalance) {
                    throw IllegalArgumentException("INSUFFICIENT_BALANCE")
                }

                tx.update(
                    senderCardRef,
                    mapOf(
                        "balance" to senderBalance - session.amount,
                        "lastTxId" to sessionId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.update(
                    recipientCardRef,
                    mapOf(
                        "balance" to recipientBalance + session.amount,
                        "lastTxId" to sessionId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.update(
                    sessionRef,
                    mapOf(
                        "senderApproved" to true,
                        "status" to ContactlessStatus.COMPLETED.name,
                        "referenceNumber" to referenceNumber,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                val txPayload = mapOf(
                    "senderId" to uid,
                    "recipientId" to session.recipientId,
                    "senderUsername" to session.senderUsername,
                    "recipientUsername" to session.recipientUsername,
                    "senderName" to session.senderName.take(60),
                    "recipientName" to session.recipientName.take(60),
                    "amount" to session.amount,
                    "type" to "CARD_PAYMENT",
                    "method" to if (session.channel in listOf("BLE", "NFC", "CONTACTLESS")) session.channel else "CONTACTLESS",
                    "status" to "COMPLETED",
                    "participantIds" to listOf(uid, session.recipientId),
                    "cardName" to session.senderCardName.take(60),
                    "cardLastFour" to session.senderCardLastFour,
                    "referenceNumber" to referenceNumber,
                    "note" to "Contactless Virtual EGP • $referenceNumber",
                    "createdAt" to FieldValue.serverTimestamp(),
                )
                tx.set(txRef, txPayload)
            }.await()
            Result.success(referenceNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException && e !is IllegalStateException) {
                handleFirestoreError(e, OperationType.WRITE, "contactless_sessions/$sessionId")
            }
            Result.failure(e)
        }
    }

    suspend fun cancelSession(sessionId: String): Result<Unit> {
        if (sessionId.isBlank()) return Result.success(Unit)
        return try {
            db.collection("contactless_sessions").document(sessionId)
                .update(
                    mapOf(
                        "status" to ContactlessStatus.CANCELLED.name,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Result.success(Unit)
        }
    }
}
