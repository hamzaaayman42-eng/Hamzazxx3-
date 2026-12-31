package com.example.data.model

import androidx.annotation.Keep
import com.example.data.localization.formatNumberWestern
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.util.Date

const val BOOTSTRAPPED_ADMIN_EMAIL = "hamzaaayman42@gmail.com"
const val BOOTSTRAPPED_ADMIN_NAME = "Hamza Ayman 42"

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class TransferMethod(val labelAr: String, val labelEn: String) {
    USERNAME("اسم المستخدم", "Username"),
    BLE("التقارب BLE", "BLE Nearby"),
    NFC("لمس NFC", "NFC Tap"),
    CONTACTLESS("لاتلامسي", "Contactless"),
    QR("رمز QR", "QR Code"),
    CODE("كود التقارب", "Proximity Code"),
    QUIZ("مكافأة الاختبار", "Quiz Reward"),
    ADMIN("تعديل إداري", "Admin"),
    CARD("بطاقة افتراضية", "Virtual Card"),
    LAND("تسجيل أرض", "Land Registry"),
    LAND_TRADE("بيع ونقل أرض", "Land Sale Transfer"),
    ID_RENEWAL("تجديد هوية", "ID Renewal"),
    DIRECT("تحويل مباشر", "Direct Transfer"),
    FINE("غرامة", "Fine");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn

    companion object {
        fun fromRaw(raw: String?): TransferMethod =
            entries.firstOrNull { it.name == raw } ?: USERNAME
    }
}

enum class TransactionType(val labelAr: String, val labelEn: String) {
    TRANSFER("تحويل مباشر", "Transfer"),
    CARD_PAYMENT("دفع بالبطاقة", "Card Payment"),
    QUIZ_REWARD("مكافأة الاختبار", "Quiz Reward"),
    ADMIN_ADJUST("تعديل من الإدارة", "Admin Adjust"),
    CARD_WITHDRAW("سحب من بطاقة", "Card Withdrawal"),
    ADMIN_DEPOSIT("إيداع إداري", "Admin Deposit"),
    LAND_PURCHASE("شراء/تسجيل أرض", "Land Registration"),
    LAND_TRANSFER("نقل ملكية أرض", "Land Ownership Transfer"),
    ID_RENEWAL("تجديد هوية رقمية", "Digital ID Renewal"),
    FINE_PAYMENT("سداد غرامة", "Fine Payment");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn

    companion object {
        fun fromRaw(raw: String?): TransactionType =
            entries.firstOrNull { it.name == raw } ?: TRANSFER
    }
}

enum class CardStatus(val labelAr: String, val labelEn: String) {
    ACTIVE("نشط", "Active"),
    FROZEN("مجمّد", "Frozen"),
    CANCELLED("ملغى", "Cancelled");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn

    companion object {
        fun fromRaw(raw: String?): CardStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class CardThemePreset(
    val index: Int,
    val labelAr: String,
    val labelEn: String,
    val startColorHex: Long,
    val endColorHex: Long,
    val accentHex: Long,
) {
    MATTE_OBSIDIAN(0, "الأوبسيديان المطفي", "Matte Obsidian", 0xFF0E1116, 0xFF20252E, 0xFFD1D5DB),
    BRUSHED_TITANIUM(1, "التيتانيوم المصقول", "Brushed Titanium", 0xFF2A2F38, 0xFF47505E, 0xFFE5E7EB),
    PRIVATE_NAVY(2, "الأزرق التنفيذي", "Private Navy", 0xFF0F1B2D, 0xFF1E324D, 0xFFCBD5E1),
    DEEP_FOREST(3, "الزمرد الداكن", "Deep Forest", 0xFF0C2620, 0xFF164238, 0xFFB8D4CB),
    GRAPHITE_CARBON(4, "الجرافيت الكربوني", "Graphite Carbon", 0xFF18181B, 0xFF333338, 0xFFD4C5A9);

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn

    companion object {
        fun fromIndex(idx: Int): CardThemePreset =
            entries.firstOrNull { it.index == idx } ?: MATTE_OBSIDIAN
    }
}

enum class IdDurationUnit(val labelAr: String, val labelEn: String, val millisFactor: Long) {
    MINUTES("دقائق", "Minutes", 60_000L),
    HOURS("ساعات", "Hours", 3_600_000L),
    DAYS("أيام", "Days", 86_400_000L);

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn

    companion object {
        fun fromRaw(raw: String?): IdDurationUnit =
            entries.firstOrNull { it.name == raw } ?: DAYS
    }
}

enum class LandStatus(val labelAr: String, val labelEn: String) {
    OWNED("مملوكة", "Owned"),
    AVAILABLE("متاحة", "Available"),
    PENDING_TRANSFER("قيد التحويل", "Pending Transfer"),
    ACTIVE("مملوكة", "Owned"),
    TRANSFERRED("منقولة", "Transferred"),
    DISPUTED("متنازع عليها", "Disputed");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn

    val isSellable: Boolean get() = this == OWNED || this == AVAILABLE || this == ACTIVE || this == TRANSFERRED

    companion object {
        fun fromRaw(raw: String?): LandStatus =
            entries.firstOrNull { it.name == raw } ?: OWNED
    }
}

enum class LandTransferStatus(val labelAr: String, val labelEn: String) {
    PENDING_APPROVAL("بانتظار موافقة المشتري", "Pending Buyer Approval"),
    APPROVED("تمت الموافقة", "Approved"),
    COMPLETED("مكتملة", "Completed"),
    REJECTED("مرفوضة", "Rejected"),
    CANCELLED("ملغاة", "Cancelled");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn

    val isPending: Boolean get() = this == PENDING_APPROVAL || this == APPROVED

    companion object {
        fun fromRaw(raw: String?): LandTransferStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_APPROVAL
    }
}

enum class AuditActionType(val labelAr: String, val labelEn: String) {
    ISSUE_CARD("إصدار بطاقة", "Issue Card"),
    UPDATE_CARD("تحديث بطاقة", "Update Card"),
    RENEW_CARD("تجديد بطاقة", "Renew Card"),
    WITHDRAW_CARD("سحب من بطاقة", "Card Withdraw"),
    ADJUST_BALANCE("تعديل رصيد", "Balance Adjust"),
    ISSUE_ID("إصدار هوية", "Issue ID"),
    EDIT_ID("تعديل هوية", "Edit ID"),
    DELETE_ID("حذف هوية", "Delete ID"),
    RENEW_ID("تجديد هوية", "Renew ID"),
    SUSPEND_ID("تعديل حالة هوية", "ID Status"),
    DELETE_CARD("حذف بطاقة", "Delete Card"),
    REGISTER_LAND("تسجيل أرض", "Register Land"),
    DELETE_LAND("حذف أرض", "Delete Land"),
    LAND_TRANSFER("نقل ملكية أرض", "Land Transfer"),
    TOGGLE_USER("حالة مستخدم", "User Status"),
    QUIZ_EDIT("تعديل سؤال", "Quiz Edit"),
    UPDATE_SETTINGS("إعدادات البنك", "Bank Settings"),
    SYSTEM_RESET("تصفير النظام", "System Reset"),
    APPROVE_FINE("اعتماد غرامة", "Approve Fine"),
    REJECT_FINE("رفض غرامة", "Reject Fine"),
    SYNC_CARD_DIR("مزامنة دليل البطاقات", "Sync Card Directory");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn

    companion object {
        fun fromRaw(raw: String?): AuditActionType =
            entries.firstOrNull { it.name == raw } ?: ADJUST_BALANCE
    }
}

enum class ContactlessStatus {
    WAITING_SENDER,
    MATCHED,
    RECEIVER_APPROVED,
    SENDER_APPROVED,
    COMPLETED,
    CANCELLED,
    EXPIRED;

    companion object {
        fun fromRaw(raw: String?): ContactlessStatus =
            entries.firstOrNull { it.name == raw } ?: WAITING_SENDER
    }
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val syncedAvatarBase64: String = "",
    val avatarPreset: Int = 0,
    val balance: Long = 0L,
    val quizCompleted: Boolean = false,
    val quizScore: Long = 0L,
    val quizRewardPoints: Long = 0L,
    val disabled: Boolean = false,
    val role: String = "USER",
    val lastTransferId: String = "",
    val darkModeEnabled: Boolean = false,
    val lastActiveAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val effectiveUid: String get() = userId.ifBlank { docId }
}

@Keep
@IgnoreExtraProperties
data class UsernameEntry(
    @DocumentId val docId: String = "",
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val photoUrl: String = "",
    val avatarPreset: Int = 0,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class VirtualCard(
    @DocumentId val docId: String = "",
    val ownerId: String = "",
    val ownerUsername: String = "",
    val ownerName: String = "",
    val cardName: String = "",
    val linkedIdNumber: String = "",
    val maskedNumber: String = "",
    val lastFour: String = "",
    val cardTheme: Int = 0,
    val balance: Long = 0L,
    val status: String = "ACTIVE",
    val issuedDateLabel: String = "",
    val expiryDateLabel: String = "",
    val issuedAt: Timestamp? = null,
    val expiresAt: Timestamp? = null,
    val renewalHistory: List<Map<String, Any>> = emptyList(),
    val lastTxId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: CardStatus get() = CardStatus.fromRaw(status)
    val parsedTheme: CardThemePreset get() = CardThemePreset.fromIndex(cardTheme)

    fun displayCardName(isArabic: Boolean): String =
        cardName.ifBlank { parsedTheme.label(isArabic) }

    fun isExpiredAt(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val exp = expiresAt?.toDate()?.time ?: return false
        return nowMillis >= exp
    }

    val isUsable: Boolean get() = parsedStatus == CardStatus.ACTIVE && !isExpiredAt()
}

@Keep
@IgnoreExtraProperties
data class DigitalId(
    @DocumentId val docId: String = "",
    val idNumber: String = "",
    val userId: String = "",
    val username: String = "",
    val fullName: String = "",
    val extraDetails: String = "",
    val status: String = "ACTIVE",
    val durationValue: Long = 1L,
    val durationUnit: String = "DAYS",
    val issuedAt: Timestamp? = null,
    val expiresAt: Timestamp? = null,
    val lastRenewedAt: Timestamp? = null,
    val renewalHistory: List<Map<String, Any>> = emptyList(),
    val hasPhoto: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedUnit: IdDurationUnit get() = IdDurationUnit.fromRaw(durationUnit)

    fun isExpiredAt(nowMillis: Long = System.currentTimeMillis()): Boolean {
        val exp = expiresAt?.toDate()?.time ?: return true
        return nowMillis >= exp
    }

    fun isCurrentlyActive(nowMillis: Long = System.currentTimeMillis()): Boolean =
        status == "ACTIVE" && !isExpiredAt(nowMillis)
}

@Keep
@IgnoreExtraProperties
data class ContactlessSession(
    @DocumentId val docId: String = "",
    val sessionId: String = "",
    val token: String = "",
    val status: String = ContactlessStatus.WAITING_SENDER.name,
    val channel: String = "CONTACTLESS",
    val amount: Long = 0L,
    val recipientId: String = "",
    val recipientUsername: String = "",
    val recipientName: String = "",
    val recipientCardId: String = "",
    val recipientCardName: String = "",
    val recipientCardLastFour: String = "",
    val receiverApproved: Boolean = false,
    val senderId: String = "",
    val senderUsername: String = "",
    val senderName: String = "",
    val senderCardId: String = "",
    val senderCardName: String = "",
    val senderCardLastFour: String = "",
    val senderAvatarBase64: String = "",
    val senderIdPhotoBase64: String = "",
    val senderApproved: Boolean = false,
    val referenceNumber: String = "",
    val expiresAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: ContactlessStatus get() = ContactlessStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class IdRenewalPlan(
    val id: String = "",
    val labelAr: String = "",
    val labelEn: String = "",
    val durationValue: Long = 1L,
    val durationUnit: String = "DAYS",
    val price: Long = 50L,
    val active: Boolean = true,
    val sortOrder: Int = 0,
) {
    val parsedUnit: IdDurationUnit get() = IdDurationUnit.fromRaw(durationUnit)

    fun label(isArabic: Boolean): String =
        if (isArabic) labelAr.ifBlank { labelEn } else labelEn.ifBlank { labelAr }

    fun durationText(isArabic: Boolean): String =
        "$durationValue ${parsedUnit.label(isArabic)}"

    fun toFirestoreMap(orderIndex: Int = sortOrder): Map<String, Any> = mapOf(
        "id" to id.trim().take(40),
        "labelAr" to labelAr.trim().take(60),
        "labelEn" to labelEn.trim().take(60),
        "durationValue" to durationValue.coerceIn(1L, 36_500L),
        "durationUnit" to parsedUnit.name,
        "price" to price.coerceIn(1L, 100_000_000L),
        "active" to active,
        "sortOrder" to orderIndex.coerceIn(0, 99),
    )

    companion object {
        fun fromMap(key: String, raw: Map<*, *>): IdRenewalPlan? {
            val id = (raw["id"] as? String)?.trim()?.takeIf { it.isNotEmpty() } ?: key.trim()
            if (id.isEmpty()) return null
            val durVal = (raw["durationValue"] as? Number)?.toLong()?.coerceIn(1L, 36_500L) ?: 1L
            val durUnit = (raw["durationUnit"] as? String)?.let { IdDurationUnit.fromRaw(it).name } ?: "DAYS"
            val price = (raw["price"] as? Number)?.toLong()?.coerceIn(1L, 100_000_000L) ?: return null
            val active = (raw["active"] as? Boolean) ?: true
            val sortOrder = (raw["sortOrder"] as? Number)?.toInt() ?: 0
            val labelAr = (raw["labelAr"] as? String)?.trim().orEmpty()
            val labelEn = (raw["labelEn"] as? String)?.trim().orEmpty()
            return IdRenewalPlan(
                id = id,
                labelAr = labelAr.ifBlank { "$durVal ${IdDurationUnit.fromRaw(durUnit).labelAr}" },
                labelEn = labelEn.ifBlank { "$durVal ${IdDurationUnit.fromRaw(durUnit).labelEn}" },
                durationValue = durVal,
                durationUnit = durUnit,
                price = price,
                active = active,
                sortOrder = sortOrder,
            )
        }
    }
}

val DEFAULT_ID_RENEWAL_PLANS: List<IdRenewalPlan> = listOf(
    IdRenewalPlan("plan_1d", "يوم واحد", "1 Day", 1L, "DAYS", 150L, true, 0),
    IdRenewalPlan("plan_7d", "7 أيام", "7 Days", 7L, "DAYS", 600L, true, 1),
    IdRenewalPlan("plan_30d", "30 يوم", "30 Days", 30L, "DAYS", 1500L, true, 2),
    IdRenewalPlan("plan_365d", "سنة كاملة", "1 Year", 365L, "DAYS", 9000L, true, 3),
)

data class IdSelfRenewalResult(
    val planLabel: String,
    val amountPaid: Long,
    val cardLastFour: String,
    val newExpiryLabel: String,
    val wasReactivated: Boolean,
)

@Keep
@IgnoreExtraProperties
data class SystemSettings(
    @DocumentId val docId: String = "bank_policy",
    val requireReauthForSensitiveOps: Boolean = true,
    val allowBiometricUnlock: Boolean = true,
    val virtualCurrencyNoticeAr: String = "جميع الحسابات والبطاقات والجنيهات الافتراضية داخل التطبيق لأغراض المحاكاة فقط.",
    val virtualCurrencyNoticeEn: String = "All accounts, cards, and Virtual EGP balances are strictly simulated inside the app.",
    val contactlessMaxAmount: Long = 100_000L,
    val fineHourlyPenalty: Long = 100L,
    val idRenewalPlans: Map<String, Map<String, Any>> = emptyMap(),
    @get:com.google.firebase.firestore.Exclude val idRenewalPlansConfigured: Boolean = false,
    val updatedBy: String = "",
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    fun effectiveRenewalPlans(): List<IdRenewalPlan> {
        if (!idRenewalPlansConfigured && idRenewalPlans.isEmpty()) {
            return DEFAULT_ID_RENEWAL_PLANS
        }
        return idRenewalPlans.entries
            .mapNotNull { (k, v) -> IdRenewalPlan.fromMap(k, v) }
            .sortedBy { it.sortOrder }
    }
}

@Keep
@IgnoreExtraProperties
data class LandRecord(
    @DocumentId val docId: String = "",
    val landNumber: String = "",
    val parcelName: String = "",
    val ownerId: String = "",
    val ownerIdNumber: String = "",
    val ownerName: String = "",
    val ownerUsername: String = "",
    val area: String = "",
    val location: String = "",
    val price: Long = 0L,
    val amountPaid: Long = 0L,
    val paymentSourceType: String = "WALLET",
    val paymentSourceCardId: String = "",
    val paymentSourceLabel: String = "",
    val recipientEntity: String = "",
    val status: String = "OWNED",
    val activeTransferId: String = "",
    val isRentable: Boolean = false,
    val rentalStatus: String = "NONE", // NONE, AVAILABLE_FOR_RENT, RENTED
    val rentalRate: Long = 0L,
    val rentalUnit: String = "DAYS", // MINUTES, HOURS, DAYS
    val rentalDuration: Long = 0L,
    val rentedByUserId: String = "",
    val rentedByName: String = "",
    val rentedByUsername: String = "",
    val rentalTotalPrice: Long = 0L,
    val rentalExpiresAt: Timestamp? = null,
    val ownershipHistory: List<Map<String, Any>> = emptyList(),
    val notes: String = "",
    val registeredBy: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: LandStatus get() = LandStatus.fromRaw(status)
    val parsedRentalUnit: RentalUnit get() = RentalUnit.fromRaw(rentalUnit)
    val displayTitle: String get() = parcelName.ifBlank { landNumber }
    val lastTransferDateLabel: String?
        get() = ownershipHistory.lastOrNull()?.get("dateLabel")?.toString()?.takeIf { it.isNotBlank() }

    fun isCurrentlyRented(nowMillis: Long = System.currentTimeMillis()): Boolean =
        rentalStatus == "RENTED" && (rentalExpiresAt == null || rentalExpiresAt.toDate().time > nowMillis)
}

enum class LandRequestType {
    SALE,
    RENT;

    companion object {
        fun fromRaw(raw: String?): LandRequestType =
            if (raw == "RENT") RENT else SALE
    }
}

enum class RentalUnit(val millisFactor: Long, val labelAr: String, val labelEn: String, val shortAr: String, val shortEn: String) {
    MINUTES(60_000L, "دقائق", "Minutes", "دقيقة", "min"),
    HOURS(3_600_000L, "ساعات", "Hours", "ساعة", "hr"),
    DAYS(86_400_000L, "أيام", "Days", "يوم", "day");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn
    fun unitShort(isArabic: Boolean): String = if (isArabic) shortAr else shortEn

    companion object {
        fun fromRaw(raw: String?): RentalUnit = entries.firstOrNull { it.name == raw } ?: DAYS
    }
}

@Keep
@IgnoreExtraProperties
data class IdDirectoryEntry(
    @DocumentId val docId: String = "",
    val idNumber: String = "",
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val active: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class LandTransferRequest(
    @DocumentId val docId: String = "",
    val requestId: String = "",
    val landId: String = "",
    val landNumber: String = "",
    val parcelName: String = "",
    val location: String = "",
    val sellerId: String = "",
    val sellerIdNumber: String = "",
    val sellerName: String = "",
    val sellerUsername: String = "",
    val sellerAvatarBase64: String = "",
    val sellerPayoutType: String = "WALLET",
    val sellerCardId: String = "",
    val sellerCardLastFour: String = "",
    val buyerId: String = "",
    val buyerIdNumber: String = "",
    val buyerName: String = "",
    val buyerUsername: String = "",
    val buyerPaymentType: String = "",
    val buyerCardId: String = "",
    val buyerCardLastFour: String = "",
    val salePrice: Long = 0L,
    val requestType: String = "SALE", // SALE or RENT
    val rentalUnit: String = "DAYS", // MINUTES, HOURS, DAYS
    val rentalRate: Long = 0L,
    val rentalDuration: Long = 0L,
    val rentalExpiresAt: Timestamp? = null,
    val status: String = LandTransferStatus.PENDING_APPROVAL.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: LandTransferStatus get() = LandTransferStatus.fromRaw(status)
    val parsedRequestType: LandRequestType get() = LandRequestType.fromRaw(requestType)
    val parsedRentalUnit: RentalUnit get() = RentalUnit.fromRaw(rentalUnit)
    val isRental: Boolean get() = parsedRequestType == LandRequestType.RENT
    val displayLandTitle: String get() = parcelName.ifBlank { landNumber }
    val effectiveId: String get() = requestId.ifBlank { docId }
}

@Keep
@IgnoreExtraProperties
data class AdminAuditLog(
    @DocumentId val docId: String = "",
    val adminId: String = "",
    val adminName: String = "",
    val actionType: String = "",
    val targetUserId: String = "",
    val targetIdNumber: String = "",
    val targetLabel: String = "",
    val amount: Long = 0L,
    val reason: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val parsedAction: AuditActionType get() = AuditActionType.fromRaw(actionType)
}

@Keep
@IgnoreExtraProperties
data class WalletTransaction(
    @DocumentId val docId: String = "",
    val senderId: String = "",
    val recipientId: String = "",
    val senderUsername: String = "",
    val recipientUsername: String = "",
    val senderName: String = "",
    val recipientName: String = "",
    val amount: Long = 0L,
    val type: String = "TRANSFER",
    val method: String = "USERNAME",
    val status: String = "COMPLETED",
    val participantIds: List<String> = emptyList(),
    val note: String = "",
    val cardName: String = "",
    val cardLastFour: String = "",
    val referenceNumber: String = "",
    val landId: String = "",
    val renewalPlanId: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
) {
    val parsedType: TransactionType get() = TransactionType.fromRaw(type)
    val parsedMethod: TransferMethod get() = TransferMethod.fromRaw(method)
}

@Keep
@IgnoreExtraProperties
data class QuizQuestion(
    @DocumentId val docId: String = "",
    val questionText: String = "",
    val options: List<String> = listOf("", "", "", ""),
    val correctIndex: Long = 0L,
    val category: String = "معلومات عامة",
    val difficulty: String = "MEDIUM",
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ProximitySession(
    @DocumentId val docId: String = "",
    val code: String = "",
    val userId: String = "",
    val username: String = "",
    val displayName: String = "",
    val avatarPreset: Int = 0,
    val requestedAmount: Long = 0L,
    val active: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class UserDossier(
    val digitalId: DigitalId,
    val idPhotoBase64: String?,
    val profile: UserProfile?,
    val cards: List<VirtualCard>,
    val lands: List<LandRecord>,
    val transactions: List<WalletTransaction>,
    val auditLogs: List<AdminAuditLog>,
    val soldRequests: List<LandTransferRequest> = emptyList(),
    val purchasedRequests: List<LandTransferRequest> = emptyList(),
) {
    val walletBalance: Long get() = profile?.balance ?: 0L
    val cardsBalance: Long get() = cards.filter { it.parsedStatus != CardStatus.CANCELLED }.sumOf { it.balance }
    val totalBalance: Long get() = walletBalance + cardsBalance
    val latestActivity: Timestamp?
        get() = listOfNotNull(
            profile?.lastActiveAt,
            profile?.updatedAt,
            transactions.firstOrNull()?.createdAt,
            auditLogs.firstOrNull()?.createdAt,
        ).maxByOrNull { it.seconds }
}

data class QuizResultSummary(
    val score: Int,
    val total: Int = 10,
    val rewardPoints: Long,
)

fun calculateQuizReward(score: Int): Long = when {
    score <= 2 -> 100L
    score <= 4 -> 250L
    score <= 6 -> 500L
    score <= 8 -> 750L
    else -> 1000L
}

fun computeExpiryDate(issuedAtMillis: Long, durationValue: Long, unit: IdDurationUnit): Date {
    val safeDuration = durationValue.coerceIn(1L, 36_500L)
    return Date(issuedAtMillis + safeDuration * unit.millisFactor)
}

fun computeStackedExpiryDate(
    currentExpiresAtMillis: Long?,
    nowMillis: Long,
    durationValue: Long,
    unit: IdDurationUnit,
): Date {
    val base = if (currentExpiresAtMillis != null && currentExpiresAtMillis > nowMillis) {
        currentExpiresAtMillis
    } else {
        nowMillis
    }
    return computeExpiryDate(base, durationValue, unit)
}

fun formatRemainingTimeWestern(expiresAtMillis: Long, nowMillis: Long = System.currentTimeMillis(), isArabic: Boolean = true): String {
    val diff = expiresAtMillis - nowMillis
    if (diff <= 0L) return if (isArabic) "منتهي الصلاحية" else "Expired"
    val totalMinutes = diff / 60_000L
    val days = totalMinutes / (60 * 24)
    val hours = (totalMinutes % (60 * 24)) / 60
    val minutes = totalMinutes % 60
    return when {
        days > 0 -> if (isArabic) "${days} يوم ${hours} ساعة" else "${days}d ${hours}h"
        hours > 0 -> if (isArabic) "${hours} ساعة ${minutes} دقيقة" else "${hours}h ${minutes}m"
        else -> {
            val mins = maxOf(1L, minutes)
            if (isArabic) "${mins} دقيقة" else "${mins}m"
        }
    }
}

fun formatVirtualEgp(amount: Long, isArabic: Boolean): String {
    val unit = if (isArabic) "جنيه افتراضي" else "Virtual EGP"
    return "${formatNumberWestern(amount)} $unit"
}

fun normalizeUsernameInput(raw: String): String =
    raw.trim().lowercase().removePrefix("@").replace(" ", "")

fun isValidUsernameFormat(username: String): Boolean =
    username.matches(Regex("^[a-z0-9_]{3,20}$"))

fun isValidFourDigitIdFormat(idNumber: String): Boolean =
    idNumber.trim().matches(Regex("^[1-9][0-9]{3}$"))

fun formatPoints(points: Long): String {
    val absVal = kotlin.math.abs(points)
    val formatted = "%,d".format(java.util.Locale.US, absVal)
    return if (points < 0) "-$formatted" else formatted
}

// ---------------- FINES SYSTEM & CARD DIRECTORY MODELS ----------------

const val FINE_PAYMENT_WINDOW_MILLIS = 3_600_000L // 1 hour

enum class FineStatus(val labelAr: String, val labelEn: String) {
    PENDING_REVIEW("بانتظار مراجعة الإدارة", "Pending Review"),
    APPROVED("معتمدة • واجبة السداد", "Approved • Due"),
    PAID("تم السداد", "Paid"),
    REJECTED("مرفوضة", "Rejected");

    fun label(isArabic: Boolean): String = if (isArabic) labelAr else labelEn

    companion object {
        fun fromRaw(raw: String?): FineStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_REVIEW
    }
}

@Keep
@IgnoreExtraProperties
data class FineRecord(
    @DocumentId val docId: String = "",
    val fineId: String = "",
    val reporterId: String = "",
    val reporterUsername: String = "",
    val reporterName: String = "",
    val defendantId: String = "",
    val defendantUsername: String = "",
    val defendantName: String = "",
    val defendantIdNumber: String = "",
    val baseAmount: Long = 0L,
    val description: String = "",
    val status: String = FineStatus.PENDING_REVIEW.name,
    val adminId: String = "",
    val adminNote: String = "",
    val hourlyPenalty: Long = 100L,
    val approvedAt: Timestamp? = null,
    val dueAt: Timestamp? = null,
    val paidAt: Timestamp? = null,
    val paidAmount: Long = 0L,
    val paidPenalty: Long = 0L,
    val paidTxId: String = "",
    val paidCardLastFour: String = "",
    val paidSourceType: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val parsedStatus: FineStatus get() = FineStatus.fromRaw(status)
    val effectiveId: String get() = fineId.ifBlank { docId }

    fun penaltyBreakdown(nowMillis: Long = System.currentTimeMillis()): FinePenaltyBreakdown {
        val approvedMillis = approvedAt?.toDate()?.time
        val dueMillis = dueAt?.toDate()?.time ?: approvedMillis?.plus(FINE_PAYMENT_WINDOW_MILLIS)
        return computeFinePenalty(
            baseAmount = baseAmount,
            dueAtMillis = dueMillis,
            nowMillis = nowMillis,
            hourlyPenalty = hourlyPenalty.coerceAtLeast(1L),
        )
    }
}

data class FinePenaltyBreakdown(
    val baseAmount: Long,
    val overdueHours: Long,
    val latePenalty: Long,
    val totalDue: Long,
    val remainingMillisToDue: Long,
    val isOverdue: Boolean,
)

/**
 * Computes late penalty for an approved unpaid fine:
 * - Before dueAt (1 hour after approval): 0 EGP penalty.
 * - After dueAt: +hourlyPenalty (default 100 EGP) for every hour started past the deadline
 *   (e.g., 1h00m01s late -> +100, 2h00m01s late -> +200, 3h00m01s late -> +300).
 */
fun computeFinePenalty(
    baseAmount: Long,
    dueAtMillis: Long?,
    nowMillis: Long = System.currentTimeMillis(),
    hourlyPenalty: Long = 100L,
): FinePenaltyBreakdown {
    val safeBase = baseAmount.coerceAtLeast(0L)
    val safeRate = hourlyPenalty.coerceAtLeast(1L)
    if (dueAtMillis == null || nowMillis <= dueAtMillis) {
        val remaining = if (dueAtMillis != null) (dueAtMillis - nowMillis).coerceAtLeast(0L) else FINE_PAYMENT_WINDOW_MILLIS
        return FinePenaltyBreakdown(
            baseAmount = safeBase,
            overdueHours = 0L,
            latePenalty = 0L,
            totalDue = safeBase,
            remainingMillisToDue = remaining,
            isOverdue = false,
        )
    }
    val overdueMillis = nowMillis - dueAtMillis
    val overdueHours = (overdueMillis / FINE_PAYMENT_WINDOW_MILLIS) + 1L
    val penalty = (overdueHours * safeRate).coerceAtLeast(0L)
    return FinePenaltyBreakdown(
        baseAmount = safeBase,
        overdueHours = overdueHours,
        latePenalty = penalty,
        totalDue = safeBase + penalty,
        remainingMillisToDue = 0L,
        isOverdue = true,
    )
}

fun formatCountdownHms(millis: Long): String {
    val totalSec = (millis / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return "%02d:%02d:%02d".format(java.util.Locale.US, h, m, s)
}

/**
 * Non-sensitive public card metadata for direct transfers by @username or 4-digit ID.
 * Never contains balance, password hashes, or PIN secrets.
 */
@Keep
@IgnoreExtraProperties
data class CardDirectoryEntry(
    @DocumentId val docId: String = "",
    val cardId: String = "",
    val ownerId: String = "",
    val ownerUsername: String = "",
    val ownerIdNumber: String = "",
    val cardName: String = "",
    val lastFour: String = "",
    val cardTheme: Int = 0,
    val active: Boolean = true,
    @ServerTimestamp val updatedAt: Timestamp? = null,
) {
    val effectiveCardId: String get() = cardId.ifBlank { docId }
    val parsedTheme: CardThemePreset get() = CardThemePreset.fromIndex(cardTheme)
    fun displayCardName(isArabic: Boolean): String =
        cardName.ifBlank { parsedTheme.label(isArabic) }
}

