package com.example.proximity

import org.json.JSONObject
import java.util.UUID
import kotlin.math.pow
import kotlin.math.roundToInt

enum class BleTransferSourceType {
    WALLET,
    CARD;

    companion object {
        fun fromRaw(raw: String?): BleTransferSourceType =
            if (raw.equals("CARD", ignoreCase = true)) CARD else WALLET
    }
}

enum class BleSyncState {
    SYNCED,
    QUEUED_OFFLINE,
    FAILED;

    companion object {
        fun fromRaw(raw: String?): BleSyncState = when (raw?.uppercase()) {
            "SYNCED" -> SYNCED
            "FAILED" -> FAILED
            else -> QUEUED_OFFLINE
        }
    }
}

/**
 * Identity & optional preferred receiving card exchanged over BLE GATT READ characteristic.
 * Never includes private credentials, PINs, balances, or full card numbers.
 */
data class BleIdentityPayload(
    val userId: String,
    val username: String,
    val displayName: String,
    val avatarPreset: Int = 0,
    val active: Boolean = true,
    val cardId: String = "",
    val cardName: String = "",
    val cardLastFour: String = "",
    val requestedAmount: Long = 0L,
    val rssiDbm: Int = -100,
) {
    val isValid: Boolean
        get() = userId.isNotBlank() &&
            userId.length <= 128 &&
            username.length >= 2 &&
            username.length <= 40 &&
            displayName.isNotBlank() &&
            displayName.length <= 80 &&
            active &&
            requestedAmount in 0L..100_000_000L &&
            (cardId.isBlank() || (cardLastFour.length == 4 && cardLastFour.all { it.isDigit() }))

    val prefersCard: Boolean
        get() = cardId.isNotBlank() && cardLastFour.length == 4

    fun toJsonBytes(): ByteArray = JSONObject().apply {
        put("u", userId)
        put("un", username)
        put("dn", displayName.take(60))
        put("av", avatarPreset.coerceIn(0, 7))
        put("ac", active)
        if (cardId.isNotBlank() && cardLastFour.length == 4) {
            put("cid", cardId)
            put("cn", cardName.take(40))
            put("c4", cardLastFour)
        }
        if (requestedAmount > 0L) {
            put("amt", requestedAmount.coerceAtMost(100_000_000L))
        }
    }.toString().toByteArray(Charsets.UTF_8)

    companion object {
        fun fromJsonBytes(bytes: ByteArray, rssiDbm: Int = -100): BleIdentityPayload? = runCatching {
            if (bytes.isEmpty() || bytes.size > 1024) return null
            val json = JSONObject(String(bytes, Charsets.UTF_8))
            val payload = BleIdentityPayload(
                userId = json.optString("u").trim(),
                username = json.optString("un").trim().lowercase(),
                displayName = json.optString("dn").trim(),
                avatarPreset = json.optInt("av", 0).coerceIn(0, 7),
                active = json.optBoolean("ac", false),
                cardId = json.optString("cid").trim(),
                cardName = json.optString("cn").trim(),
                cardLastFour = json.optString("c4").trim(),
                requestedAmount = json.optLong("amt", 0L).coerceAtLeast(0L),
                rssiDbm = rssiDbm,
            )
            if (payload.isValid) payload else null
        }.getOrNull()
    }
}

/**
 * Signed-by-sender logical receipt sent directly over BLE GATT WRITE characteristic and persisted
 * in DataStore if offline so it syncs idempotently to Firestore under [transferId].
 */
data class BleTransferReceipt(
    val transferId: String,
    val senderId: String,
    val senderUsername: String,
    val senderName: String,
    val recipientId: String,
    val recipientUsername: String,
    val recipientName: String,
    val senderSourceType: BleTransferSourceType,
    val recipientSourceType: BleTransferSourceType,
    val senderCardId: String = "",
    val senderCardName: String = "",
    val senderCardLastFour: String = "",
    val recipientCardId: String = "",
    val recipientCardName: String = "",
    val recipientCardLastFour: String = "",
    val amount: Long,
    val createdAtMs: Long,
    val syncState: BleSyncState = BleSyncState.QUEUED_OFFLINE,
    val errorMessage: String = "",
) {
    val referenceNumber: String
        get() = "BLE-" + transferId.filter { it.isLetterOrDigit() }.take(12).uppercase()

    val isWalletToWallet: Boolean
        get() = senderSourceType == BleTransferSourceType.WALLET &&
            recipientSourceType == BleTransferSourceType.WALLET

    val isValid: Boolean
        get() = transferId.length in 8..96 &&
            senderId.isNotBlank() &&
            recipientId.isNotBlank() &&
            senderId != recipientId &&
            senderUsername.length >= 2 &&
            recipientUsername.length >= 2 &&
            senderName.isNotBlank() &&
            recipientName.isNotBlank() &&
            amount in 1L..100_000_000L &&
            createdAtMs > 0L &&
            (senderSourceType != BleTransferSourceType.CARD || senderCardId.isNotBlank()) &&
            (recipientSourceType != BleTransferSourceType.CARD || recipientCardId.isNotBlank())

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", transferId)
        put("sid", senderId)
        put("sun", senderUsername)
        put("sn", senderName.take(60))
        put("rid", recipientId)
        put("run", recipientUsername)
        put("rn", recipientName.take(60))
        put("sst", senderSourceType.name)
        put("rst", recipientSourceType.name)
        if (senderCardId.isNotBlank()) put("scid", senderCardId)
        if (senderCardName.isNotBlank()) put("scn", senderCardName.take(40))
        if (senderCardLastFour.isNotBlank()) put("sc4", senderCardLastFour)
        if (recipientCardId.isNotBlank()) put("rcid", recipientCardId)
        if (recipientCardName.isNotBlank()) put("rcn", recipientCardName.take(40))
        if (recipientCardLastFour.isNotBlank()) put("rc4", recipientCardLastFour)
        put("amt", amount)
        put("ts", createdAtMs)
        put("ss", syncState.name)
        if (errorMessage.isNotBlank()) put("err", errorMessage.take(160))
    }

    fun toJsonBytes(): ByteArray = toJson().toString().toByteArray(Charsets.UTF_8)

    companion object {
        fun generateTransferId(): String =
            "ble_" + UUID.randomUUID().toString().replace("-", "").take(24)

        fun fromJson(json: JSONObject): BleTransferReceipt? = runCatching {
            val receipt = BleTransferReceipt(
                transferId = json.optString("id").trim(),
                senderId = json.optString("sid").trim(),
                senderUsername = json.optString("sun").trim().lowercase(),
                senderName = json.optString("sn").trim(),
                recipientId = json.optString("rid").trim(),
                recipientUsername = json.optString("run").trim().lowercase(),
                recipientName = json.optString("rn").trim(),
                senderSourceType = BleTransferSourceType.fromRaw(json.optString("sst")),
                recipientSourceType = BleTransferSourceType.fromRaw(json.optString("rst")),
                senderCardId = json.optString("scid").trim(),
                senderCardName = json.optString("scn").trim(),
                senderCardLastFour = json.optString("sc4").trim(),
                recipientCardId = json.optString("rcid").trim(),
                recipientCardName = json.optString("rcn").trim(),
                recipientCardLastFour = json.optString("rc4").trim(),
                amount = json.optLong("amt", 0L),
                createdAtMs = json.optLong("ts", 0L),
                syncState = BleSyncState.fromRaw(json.optString("ss")),
                errorMessage = json.optString("err").trim(),
            )
            if (receipt.isValid) receipt else null
        }.getOrNull()

        fun fromJsonBytes(bytes: ByteArray): BleTransferReceipt? = runCatching {
            if (bytes.isEmpty() || bytes.size > 2048) return null
            fromJson(JSONObject(String(bytes, Charsets.UTF_8)))
        }.getOrNull()
    }
}

/**
 * Rolling-window RSSI filter tuned for ~0.5 m (50 cm) phone-to-phone BLE proximity detection.
 * Real-world RF variance means RSSI fluctuates significantly; averaging recent samples prevents
 * accidental triggers from distant devices across the room.
 */
class RssiProximityTracker(
    private val windowSize: Int = DEFAULT_WINDOW_SIZE,
    private val halfMeterThresholdDbm: Int = RSSI_THRESHOLD_HALF_METER_DBM,
    private val staleAfterMs: Long = STALE_DEVICE_MS,
) {
    private data class Sample(val rssi: Int, val timestampMs: Long)

    private val samplesByDevice = mutableMapOf<String, ArrayDeque<Sample>>()

    @Synchronized
    fun recordSample(deviceKey: String, rssiDbm: Int, nowMs: Long = System.currentTimeMillis()): Double {
        pruneStale(nowMs)
        val queue = samplesByDevice.getOrPut(deviceKey) { ArrayDeque() }
        queue.addLast(Sample(rssiDbm, nowMs))
        while (queue.size > windowSize) {
            queue.removeFirst()
        }
        return queue.map { it.rssi }.average()
    }

    @Synchronized
    fun smoothedRssi(deviceKey: String, nowMs: Long = System.currentTimeMillis()): Double? {
        pruneStale(nowMs)
        val queue = samplesByDevice[deviceKey] ?: return null
        return if (queue.isEmpty()) null else queue.map { it.rssi }.average()
    }

    @Synchronized
    fun isWithinHalfMeter(
        deviceKey: String,
        rssiDbm: Int,
        nowMs: Long = System.currentTimeMillis(),
        minSamples: Int = 1,
    ): Boolean {
        val avg = recordSample(deviceKey, rssiDbm, nowMs)
        val sampleCount = samplesByDevice[deviceKey]?.size ?: 0
        return sampleCount >= minSamples && avg >= halfMeterThresholdDbm
    }

    @Synchronized
    fun clear() {
        samplesByDevice.clear()
    }

    private fun pruneStale(nowMs: Long) {
        val iter = samplesByDevice.entries.iterator()
        while (iter.hasNext()) {
            val (_, queue) = iter.next()
            while (queue.isNotEmpty() && nowMs - queue.first().timestampMs > staleAfterMs) {
                queue.removeFirst()
            }
            if (queue.isEmpty()) iter.remove()
        }
    }

    companion object {
        const val DEFAULT_WINDOW_SIZE = 4
        const val RSSI_THRESHOLD_HALF_METER_DBM = -60
        const val STALE_DEVICE_MS = 5_000L

        /**
         * Approximate free-space path-loss estimate in centimeters (for informational display only).
         */
        fun estimateDistanceCm(rssiDbm: Double, txPowerAtOneMeter: Int = -59, pathLossExponent: Double = 2.2): Int {
            val meters = 10.0.pow((txPowerAtOneMeter - rssiDbm) / (10.0 * pathLossExponent))
            return (meters * 100.0).roundToInt().coerceIn(5, 999)
        }
    }
}
