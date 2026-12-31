package com.example.data.repository

import android.content.Context
import com.example.R
import com.example.data.firebase.OperationType
import com.example.data.firebase.arabicFriendlyError
import com.example.data.firebase.handleFirestoreError
import com.example.data.model.BOOTSTRAPPED_ADMIN_EMAIL
import com.example.data.model.ProximitySession
import com.example.data.model.QuizQuestion
import com.example.data.model.QuizResultSummary
import com.example.data.model.TransferMethod
import com.example.data.model.UserProfile
import com.example.data.model.UsernameEntry
import com.example.data.model.WalletTransaction
import com.example.data.model.calculateQuizReward
import com.example.data.model.isValidUsernameFormat
import com.example.data.model.normalizeUsernameInput
import com.example.data.quiz.DefaultQuestionBank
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
import java.util.UUID

class WalletRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth,
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("يجب تسجيل الدخول بحساب Google أولاً.")

    fun isCurrentUserAdminByEmail(): Boolean {
        val user = auth.currentUser ?: return false
        return user.isEmailVerified && user.email.equals(BOOTSTRAPPED_ADMIN_EMAIL, ignoreCase = true)
    }

    suspend fun checkIsAdmin(uid: String): Boolean {
        if (isCurrentUserAdminByEmail()) return true
        return try {
            val snap = db.collection("admins").document(uid).get().await()
            snap.exists()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    // Observe the signed-in user's wallet profile in real time (null when profile setup not yet done)
    fun observeUserProfile(userId: String): Flow<UserProfile?> =
        db.collection("users").document(userId)
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else {
                    null
                }
            }
            .catch { error ->
                logIfStillSignedIn(error, OperationType.GET, "users/$userId", userId)
                throw error
            }

    // Observe transactions where current user is sender or recipient
    fun observeUserTransactions(userId: String): Flow<List<WalletTransaction>> =
        db.collection("transactions")
            .whereArrayContains("participantIds", userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(WalletTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logIfStillSignedIn(error, OperationType.LIST, "transactions", userId)
                throw error
            }

    // Observe active user directory from /usernames where active == true
    fun observeActiveDirectory(): Flow<List<UsernameEntry>> =
        db.collection("usernames")
            .whereEqualTo("active", true)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(UsernameEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedBy { it.displayName }
            }
            .catch { error ->
                val uid = auth.currentUser?.uid
                if (uid != null) logIfStillSignedIn(error, OperationType.LIST, "usernames", uid)
                throw error
            }

    suspend fun isUsernameAvailable(rawUsername: String): Result<Boolean> {
        val username = normalizeUsernameInput(rawUsername)
        if (!isValidUsernameFormat(username)) {
            return Result.failure(
                IllegalArgumentException("يجب أن يتكون اسم المستخدم من 3 إلى 20 حرفاً إنجليزياً صغيراً أو أرقاماً أو (_).")
            )
        }
        return try {
            val snap = db.collection("usernames").document(username).get().await()
            Result.success(!snap.exists())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "usernames/$username")
            Result.failure(e)
        }
    }

    suspend fun lookupRecipientByUsername(rawUsername: String): Result<UsernameEntry?> {
        val username = normalizeUsernameInput(rawUsername)
        if (!isValidUsernameFormat(username)) {
            return Result.failure(
                IllegalArgumentException("أدخل اسم مستخدم صحيح (3-20 حرفاً إنجليزياً أو رقماً أو _).")
            )
        }
        return try {
            val snap = db.collection("usernames").document(username).get().await()
            if (!snap.exists()) {
                Result.success(null)
            } else {
                val entry = snap.toObject(UsernameEntry::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                Result.success(entry)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "usernames/$username")
            Result.failure(e)
        }
    }

    // Atomic registration reserving unique username + creating user + private email record
    suspend fun registerAccount(
        rawUsername: String,
        displayName: String,
        avatarPreset: Int,
        darkModeEnabled: Boolean,
    ): Result<UserProfile> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val username = normalizeUsernameInput(rawUsername)
        val cleanDisplay = displayName.trim()
        if (!isValidUsernameFormat(username)) {
            return Result.failure(
                IllegalArgumentException("اسم المستخدم يجب أن يكون من 3 إلى 20 حرفاً إنجليزياً صغيراً أو أرقاماً أو (_).")
            )
        }
        if (cleanDisplay.length < 2 || cleanDisplay.length > 60) {
            return Result.failure(
                IllegalArgumentException("الاسم الظاهر يجب أن يكون بين حرفين و60 حرفاً.")
            )
        }
        val photoUrl = auth.currentUser?.photoUrl?.toString().orEmpty().take(500)
        val email = auth.currentUser?.email.orEmpty().ifBlank { "$uid@google-user.local" }.take(200)
        val safePreset = avatarPreset.coerceIn(0, 7)

        return try {
            val usernameRef = db.collection("usernames").document(username)
            val userRef = db.collection("users").document(uid)
            val privateRef = db.collection("user_private").document(uid)

            db.runTransaction { tx ->
                val existingUsername = tx.get(usernameRef)
                if (existingUsername.exists()) {
                    throw IllegalArgumentException("اسم المستخدم مستخدم بالفعل، اختر اسماً آخر")
                }
                val existingUser = tx.get(userRef)
                if (existingUser.exists()) {
                    throw IllegalStateException("لديك حساب مسجل بالفعل.")
                }

                val usernameMap = buildMap<String, Any> {
                    put("userId", uid)
                    put("username", username)
                    put("displayName", cleanDisplay)
                    if (photoUrl.isNotBlank()) put("photoUrl", photoUrl)
                    put("avatarPreset", safePreset)
                    put("active", true)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                val userMap = buildMap<String, Any> {
                    put("userId", uid)
                    put("username", username)
                    put("displayName", cleanDisplay)
                    if (photoUrl.isNotBlank()) put("photoUrl", photoUrl)
                    put("avatarPreset", safePreset)
                    put("balance", 0L)
                    put("quizCompleted", false)
                    put("quizScore", 0L)
                    put("quizRewardPoints", 0L)
                    put("disabled", false)
                    put("role", "USER")
                    put("darkModeEnabled", darkModeEnabled)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                val privateMap = mapOf(
                    "userId" to uid,
                    "email" to email,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )

                tx.set(usernameRef, usernameMap)
                tx.set(userRef, userMap)
                tx.set(privateRef, privateMap)
            }.await()

            Result.success(
                UserProfile(
                    docId = uid,
                    userId = uid,
                    username = username,
                    displayName = cleanDisplay,
                    photoUrl = photoUrl,
                    avatarPreset = safePreset,
                    balance = 0L,
                    quizCompleted = false,
                    quizScore = 0L,
                    quizRewardPoints = 0L,
                    disabled = false,
                    role = "USER",
                    darkModeEnabled = darkModeEnabled,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException) {
                handleFirestoreError(e, OperationType.WRITE, "users/$uid")
            }
            Result.failure(e)
        }
    }

    suspend fun updateProfileDetails(
        profile: UserProfile,
        newDisplayName: String,
        newAvatarPreset: Int,
    ): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanName = newDisplayName.trim()
        if (cleanName.length < 2 || cleanName.length > 60) {
            return Result.failure(IllegalArgumentException("الاسم الظاهر يجب أن يكون بين حرفين و60 حرفاً."))
        }
        val safePreset = newAvatarPreset.coerceIn(0, 7)
        return try {
            val batch = db.batch()
            val userRef = db.collection("users").document(uid)
            val usernameRef = db.collection("usernames").document(profile.username)
            batch.update(
                userRef,
                mapOf(
                    "displayName" to cleanName,
                    "avatarPreset" to safePreset,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                usernameRef,
                mapOf(
                    "displayName" to cleanName,
                    "avatarPreset" to safePreset,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun updateProfilePhoto(avatarBase64: String?): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanBase64 = avatarBase64.orEmpty().take(145_000)
        return try {
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "syncedAvatarBase64" to cleanBase64,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun changeUsername(
        profile: UserProfile,
        rawNewUsername: String,
    ): Result<String> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val newUsername = normalizeUsernameInput(rawNewUsername)
        val oldUsername = profile.username
        if (!isValidUsernameFormat(newUsername)) {
            return Result.failure(
                IllegalArgumentException("اسم المستخدم يجب أن يكون من 3 إلى 20 حرفاً إنجليزياً صغيراً أو أرقاماً أو (_).")
            )
        }
        if (newUsername == oldUsername) {
            return Result.failure(IllegalArgumentException("اسم المستخدم الجديد مطابق للحالي."))
        }
        return try {
            val userRef = db.collection("users").document(uid)
            val newRef = db.collection("usernames").document(newUsername)
            val oldRef = db.collection("usernames").document(oldUsername)

            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val newSnap = tx.get(newRef)
                val oldSnap = tx.get(oldRef)

                if (!userSnap.exists()) {
                    throw IllegalStateException("تعذر العثور على الحساب.")
                }
                if (newSnap.exists()) {
                    throw IllegalArgumentException("اسم المستخدم مستخدم بالفعل، اختر اسماً آخر.")
                }

                val currentDisplay = userSnap.getString("displayName").orEmpty().ifBlank { profile.displayName }.take(60)
                val currentPhoto = userSnap.getString("photoUrl").orEmpty().take(500)
                val currentPreset = (userSnap.getLong("avatarPreset") ?: profile.avatarPreset.toLong()).toInt().coerceIn(0, 7)

                val newUsernameMap = buildMap<String, Any> {
                    put("userId", uid)
                    put("username", newUsername)
                    put("displayName", currentDisplay)
                    if (currentPhoto.isNotBlank()) put("photoUrl", currentPhoto)
                    put("avatarPreset", currentPreset)
                    put("active", true)
                    put("createdAt", FieldValue.serverTimestamp())
                    put("updatedAt", FieldValue.serverTimestamp())
                }
                tx.set(newRef, newUsernameMap)
                if (oldSnap.exists()) {
                    tx.delete(oldRef)
                }
                tx.update(
                    userRef,
                    mapOf(
                        "username" to newUsername,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()
            Result.success(newUsername)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException && e !is IllegalStateException) {
                handleFirestoreError(e, OperationType.WRITE, "usernames/$newUsername")
            }
            Result.failure(e)
        }
    }

    suspend fun updateDarkModePreference(enabled: Boolean): Result<Unit> {
        val uid = auth.currentUser?.uid ?: return Result.success(Unit)
        return try {
            db.collection("users").document(uid)
                .update(
                    mapOf(
                        "darkModeEnabled" to enabled,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/$uid")
            Result.failure(e)
        }
    }

    suspend fun fetchQuizQuestions(): List<QuizQuestion> {
        return try {
            val snap = db.collection("quiz_questions")
                .whereEqualTo("active", true)
                .get()
                .await()
            val remote = snap.toObjects(QuizQuestion::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            DefaultQuestionBank.drawRandomTen(remote)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, "quiz_questions")
            DefaultQuestionBank.drawRandomTen(emptyList())
        }
    }

    suspend fun submitQuizReward(
        profile: UserProfile,
        score: Int,
    ): Result<QuizResultSummary> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val clampedScore = score.coerceIn(0, 10)
        val reward = calculateQuizReward(clampedScore)

        return try {
            val userRef = db.collection("users").document(uid)
            val attemptRef = db.collection("quiz_attempts").document(uid)
            val txRef = db.collection("transactions").document("quiz_$uid")

            db.runTransaction { tx ->
                val userSnap = tx.get(userRef)
                val alreadyCompleted = userSnap.getBoolean("quizCompleted") ?: false
                if (alreadyCompleted) {
                    throw IllegalStateException("لقد أكملت اختبار المكافأة بالفعل.")
                }
                val currentBalance = userSnap.getLong("balance") ?: 0L
                val attemptSnap = tx.get(attemptRef)
                if (attemptSnap.exists()) {
                    throw IllegalStateException("تم صرف مكافأة الاختبار لهذا الحساب مسبقاً.")
                }

                tx.set(
                    attemptRef,
                    mapOf(
                        "userId" to uid,
                        "score" to clampedScore,
                        "totalQuestions" to 10,
                        "rewardPoints" to reward,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.update(
                    userRef,
                    mapOf(
                        "quizCompleted" to true,
                        "quizScore" to clampedScore,
                        "quizRewardPoints" to reward,
                        "balance" to currentBalance + reward,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.set(
                    txRef,
                    mapOf(
                        "senderId" to "SYSTEM",
                        "recipientId" to uid,
                        "senderUsername" to "system",
                        "recipientUsername" to profile.username,
                        "senderName" to "مكافأة الاختبار",
                        "recipientName" to profile.displayName,
                        "amount" to reward,
                        "type" to "QUIZ_REWARD",
                        "method" to "QUIZ",
                        "status" to "COMPLETED",
                        "participantIds" to listOf(uid),
                        "note" to "نتيجة اختبار الترحيب: $clampedScore من 10",
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()

            Result.success(QuizResultSummary(score = clampedScore, total = 10, rewardPoints = reward))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "quiz_attempts/$uid")
            Result.failure(e)
        }
    }

    // Atomic peer-to-peer point transfer with idempotency key to prevent double-submit duplicates
    suspend fun executeTransfer(
        transferId: String,
        recipientUsername: String,
        amount: Long,
        method: TransferMethod,
        note: String = "",
    ): Result<WalletTransaction> {
        val senderId = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanTxId = transferId.ifBlank { UUID.randomUUID().toString() }
        val normalizedRecipient = normalizeUsernameInput(recipientUsername)
        if (!isValidUsernameFormat(normalizedRecipient)) {
            return Result.failure(IllegalArgumentException("اسم المستخدم للمستلم غير صالح."))
        }
        if (amount <= 0L || amount > 1_000_000L) {
            return Result.failure(IllegalArgumentException("أدخل عدداً صحيحاً من النقاط أكبر من صفر."))
        }
        val cleanNote = note.trim().take(200)

        return try {
            val usernameSnap = db.collection("usernames").document(normalizedRecipient).get().await()
            if (!usernameSnap.exists()) {
                return Result.failure(IllegalArgumentException("المستلم غير مسجل في التطبيق."))
            }
            val recipientId = usernameSnap.getString("userId").orEmpty()
            val recipientActive = usernameSnap.getBoolean("active") ?: true
            if (recipientId.isBlank() || !recipientActive) {
                return Result.failure(IllegalArgumentException("حساب المستلم غير متاح أو معطل حالياً."))
            }
            if (recipientId == senderId) {
                return Result.failure(IllegalArgumentException("لا يمكن تحويل النقاط إلى حسابك الشخصي."))
            }

            val senderRef = db.collection("users").document(senderId)
            val recipientRef = db.collection("users").document(recipientId)
            val txRef = db.collection("transactions").document(cleanTxId)

            val createdTx = db.runTransaction { tx ->
                val existingTx = tx.get(txRef)
                if (existingTx.exists()) {
                    throw IllegalStateException("تم تنفيذ هذه العملية مسبقاً، لا داعي لإعادة الإرسال.")
                }

                val senderSnap = tx.get(senderRef)
                val recipientSnap = tx.get(recipientRef)

                if (!senderSnap.exists()) throw IllegalStateException("تعذر العثور على حسابك.")
                if (!recipientSnap.exists()) throw IllegalArgumentException("حساب المستلم غير موجود.")

                val senderDisabled = senderSnap.getBoolean("disabled") ?: false
                val recipientDisabled = recipientSnap.getBoolean("disabled") ?: false
                if (senderDisabled) throw IllegalStateException("تم تعطيل حسابك، تواصل مع المسؤول.")
                if (recipientDisabled) throw IllegalArgumentException("حساب المستلم معطل حالياً.")

                val senderBalance = senderSnap.getLong("balance") ?: 0L
                val recipientBalance = recipientSnap.getLong("balance") ?: 0L
                if (amount > senderBalance) {
                    throw IllegalArgumentException("رصيدك الحالي لا يكفي لإتمام هذا التحويل.")
                }

                val senderUsername = senderSnap.getString("username").orEmpty()
                val senderName = senderSnap.getString("displayName").orEmpty().ifBlank { senderUsername }
                val recUsername = recipientSnap.getString("username").orEmpty()
                val recName = recipientSnap.getString("displayName").orEmpty().ifBlank { recUsername }

                val methodKey = when (method) {
                    TransferMethod.BLE, TransferMethod.QR, TransferMethod.CODE, TransferMethod.USERNAME -> method.name
                    else -> TransferMethod.USERNAME.name
                }

                val txPayload = buildMap<String, Any> {
                    put("senderId", senderId)
                    put("recipientId", recipientId)
                    put("senderUsername", senderUsername)
                    put("recipientUsername", recUsername)
                    put("senderName", senderName)
                    put("recipientName", recName)
                    put("amount", amount)
                    put("type", "TRANSFER")
                    put("method", methodKey)
                    put("status", "COMPLETED")
                    put("participantIds", listOf(senderId, recipientId))
                    if (cleanNote.isNotBlank()) put("note", cleanNote)
                    put("createdAt", FieldValue.serverTimestamp())
                }

                tx.update(
                    senderRef,
                    mapOf(
                        "balance" to senderBalance - amount,
                        "lastTransferId" to cleanTxId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.update(
                    recipientRef,
                    mapOf(
                        "balance" to recipientBalance + amount,
                        "lastTransferId" to cleanTxId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.set(txRef, txPayload)

                WalletTransaction(
                    docId = cleanTxId,
                    senderId = senderId,
                    recipientId = recipientId,
                    senderUsername = senderUsername,
                    recipientUsername = recUsername,
                    senderName = senderName,
                    recipientName = recName,
                    amount = amount,
                    type = "TRANSFER",
                    method = methodKey,
                    status = "COMPLETED",
                    participantIds = listOf(senderId, recipientId),
                    note = cleanNote,
                    createdAt = Timestamp.now(),
                )
            }.await()

            Result.success(createdTx)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (e !is IllegalArgumentException && e !is IllegalStateException) {
                handleFirestoreError(e, OperationType.WRITE, "transactions/$cleanTxId")
            }
            Result.failure(Exception(arabicFriendlyError(e, "تعذر إتمام التحويل، حاول مرة أخرى.")))
        }
    }

    // --- PROXIMITY SESSIONS (BLE / QR / 6-CHAR CODE) ---
    suspend fun createOrUpdateProximitySession(
        code: String,
        profile: UserProfile,
        requestedAmount: Long,
        active: Boolean = true,
    ): Result<ProximitySession> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanCode = code.trim().uppercase()
        if (!cleanCode.matches(Regex("^[A-Z0-9]{6}$"))) {
            return Result.failure(IllegalArgumentException("كود التقارب غير صالح."))
        }
        val safeAmount = requestedAmount.coerceIn(0L, 1_000_000L)
        return try {
            val docRef = db.collection("proximity_sessions").document(cleanCode)
            val existing = docRef.get().await()
            if (existing.exists() && existing.getString("userId") == uid) {
                docRef.update(
                    mapOf(
                        "requestedAmount" to safeAmount,
                        "active" to active,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                docRef.set(
                    mapOf(
                        "code" to cleanCode,
                        "userId" to uid,
                        "username" to profile.username,
                        "displayName" to profile.displayName,
                        "avatarPreset" to profile.avatarPreset.coerceIn(0, 7),
                        "requestedAmount" to safeAmount,
                        "active" to active,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(
                ProximitySession(
                    docId = cleanCode,
                    code = cleanCode,
                    userId = uid,
                    username = profile.username,
                    displayName = profile.displayName,
                    avatarPreset = profile.avatarPreset,
                    requestedAmount = safeAmount,
                    active = active,
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "proximity_sessions/$cleanCode")
            Result.failure(e)
        }
    }

    suspend fun lookupProximitySession(rawCode: String): Result<ProximitySession?> {
        val code = rawCode.trim().uppercase()
        if (!code.matches(Regex("^[A-Z0-9]{6}$"))) {
            return Result.failure(IllegalArgumentException("أدخل كود تقارب مكون من 6 أحرف أو أرقام."))
        }
        return try {
            val snap = db.collection("proximity_sessions").document(code).get().await()
            if (!snap.exists()) {
                Result.success(null)
            } else {
                val session = snap.toObject(ProximitySession::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                Result.success(if (session?.active == true) session else null)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.GET, "proximity_sessions/$code")
            Result.failure(e)
        }
    }

    // --- ADMIN OPERATIONS ---
    fun observeAllUsersAdmin(): Flow<List<UserProfile>> =
        db.collection("users")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(UserProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.balance }
            }
            .catch { error ->
                val uid = auth.currentUser?.uid
                if (uid != null) logIfStillSignedIn(error, OperationType.LIST, "users", uid)
                throw error
            }

    fun observeAllTransactionsAdmin(): Flow<List<WalletTransaction>> =
        db.collection("transactions")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(WalletTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val uid = auth.currentUser?.uid
                if (uid != null) logIfStillSignedIn(error, OperationType.LIST, "transactions", uid)
                throw error
            }

    fun observeAllQuestionsAdmin(): Flow<List<QuizQuestion>> =
        db.collection("quiz_questions")
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(QuizQuestion::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                    .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                val uid = auth.currentUser?.uid
                if (uid != null) logIfStillSignedIn(error, OperationType.LIST, "quiz_questions", uid)
                throw error
            }

    suspend fun adminToggleUserDisabled(user: UserProfile, disable: Boolean): Result<Unit> {
        val uid = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (user.effectiveUid == uid) {
            return Result.failure(IllegalArgumentException("لا يمكنك تعطيل حساب المسؤول الحالي."))
        }
        return try {
            val batch = db.batch()
            batch.update(
                db.collection("users").document(user.effectiveUid),
                mapOf(
                    "disabled" to disable,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.update(
                db.collection("usernames").document(user.username),
                mapOf(
                    "active" to !disable,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, "users/${user.effectiveUid}")
            Result.failure(e)
        }
    }

    suspend fun adminAdjustBalance(
        targetUser: UserProfile,
        delta: Long,
        reason: String,
    ): Result<Unit> {
        val adminId = try {
            requireUserId()
        } catch (e: Exception) {
            return Result.failure(e)
        }
        val cleanReason = reason.trim().take(200)
        if (delta == 0L || delta < -1_000_000L || delta > 1_000_000L) {
            return Result.failure(IllegalArgumentException("قيمة التعديل غير صالحة."))
        }
        if (cleanReason.length < 2) {
            return Result.failure(IllegalArgumentException("يجب كتابة سبب التعديل الإداري."))
        }
        val txId = "adm_${UUID.randomUUID().toString().replace("-", "").take(18)}"
        return try {
            val userRef = db.collection("users").document(targetUser.effectiveUid)
            val txRef = db.collection("transactions").document(txId)
            db.runTransaction { tx ->
                val snap = tx.get(userRef)
                val current = snap.getLong("balance") ?: 0L
                val updated = current + delta
                if (updated < 0L) {
                    throw IllegalArgumentException("لا يمكن أن يصبح رصيد المستخدم أقل من صفر.")
                }
                tx.update(
                    userRef,
                    mapOf(
                        "balance" to updated,
                        "lastTransferId" to txId,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
                tx.set(
                    txRef,
                    mapOf(
                        "senderId" to adminId,
                        "recipientId" to targetUser.effectiveUid,
                        "senderUsername" to "admin",
                        "recipientUsername" to targetUser.username,
                        "senderName" to "إدارة التطبيق",
                        "recipientName" to targetUser.displayName,
                        "amount" to delta,
                        "type" to "ADMIN_ADJUST",
                        "method" to "ADMIN",
                        "status" to "COMPLETED",
                        "participantIds" to listOf(adminId, targetUser.effectiveUid),
                        "note" to cleanReason,
                        "createdAt" to FieldValue.serverTimestamp(),
                    )
                )
            }.await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "transactions/$txId")
            Result.failure(e)
        }
    }

    suspend fun adminSaveQuizQuestion(question: QuizQuestion): Result<Unit> {
        val cleanText = question.questionText.trim()
        val cleanOptions = question.options.map { it.trim() }
        if (cleanText.length < 5 || cleanText.length > 300) {
            return Result.failure(IllegalArgumentException("نص السؤال يجب أن يكون بين 5 و300 حرف."))
        }
        if (cleanOptions.size != 4 || cleanOptions.any { it.isBlank() }) {
            return Result.failure(IllegalArgumentException("يجب إدخال 4 اختيارات غير فارغة."))
        }
        val correctIdx = question.correctIndex.coerceIn(0L, 3L)
        val cleanCategory = question.category.trim().ifBlank { "معلومات عامة" }.take(60)
        val difficulty = if (question.difficulty in listOf("EASY", "MEDIUM", "HARD")) question.difficulty else "MEDIUM"

        return try {
            val isNew = question.docId.isBlank()
            val ref = if (isNew) {
                db.collection("quiz_questions").document()
            } else {
                db.collection("quiz_questions").document(question.docId)
            }
            if (isNew) {
                ref.set(
                    mapOf(
                        "questionText" to cleanText,
                        "options" to cleanOptions,
                        "correctIndex" to correctIdx,
                        "category" to cleanCategory,
                        "difficulty" to difficulty,
                        "active" to question.active,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            } else {
                ref.update(
                    mapOf(
                        "questionText" to cleanText,
                        "options" to cleanOptions,
                        "correctIndex" to correctIdx,
                        "category" to cleanCategory,
                        "difficulty" to difficulty,
                        "active" to question.active,
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "quiz_questions")
            Result.failure(e)
        }
    }

    suspend fun adminDeleteQuizQuestion(docId: String): Result<Unit> {
        if (docId.isBlank()) return Result.failure(IllegalArgumentException("معرف السؤال غير صالح."))
        return try {
            db.collection("quiz_questions").document(docId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, "quiz_questions/$docId")
            Result.failure(e)
        }
    }

    suspend fun adminSeedDefaultQuestions(): Result<Int> {
        return try {
            val batch = db.batch()
            DefaultQuestionBank.questions.forEach { q ->
                val ref = db.collection("quiz_questions").document(q.docId)
                batch.set(
                    ref,
                    mapOf(
                        "questionText" to q.questionText,
                        "options" to q.options,
                        "correctIndex" to q.correctIndex,
                        "category" to q.category,
                        "difficulty" to q.difficulty,
                        "active" to true,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    )
                )
            }
            batch.commit().await()
            Result.success(DefaultQuestionBank.questions.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.WRITE, "quiz_questions")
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
        val toLog = fsError ?: error
        if (auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(toLog, op, path)
        }
    }
}
